package com.example.data.analysis

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import com.example.data.db.SongEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class MixZoneInstrumentScanResult(
  val introInstruments: Set<InstrumentTag>,
  val outroInstruments: Set<InstrumentTag>,
  val instrumentSource: String,
  val durationMs: Long,
)

private class FloatSampleCollector {
  private var samples = FloatArray(INITIAL_CAPACITY)
  private var size = 0

  fun clear() { size = 0 }

  fun append(chunk: FloatArray) {
    if (size + chunk.size > samples.size) {
      var capacity = samples.size
      while (capacity < size + chunk.size) capacity *= 2
      samples = samples.copyOf(capacity)
    }
    chunk.copyInto(samples, destinationOffset = size)
    size += chunk.size
  }

  fun toArray(): FloatArray = samples.copyOf(size)

  companion object { private const val INITIAL_CAPACITY = 22050 * 20 }
}

class SpectralOnsetAudioAnalyzer(
  context: Context,
  private val instrumentTagger: InstrumentTagger = SpectralInstrumentTagger(),
) : AudioAnalyzer {
  private val context = context.applicationContext
  private val decoder = MonoPcmDecoder(this.context)
  private val modelInstallMutex = Mutex()
  private val instrumentEngineLock = Any()
  private val genreEngineLock = Any()
  @Volatile private var modelInstallAttempted = false
  @Volatile private var instrumentEngine: InstrumentOnnxEngine? = null
  @Volatile private var genreEngine: GenreOnnxEngine? = null

  companion object {
    private const val INSTRUMENT_SOURCE_ONNX = "ONNX_OPENMIC_V1"
    private const val NEURAL_INSTRUMENT_THRESHOLD = 0.5f
    private const val MIN_NEURAL_AUDIO_SAMPLES = 22050 * 8
    private const val MIN_GENRE_AUDIO_SAMPLES = 22050 * 8
    private const val MIN_NEURAL_AUDIO_MS = 8_000L
    private const val MIN_NEURAL_BEATS = 8
    private const val MAX_STORED_BEATS = 20_000
  }

  override suspend fun analyze(
    song: SongEntity,
    shouldAbort: () -> Boolean,
    detectMixZoneInstruments: Boolean,
  ): AudioAnalysisResult? =
    withContext(Dispatchers.Default) {
      if (shouldAbort()) return@withContext null

      if (song.durationMs >= MIN_NEURAL_AUDIO_MS) ensureBeatModelsInstalledWhenUnmetered()
      if (shouldAbort()) return@withContext null

      val startMs = SystemClock.elapsedRealtime()
      val accumulator =
        DspSessionAccumulator(
          durationMs = song.durationMs,
          detectMixZoneInstruments = detectMixZoneInstruments,
          instrumentTagger = instrumentTagger,
        )
      val startPcm = FloatSampleCollector()
      var captureStartPcm = false
      val decodedOk =
        decoder.decodeWindows(
          contentUri = song.contentUri,
          fallbackDurationMs = song.durationMs,
          shouldAbort = shouldAbort,
          mixZonesOnly = false,
          onWindowStart = { window, offsetMs ->
            accumulator.startWindow(window, offsetMs)
            captureStartPcm = window == AnalysisWindow.START
            if (captureStartPcm) startPcm.clear()
          },
          onFrame = { frame -> accumulator.processFrame(frame) },
          onWindowEnd = {
            accumulator.finishCurrentWindow()
            captureStartPcm = false
          },
          onTargetSamples = { samples -> if (captureStartPcm) startPcm.append(samples) },
        )

      if (!decodedOk || shouldAbort()) {
        return@withContext null
      }

      val elapsedMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
      val dspResult = accumulator.finalizeResult(
        songId = song.id,
        fileSizeBytes = song.sizeBytes,
        dateModifiedSec = song.dateModifiedSec,
        analysisDurationMs = elapsedMs,
      )
      val startSamples = startPcm.toArray()
      val beatResult = applyNeuralBeatTracking(dspResult, startSamples)
      applyNeuralGenrePrediction(beatResult, song, startSamples)
    }


  /**
   * Runs the trained classifier even when file metadata contains a genre.
   * The tagger decides whether a confident model prediction or metadata wins.
   * Any model/frontend failure leaves the existing metadata/heuristic fallback intact.
   */
  private fun applyNeuralGenrePrediction(
    fallback: AudioAnalysisResult,
    song: SongEntity,
    startPcm: FloatArray,
  ): AudioAnalysisResult {
    if (startPcm.size < MIN_GENRE_AUDIO_SAMPLES) return fallback

    // Training examples were loaded with librosa.load(..., duration=30).
    // Use the same leading 30 seconds rather than the decoder's 60-second window.
    val trainingClip = startPcm.copyOf(minOf(startPcm.size, 22050 * 30))
    val predictionResult = runCatching {
      val engine = genreEngine ?: synchronized(genreEngineLock) {
        genreEngine ?: GenreOnnxEngine(context, threads = 1).also { genreEngine = it }
      }
      synchronized(genreEngineLock) { engine.predict(trainingClip) }
    }
    val prediction = predictionResult.getOrNull()
    if (predictionResult.isFailure) {
      android.util.Log.e("AuraMixGenre", "ONNX genre inference failed for song ${song.id}", predictionResult.exceptionOrNull())
    } else if (prediction == null) {
      android.util.Log.w("AuraMixGenre", "ONNX returned no usable output for song ${song.id}")
    } else if (!prediction.isConfident) {
      android.util.Log.w("AuraMixGenre", "Low-confidence genre for song ${song.id}: ${prediction.genre} (${prediction.confidence})")
    } else {
      android.util.Log.i("AuraMixGenre", "Song ${song.id}: ${prediction.genre} (${prediction.confidence})")
    }
    return if (prediction?.isConfident == true) fallback.copy(genrePrediction = prediction) else fallback
  }

  /**
   * Uses the on-device Beat This! model when it has already been installed.
   * If it is absent or inference fails, the existing DSP beat grid remains untouched.
   */
  private fun applyNeuralBeatTracking(
    fallback: AudioAnalysisResult,
    startPcm: FloatArray,
  ): AudioAnalysisResult {
    if (startPcm.size < MIN_NEURAL_AUDIO_SAMPLES) return fallback
    val models = BeatModelInstaller(context).installedModelsOrNull() ?: return fallback
    return runCatching {
      BeatThisOnnxEngine(models, threads = 1).use { engine ->
        val neural = engine.analyze(startPcm)
        if (neural.bpm <= 0f || neural.beatTimesMs.size < MIN_NEURAL_BEATS) {
          return@use fallback
        }
        val firstBeat = neural.beatTimesMs.first()
        val beatPeriodMs = 60_000f / neural.bpm
        val beatGrid = neural.beatTimesMs.toMutableList()
        var nextBeat = beatGrid.last() + beatPeriodMs.toLong()
        while (nextBeat < fallback.durationMs && beatGrid.size < MAX_STORED_BEATS) {
          beatGrid.add(nextBeat)
          nextBeat += beatPeriodMs.toLong()
        }
        val downbeatIndex = neural.downbeatTimesMs.minByOrNull { kotlin.math.abs(it - firstBeat) }
          ?.let { target ->
            neural.beatTimesMs.indices.minByOrNull { index ->
              kotlin.math.abs(neural.beatTimesMs[index] - target)
            }
          } ?: 0
        fallback.copy(
          bpm = neural.bpm,
          bpmConfidence = neural.confidence,
          firstBeatMs = firstBeat,
          downbeatPhase = downbeatIndex % 4,
          beatTimesMs = beatGrid,
        )
      }
    }.getOrDefault(fallback)
  }

  private suspend fun ensureBeatModelsInstalledWhenUnmetered() {
    if (BeatModelInstaller(context).installedModelsOrNull() != null) return
    modelInstallMutex.withLock {
      if (modelInstallAttempted || BeatModelInstaller(context).installedModelsOrNull() != null) return
      val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return
      val network = connectivity.activeNetwork ?: return
      val capabilities = connectivity.getNetworkCapabilities(network) ?: return
      val isUnmeteredInternet =
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
          capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
      if (!isUnmeteredInternet) return
      modelInstallAttempted = true
      val installed = runCatching { BeatModelInstaller(context).installIfNeeded() }.isSuccess
      if (!installed) modelInstallAttempted = false
    }
  }

  /**
   * Runs the trained OpenMIC model on the first 10 seconds of each decoded mix zone.
   * The outro window is 28 seconds long, so use its final 10 seconds.
   */
  private fun runNeuralInstrumentScan(
    introPcm: FloatArray,
    outroPcm: FloatArray,
  ): Pair<Set<InstrumentTag>, Set<InstrumentTag>>? {
    val engine =
      runCatching {
        instrumentEngine ?: synchronized(instrumentEngineLock) {
          instrumentEngine ?: InstrumentOnnxEngine(context, threads = 1).also {
            instrumentEngine = it
          }
        }
      }.getOrNull() ?: return null

    return runCatching {
      val clipSamples = 22050 * 10
      val introTags =
        if (introPcm.size >= 22050 * 8) {
          mapNeuralInstrumentPredictions(engine.predict(introPcm.copyOfRange(0, minOf(introPcm.size, clipSamples))))
        } else emptySet()
      val outroStart = (outroPcm.size - clipSamples).coerceAtLeast(0)
      val outroTags =
        if (outroPcm.size >= 22050 * 8) {
          mapNeuralInstrumentPredictions(engine.predict(outroPcm.copyOfRange(outroStart, outroPcm.size)))
        } else emptySet()
      introTags to outroTags
    }.getOrNull()
  }

  private fun mapNeuralInstrumentPredictions(
    predictions: List<InstrumentOnnxEngine.Prediction>,
  ): Set<InstrumentTag> {
    val mapped = LinkedHashSet<InstrumentTag>()
    for (prediction in predictions) {
      if (prediction.score < NEURAL_INSTRUMENT_THRESHOLD) continue
      val tag =
        when (prediction.label) {
          "guitar", "banjo", "mandolin", "ukulele" -> InstrumentTag.GUITAR
          "piano", "mallet percussion" -> InstrumentTag.PIANO
          "cello", "violin" -> InstrumentTag.STRINGS
          "organ", "synthesizer" -> InstrumentTag.SYNTHS
          "drums", "cymbals" -> InstrumentTag.DRUMS
          "voice" -> InstrumentTag.VOCALS
          // These labels currently have no dedicated InstrumentTag in the app's data model.
          else -> null
        }
      if (tag != null) mapped.add(tag)
    }
    return mapped
  }

  suspend fun analyzeMixZoneInstrumentsOnly(
    song: SongEntity,
    shouldAbort: () -> Boolean,
  ): MixZoneInstrumentScanResult? =
    withContext(Dispatchers.Default) {
      if (shouldAbort()) return@withContext null

      val startMs = SystemClock.elapsedRealtime()
      val accumulator =
        DspSessionAccumulator(
          durationMs = song.durationMs,
          detectMixZoneInstruments = true,
          instrumentTagger = instrumentTagger,
        )
      // Capture the decoded 22.05 kHz mono PCM for the neural model while the
      // existing DSP accumulator continues to provide a safe fallback.
      val introPcm = FloatSampleCollector()
      val outroPcm = FloatSampleCollector()
      var activeCollector: FloatSampleCollector? = null
      val decodedOk =
        decoder.decodeWindows(
          contentUri = song.contentUri,
          fallbackDurationMs = song.durationMs,
          shouldAbort = shouldAbort,
          mixZonesOnly = true,
          onWindowStart = { window, offsetMs ->
            accumulator.startWindow(window, offsetMs)
            activeCollector =
              when (window) {
                AnalysisWindow.START -> introPcm.also { it.clear() }
                AnalysisWindow.END -> outroPcm.also { it.clear() }
                else -> null
              }
          },
          onFrame = { frame -> accumulator.processFrame(frame) },
          onWindowEnd = {
            accumulator.finishCurrentWindow()
            activeCollector = null
          },
          onTargetSamples = { samples -> activeCollector?.append(samples) },
        )

      if (!decodedOk || shouldAbort()) {
        return@withContext null
      }

      val (spectralIntro, spectralOutro) = accumulator.finalizeMixZoneInstrumentsOnly()
      val neuralTags = runNeuralInstrumentScan(introPcm.toArray(), outroPcm.toArray())
      val intro = neuralTags?.first?.takeIf { it.isNotEmpty() } ?: spectralIntro
      val outro = neuralTags?.second?.takeIf { it.isNotEmpty() } ?: spectralOutro
      val usedNeural = neuralTags != null && (neuralTags.first.isNotEmpty() || neuralTags.second.isNotEmpty())
      val elapsedMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
      MixZoneInstrumentScanResult(
        introInstruments = intro,
        outroInstruments = outro,
        instrumentSource =
          if (usedNeural) INSTRUMENT_SOURCE_ONNX
          else DspSessionAccumulator.INSTRUMENT_SOURCE_SPECTRAL_DSP,
        durationMs = elapsedMs,
      )
    }
}
