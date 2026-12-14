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
  @Volatile private var modelInstallAttempted = false

  companion object {
    private const val MIN_NEURAL_AUDIO_SAMPLES = 22050 * 8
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
      applyNeuralBeatTracking(dspResult, startPcm.toArray())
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
      val decodedOk =
        decoder.decodeWindows(
          contentUri = song.contentUri,
          fallbackDurationMs = song.durationMs,
          shouldAbort = shouldAbort,
          mixZonesOnly = true,
          onWindowStart = { window, offsetMs -> accumulator.startWindow(window, offsetMs) },
          onFrame = { frame -> accumulator.processFrame(frame) },
          onWindowEnd = { accumulator.finishCurrentWindow() },
        )

      if (!decodedOk || shouldAbort()) {
        return@withContext null
      }

      val (intro, outro) = accumulator.finalizeMixZoneInstrumentsOnly()
      val elapsedMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
      MixZoneInstrumentScanResult(
        introInstruments = intro,
        outroInstruments = outro,
        instrumentSource = DspSessionAccumulator.INSTRUMENT_SOURCE_SPECTRAL_DSP,
        durationMs = elapsedMs,
      )
    }
}
