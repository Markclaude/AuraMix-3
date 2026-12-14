package com.example.data.analysis

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class AnalysisWindow {
  START,
  MIDDLE,
  END,
}

internal data class FrameFeatures(
  val rms: Float,
  val bassEnergy: Float,
  val vocalScore: Float,
  val drumFlux: Float,
  val onsetFlux: Float,
)

internal data class SecondBucket(
  val timeSec: Int,
  val energy: Float,
  val bass: Float,
  val drums: Float,
  val vocalScore: Float,
)

internal class WindowAccumulator(
  val window: AnalysisWindow,
  val startOffsetMs: Long,
) {
  val onsetFluxFrames = ArrayList<Float>(2800)
  val bassFrames = ArrayList<Float>(2800)
  val buckets = ArrayList<SecondBucket>(64)

  private var secAccEnergy = 0f
  private var secAccBass = 0f
  private var secAccDrums = 0f
  private var secAccVocal = 0f
  private var framesInSec = 0

  fun addFrame(f: FrameFeatures) {
    onsetFluxFrames.add(f.onsetFlux)
    bassFrames.add(f.bassEnergy)

    secAccEnergy += f.rms
    secAccBass += f.bassEnergy
    secAccDrums += f.drumFlux
    secAccVocal += f.vocalScore
    framesInSec++

    if (framesInSec >= FRAMES_PER_SECOND_INT) {
      val inv = 1f / framesInSec.toFloat()
      val sec = (startOffsetMs / 1000L).toInt() + buckets.size
      buckets.add(
        SecondBucket(
          timeSec = sec,
          energy = secAccEnergy * inv,
          bass = secAccBass * inv,
          drums = secAccDrums * inv,
          vocalScore = secAccVocal * inv,
        )
      )
      secAccEnergy = 0f
      secAccBass = 0f
      secAccDrums = 0f
      secAccVocal = 0f
      framesInSec = 0
    }
  }

  fun flushTrailingBucket() {
    if (framesInSec > 0) {
      val inv = 1f / framesInSec.toFloat()
      val sec = (startOffsetMs / 1000L).toInt() + buckets.size
      buckets.add(
        SecondBucket(
          timeSec = sec,
          energy = secAccEnergy * inv,
          bass = secAccBass * inv,
          drums = secAccDrums * inv,
          vocalScore = secAccVocal * inv,
        )
      )
      secAccEnergy = 0f
      secAccBass = 0f
      secAccDrums = 0f
      secAccVocal = 0f
      framesInSec = 0
    }
  }

  companion object {
    const val FRAMES_PER_SECOND_INT = 43
  }
}

object Fft1024 {
  const val SIZE = 1024
  const val HALF = SIZE / 2
  const val SAMPLE_RATE = 22050f
  const val HOP_SIZE = 512
  const val FRAME_RATE = SAMPLE_RATE / HOP_SIZE // 43.066406 Hz

  private val hannWindow = FloatArray(SIZE) { i ->
    (0.5 * (1.0 - cos(2.0 * PI * i / (SIZE - 1)))).toFloat()
  }

  private val bitReversed = IntArray(SIZE).apply {
    val bits = 10
    for (i in 0 until SIZE) {
      var rev = 0
      var x = i
      for (b in 0 until bits) {
        rev = (rev shl 1) or (x and 1)
        x = x shr 1
      }
      this[i] = rev
    }
  }

  private val cosTable = FloatArray(HALF) { k -> cos(2.0 * PI * k / SIZE).toFloat() }
  private val sinTable = FloatArray(HALF) { k -> -sin(2.0 * PI * k / SIZE).toFloat() }

  val binToPitchClass = IntArray(HALF) { k ->
    if (k < 4) -1
    else {
      val freq = k * SAMPLE_RATE / SIZE
      if (freq < 80f || freq > 2100f) -1
      else {
        val midi = (12.0 * log2(freq / 440.0) + 69.0).roundToInt()
        ((midi % 12) + 12) % 12
      }
    }
  }

  fun computeMagnitudes(
    samples: FloatArray,
    realBuf: FloatArray,
    imagBuf: FloatArray,
    magOut: FloatArray,
  ) {
    for (i in 0 until SIZE) {
      val rev = bitReversed[i]
      realBuf[rev] = samples[i] * hannWindow[i]
      imagBuf[rev] = 0f
    }

    var len = 2
    while (len <= SIZE) {
      val halfLen = len ushr 1
      val step = SIZE / len
      var start = 0
      while (start < SIZE) {
        var tableIdx = 0
        for (j in 0 until halfLen) {
          val evenIdx = start + j
          val oddIdx = evenIdx + halfLen
          val c = cosTable[tableIdx]
          val s = sinTable[tableIdx]
          val oRe = realBuf[oddIdx]
          val oIm = imagBuf[oddIdx]
          val tRe = oRe * c - oIm * s
          val tIm = oRe * s + oIm * c
          realBuf[oddIdx] = realBuf[evenIdx] - tRe
          imagBuf[oddIdx] = imagBuf[evenIdx] - tIm
          realBuf[evenIdx] += tRe
          imagBuf[evenIdx] += tIm
          tableIdx += step
        }
        start += len
      }
      len = len shl 1
    }

    for (k in 0 until HALF) {
      val re = realBuf[k]
      val im = imagBuf[k]
      magOut[k] = sqrt(re * re + im * im)
    }
  }
}

class DspSessionAccumulator(
  private val durationMs: Long,
  private val detectMixZoneInstruments: Boolean = false,
  private val instrumentTagger: InstrumentTagger = SpectralInstrumentTagger(),
) {
  private val realBuf = FloatArray(Fft1024.SIZE)
  private val imagBuf = FloatArray(Fft1024.SIZE)
  private val magBuf = FloatArray(Fft1024.HALF)
  private val prevMag = FloatArray(Fft1024.HALF)
  private val chromaTotals = FloatArray(12)

  private val introInstrumentAcc = InstrumentSegmentAccumulator()
  private val outroInstrumentAcc = InstrumentSegmentAccumulator()

  private var totalSumSquares = 0.0
  private var totalSampleCount = 0L
  private var framesInCurrentWindow = 0

  private val windows = LinkedHashMap<AnalysisWindow, WindowAccumulator>()
  private var activeAccumulator: WindowAccumulator? = null

  fun startWindow(window: AnalysisWindow, startOffsetMs: Long) {
    prevMag.fill(0f)
    framesInCurrentWindow = 0
    val acc = WindowAccumulator(window, startOffsetMs)
    windows[window] = acc
    activeAccumulator = acc
  }

  fun finishCurrentWindow() {
    activeAccumulator?.flushTrailingBucket()
    activeAccumulator = null
  }

  fun processFrame(frameSamples: FloatArray) {
    val acc = activeAccumulator ?: return
    val frameIdx = framesInCurrentWindow++
    var sumSq = 0.0
    for (i in 0 until Fft1024.SIZE) {
      val s = frameSamples[i].toDouble()
      sumSq += s * s
    }
    totalSumSquares += sumSq
    totalSampleCount += Fft1024.SIZE
    val rms = sqrt((sumSq / Fft1024.SIZE).toFloat())

    Fft1024.computeMagnitudes(frameSamples, realBuf, imagBuf, magBuf)

    var bassEnergy = 0f
    var vocalEnergy = 0f
    var vocalPeak = 0f
    var totalSpec = 0f
    var lowFlux = 0f
    var midFlux = 0f
    var highFlux = 0f

    var warmLowMidEnergy = 0f
    var coreMidEnergy = 0f
    var upperHarmEnergy = 0f
    var highAirEnergy = 0f

    for (k in 1 until Fft1024.HALF) {
      val m = magBuf[k]
      totalSpec += m
      val diff = max(0f, m - prevMag[k])
      prevMag[k] = m

      when {
        k in 2..8 -> {
          bassEnergy += m
          lowFlux += diff
        }
        k in 14..158 -> {
          vocalEnergy += m
          if (m > vocalPeak) vocalPeak = m
          midFlux += diff
        }
        k in 160..465 -> {
          highFlux += diff
        }
      }

      if (detectMixZoneInstruments) {
        when {
          k in 9..21 -> warmLowMidEnergy += m
          k in 22..102 -> coreMidEnergy += m
          k in 103..255 -> upperHarmEnergy += m
          k in 256..465 -> highAirEnergy += m
        }
      }

      val pc = Fft1024.binToPitchClass[k]
      if (pc >= 0) {
        chromaTotals[pc] += m * m
      }
    }

    val vocalMean = vocalEnergy / 145f
    val vocalHarmonicContrast =
      if (vocalMean > 1e-6f) ((vocalPeak / vocalMean) - 1f).coerceIn(0f, 12f) / 12f else 0f
    val vocalRatio = if (totalSpec > 1e-6f) (vocalEnergy / totalSpec).coerceIn(0f, 1f) else 0f
    val vocalScore = (vocalRatio * 0.65f + vocalHarmonicContrast * 0.35f) * rms

    val drumFlux = lowFlux * 0.55f + highFlux * 0.45f
    val onsetFlux = lowFlux * 1.3f + midFlux * 0.6f + highFlux * 1.1f

    if (detectMixZoneInstruments) {
      val framePosMs =
        acc.startOffsetMs + ((frameIdx * 1000f) / Fft1024.FRAME_RATE).toLong()
      val inIntroZone = framePosMs <= MIX_ZONE_INTRO_LIMIT_MS
      val inOutroZone = framePosMs >= max(0L, durationMs - MIX_ZONE_OUTRO_WINDOW_MS)
      if (inIntroZone || inOutroZone) {
        val midPeakRatio = if (vocalMean > 1e-6f) vocalPeak / vocalMean else 1f
        if (inIntroZone) {
          introInstrumentAcc.addFrame(
            subEnergy = bassEnergy,
            warmLowMidEnergy = warmLowMidEnergy,
            coreMidEnergy = coreMidEnergy,
            upperHarmEnergy = upperHarmEnergy,
            highAirEnergy = highAirEnergy,
            totalSpec = totalSpec,
            drumFlux = drumFlux,
            vocalScore = vocalScore,
            onsetFlux = onsetFlux,
            midPeakRatio = midPeakRatio,
          )
        }
        if (inOutroZone) {
          outroInstrumentAcc.addFrame(
            subEnergy = bassEnergy,
            warmLowMidEnergy = warmLowMidEnergy,
            coreMidEnergy = coreMidEnergy,
            upperHarmEnergy = upperHarmEnergy,
            highAirEnergy = highAirEnergy,
            totalSpec = totalSpec,
            drumFlux = drumFlux,
            vocalScore = vocalScore,
            onsetFlux = onsetFlux,
            midPeakRatio = midPeakRatio,
          )
        }
      }
    }

    acc.addFrame(
      FrameFeatures(
        rms = rms,
        bassEnergy = bassEnergy,
        vocalScore = vocalScore,
        drumFlux = drumFlux,
        onsetFlux = onsetFlux,
      )
    )
  }

  fun finalizeMixZoneInstrumentsOnly(): Pair<Set<InstrumentTag>, Set<InstrumentTag>> {
    finishCurrentWindow()
    if (!detectMixZoneInstruments) return emptySet<InstrumentTag>() to emptySet()
    val intro = instrumentTagger.tagSegment(introInstrumentAcc.buildFeatures())
    val outro = instrumentTagger.tagSegment(outroInstrumentAcc.buildFeatures())
    return intro to outro
  }

  fun finalizeResult(
    songId: Long,
    fileSizeBytes: Long,
    dateModifiedSec: Long,
    analysisDurationMs: Long = 0L,
  ): AudioAnalysisResult {
    finishCurrentWindow()

    val startWin = windows[AnalysisWindow.START]
    val midWin = windows[AnalysisWindow.MIDDLE]
    val endWin = windows[AnalysisWindow.END]

    val allBuckets = buildList {
      startWin?.buckets?.let(::addAll)
      midWin?.buckets?.let(::addAll)
      endWin?.buckets?.let(::addAll)
    }

    val maxEnergy = allBuckets.maxOfOrNull { it.energy }?.takeIf { it > 1e-6f } ?: 1f
    val maxBass = allBuckets.maxOfOrNull { it.bass }?.takeIf { it > 1e-6f } ?: 1f
    val maxDrums = allBuckets.maxOfOrNull { it.drums }?.takeIf { it > 1e-6f } ?: 1f
    val maxVocal = allBuckets.maxOfOrNull { it.vocalScore }?.takeIf { it > 1e-6f } ?: 1f

    val energyCurve = allBuckets.map { (it.energy / maxEnergy).coerceIn(0f, 1f) }
    val bassCurve = allBuckets.map { (it.bass / maxBass).coerceIn(0f, 1f) }
    val drumCurve = allBuckets.map { (it.drums / maxDrums).coerceIn(0f, 1f) }

    val avgEnergy = if (energyCurve.isEmpty()) 0f else energyCurve.average().toFloat()
    val avgBass = if (bassCurve.isEmpty()) 0f else bassCurve.average().toFloat()
    val avgDrums = if (drumCurve.isEmpty()) 0f else drumCurve.average().toFloat()

    val overallRms =
      if (totalSampleCount > 0L) sqrt((totalSumSquares / totalSampleCount.toDouble())).toFloat()
      else 0f
    val loudnessDb = (20.0 * log10(overallRms.toDouble() + 1e-9)).toFloat().coerceIn(-60f, 0f)

    // 1. BPM + half/double-tempo correction
    val fluxWindows =
      listOfNotNull(
        startWin?.onsetFluxFrames,
        midWin?.onsetFluxFrames,
        endWin?.onsetFluxFrames,
      )
    val (bpm, bpmConf) = DspFeatureExtractor.estimateBpm(fluxWindows)

    // 2. Beat grid + downbeat phase
    val startFlux = startWin?.onsetFluxFrames ?: emptyList()
    val startBass = startWin?.bassFrames ?: emptyList()
    val firstBeatMs = DspFeatureExtractor.estimateFirstBeatMs(startFlux, bpm)
    val downbeatPhase = DspFeatureExtractor.estimateDownbeatPhase(startFlux, startBass, firstBeatMs, bpm)
    val beatTimesMs =
      DspFeatureExtractor.buildSampledBeatGrid(
        firstBeatMs = firstBeatMs,
        bpm = bpm,
        durationMs = durationMs,
        endWindowStartMs = endWin?.startOffsetMs ?: max(0L, durationMs - 60_000L),
      )

    // 3. Intro / Outro / Vocal boundaries
    val startNormEnergy = startWin?.buckets?.map { (it.energy / maxEnergy).coerceIn(0f, 1f) } ?: emptyList()
    val startNormDrums = startWin?.buckets?.map { (it.drums / maxDrums).coerceIn(0f, 1f) } ?: emptyList()
    val startNormBass = startWin?.buckets?.map { (it.bass / maxBass).coerceIn(0f, 1f) } ?: emptyList()
    val medianEnergy =
      if (energyCurve.isEmpty()) 0.5f else energyCurve.sorted()[energyCurve.size / 2]

    val introEndMs =
      DspFeatureExtractor.detectIntroEndMs(
        startEnergy = startNormEnergy,
        startDrums = startNormDrums,
        startBass = startNormBass,
        medianEnergy = medianEnergy,
        durationMs = durationMs,
      )

    val endBuckets = endWin?.buckets ?: startWin?.buckets ?: emptyList()
    val endOffsetMs = endWin?.startOffsetMs ?: 0L
    val endNormEnergy = endBuckets.map { (it.energy / maxEnergy).coerceIn(0f, 1f) }
    val endNormDrums = endBuckets.map { (it.drums / maxDrums).coerceIn(0f, 1f) }

    val outroStartMs =
      DspFeatureExtractor.detectOutroStartMs(
        endEnergy = endNormEnergy,
        endDrums = endNormDrums,
        endWindowStartMs = endOffsetMs,
        introEndMs = introEndMs,
        medianEnergy = medianEnergy,
        durationMs = durationMs,
      )

    val startNormVocal = startWin?.buckets?.map { (it.vocalScore / maxVocal).coerceIn(0f, 1f) } ?: emptyList()
    val endNormVocal = endBuckets.map { (it.vocalScore / maxVocal).coerceIn(0f, 1f) }
    val (vocalStartMs, vocalEndMs) =
      DspFeatureExtractor.detectVocalBoundariesMs(
        startVocal = startNormVocal,
        endVocal = endNormVocal,
        endWindowStartMs = endOffsetMs,
        durationMs = durationMs,
      )

    // 4. Key detection via Krumhansl-Schmuckler profiles
    val (keyName, keyConf) = DspFeatureExtractor.estimateMusicalKey(chromaTotals)

    // 5. Phrase-aligned Mix Out and Intro Mix In points
    val mixOutInfo =
      MixPointPlanner.computeBestOutPoint(
        durationMs = durationMs,
        bpm = bpm,
        firstBeatMs = firstBeatMs,
        downbeatPhase = downbeatPhase,
        introEndMs = introEndMs,
        outroStartMs = outroStartMs,
        energyCurve = energyCurve,
        avgEnergy = avgEnergy,
      )
    val mixInMs =
      MixPointPlanner.computeBestInPoint(
        durationMs = durationMs,
        bpm = bpm,
        firstBeatMs = firstBeatMs,
        downbeatPhase = downbeatPhase,
        introEndMs = introEndMs,
        vocalStartMs = vocalStartMs,
        energyCurve = energyCurve,
      )

    val (mood, acousticStyle) =
      DspFeatureExtractor.classifyMoodAndStyle(
        bpm = bpm,
        avgEnergy = avgEnergy,
        avgBass = avgBass,
        avgDrums = avgDrums,
        musicalKey = keyName,
      )

    val (introInstruments, outroInstruments) =
      if (detectMixZoneInstruments) {
        instrumentTagger.tagSegment(introInstrumentAcc.buildFeatures()) to
          instrumentTagger.tagSegment(outroInstrumentAcc.buildFeatures())
      } else {
        emptySet<InstrumentTag>() to emptySet()
      }

    return AudioAnalysisResult(
      songId = songId,
      fileSizeBytes = fileSizeBytes,
      dateModifiedSec = dateModifiedSec,
      durationMs = durationMs,
      bpm = bpm,
      bpmConfidence = bpmConf,
      firstBeatMs = firstBeatMs,
      downbeatPhase = downbeatPhase,
      beatTimesMs = beatTimesMs,
      energyCurve = energyCurve,
      bassCurve = bassCurve,
      drumCurve = drumCurve,
      introEndMs = introEndMs,
      outroStartMs = outroStartMs,
      vocalStartMs = vocalStartMs,
      vocalEndMs = vocalEndMs,
      musicalKey = keyName,
      keyConfidence = keyConf,
      loudnessDb = loudnessDb,
      avgEnergy = avgEnergy,
      avgBass = avgBass,
      avgDrums = avgDrums,
      mixInPointMs = mixInMs,
      mixOutPointMs = mixOutInfo.outPointMs,
      mood = mood,
      acousticStyle = acousticStyle,
      introInstruments = introInstruments,
      outroInstruments = outroInstruments,
      instrumentSource =
        if (detectMixZoneInstruments) INSTRUMENT_SOURCE_SPECTRAL_DSP else "",
      analysisDurationMs = analysisDurationMs,
    )
  }

  companion object {
    const val INSTRUMENT_SOURCE_SPECTRAL_DSP = "DSP_SEGMENTS_V1"
    private const val MIX_ZONE_INTRO_LIMIT_MS = 24_000L
    private const val MIX_ZONE_OUTRO_WINDOW_MS = 28_000L
  }
}

object DspFeatureExtractor {
  private const val MIN_BPM = 55f
  private const val MAX_BPM = 198f

  // Krumhansl-Schmuckler key profiles
  private val MAJOR_PROFILE =
    floatArrayOf(6.35f, 2.23f, 3.48f, 2.33f, 4.38f, 4.09f, 2.52f, 5.19f, 2.39f, 3.66f, 2.29f, 2.88f)
  private val MINOR_PROFILE =
    floatArrayOf(6.33f, 2.68f, 3.52f, 5.38f, 2.60f, 3.53f, 2.54f, 4.75f, 3.98f, 2.69f, 3.34f, 3.17f)
  private val NOTE_NAMES =
    arrayOf("C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")

  fun estimateBpm(fluxWindows: List<List<Float>>): Pair<Float, Float> {
    val frameRate = Fft1024.FRAME_RATE
    val minLag = ((60f * frameRate) / MAX_BPM).roundToInt().coerceAtLeast(10)
    val maxLag = ((60f * frameRate) / MIN_BPM).roundToInt().coerceAtLeast(minLag + 2)
    val acScores = FloatArray(maxLag + 1)

    var totalWeight = 0f
    for (window in fluxWindows) {
      if (window.size <= maxLag + 8) continue
      val n = window.size
      // Subtract local moving average (adaptive onset curve)
      val norm = FloatArray(n)
      val halfWin = 6
      for (i in 0 until n) {
        val lo = max(0, i - halfWin)
        val hi = min(n - 1, i + halfWin)
        var sum = 0f
        for (j in lo..hi) sum += window[j]
        val localMean = sum / (hi - lo + 1)
        norm[i] = max(0f, window[i] - localMean)
      }

      var energy = 0f
      for (v in norm) energy += v * v
      if (energy <= 1e-6f) continue

      for (lag in minLag..maxLag) {
        var corr = 0f
        val limit = n - lag
        for (i in 0 until limit) {
          corr += norm[i] * norm[i + lag]
        }
        acScores[lag] += corr / energy
      }
      totalWeight += 1f
    }

    if (totalWeight == 0f) return 120f to 0f
    for (lag in minLag..maxLag) {
      acScores[lag] /= totalWeight
    }

    var bestLag = minLag
    var bestWeighted = -1f
    for (lag in minLag..maxLag) {
      val bpm = (60f * frameRate) / lag
      val prior = tempoPrior(bpm)
      val score = acScores[lag] * prior
      if (score > bestWeighted) {
        bestWeighted = score
        bestLag = lag
      }
    }

    // Sub-frame parabolic interpolation
    val refinedLag =
      if (bestLag in (minLag + 1) until maxLag) {
        val y0 = acScores[bestLag - 1]
        val y1 = acScores[bestLag]
        val y2 = acScores[bestLag + 1]
        val denom = y0 - 2f * y1 + y2
        if (kotlin.math.abs(denom) > 1e-6f) {
          (bestLag + 0.5f * (y0 - y2) / denom).coerceIn(minLag.toFloat(), maxLag.toFloat())
        } else {
          bestLag.toFloat()
        }
      } else {
        bestLag.toFloat()
      }

    val rawBpm = (60f * frameRate) / refinedLag
    val correctedBpm = correctTempoOctave(rawBpm, acScores, minLag, maxLag, frameRate)
    val confidence = acScores[bestLag].coerceIn(0f, 1f)
    return ((correctedBpm * 10f).roundToInt() / 10f) to confidence
  }

  internal fun correctTempoOctave(
    rawBpm: Float,
    acScores: FloatArray,
    minLag: Int,
    maxLag: Int,
    frameRate: Float = Fft1024.FRAME_RATE,
  ): Float {
    val rawLag = ((60f * frameRate) / rawBpm).roundToInt().coerceIn(minLag, maxLag)
    val rawScore = acScores[rawLag]

    if (rawBpm < 78f && rawBpm * 2f <= 165f) {
      val doubleLag = ((60f * frameRate) / (rawBpm * 2f)).roundToInt()
      if (doubleLag in minLag..maxLag && acScores[doubleLag] >= rawScore * 0.62f) {
        return rawBpm * 2f
      }
    }

    if (rawBpm > 152f && rawBpm / 2f >= 72f) {
      val halfLag = ((60f * frameRate) / (rawBpm / 2f)).roundToInt()
      if (halfLag in minLag..maxLag && acScores[halfLag] >= rawScore * 0.78f) {
        return rawBpm / 2f
      }
    }

    return rawBpm
  }

  private fun tempoPrior(bpm: Float): Float {
    val diff = (bpm - 118f) / 42f
    return (0.75f + 0.25f * exp(-0.5f * diff * diff))
  }

  fun estimateFirstBeatMs(startFlux: List<Float>, bpm: Float): Long {
    if (startFlux.isEmpty() || bpm <= 0f) return 0L
    val periodFrames = (60f * Fft1024.FRAME_RATE) / bpm
    val phaseSteps = periodFrames.roundToInt().coerceIn(8, 80)

    var bestPhase = 0
    var bestScore = -1f
    for (phase in 0 until phaseSteps) {
      var score = 0f
      var k = 0
      while (true) {
        val idx = (phase + k * periodFrames).roundToInt()
        if (idx >= startFlux.size) break
        score += startFlux[idx]
        k++
      }
      if (score > bestScore) {
        bestScore = score
        bestPhase = phase
      }
    }
    return ((bestPhase * 1000f) / Fft1024.FRAME_RATE).toLong().coerceAtLeast(0L)
  }

  fun estimateDownbeatPhase(
    startFlux: List<Float>,
    startBass: List<Float>,
    firstBeatMs: Long,
    bpm: Float,
  ): Int {
    if (startFlux.isEmpty() || startBass.isEmpty() || bpm <= 0f) return 0
    val periodFrames = (60f * Fft1024.FRAME_RATE) / bpm
    val startFrame = (firstBeatMs * Fft1024.FRAME_RATE) / 1000f
    val barScores = FloatArray(4)

    var beatIdx = 0
    while (true) {
      val center = (startFrame + beatIdx * periodFrames).roundToInt()
      if (center >= startFlux.size) break
      val lo = max(0, center - 1)
      val hi = min(startFlux.lastIndex, center + 1)
      var beatStrength = 0f
      for (f in lo..hi) {
        beatStrength += startFlux[f] + startBass.getOrElse(f) { 0f } * 0.35f
      }
      barScores[beatIdx % 4] += beatStrength
      beatIdx++
    }

    var bestOffset = 0
    var bestScore = -1f
    for (m in 0..3) {
      if (barScores[m] > bestScore) {
        bestScore = barScores[m]
        bestOffset = m
      }
    }
    return bestOffset
  }

  fun buildSampledBeatGrid(
    firstBeatMs: Long,
    bpm: Float,
    durationMs: Long,
    endWindowStartMs: Long,
  ): List<Long> {
    if (bpm <= 0f || durationMs <= 0L) return emptyList()
    val periodMs = 60_000.0 / bpm
    val beats = ArrayList<Long>()
    var t = firstBeatMs.toDouble()
    val startCap = min(durationMs, 60_000L).toDouble()
    while (t <= startCap) {
      beats.add(t.toLong())
      t += periodMs
    }
    if (durationMs > 65_000L) {
      val tailStart = max(60_000.0, endWindowStartMs.toDouble())
      val kStart = kotlin.math.ceil((tailStart - firstBeatMs) / periodMs).toLong().coerceAtLeast(0L)
      var k = kStart
      while (true) {
        val bt = (firstBeatMs + k * periodMs).toLong()
        if (bt >= durationMs) break
        if (beats.isEmpty() || bt > beats.last() + 50L) {
          beats.add(bt)
        }
        k++
      }
    }
    return beats
  }

  fun detectIntroEndMs(
    startEnergy: List<Float>,
    startDrums: List<Float>,
    startBass: List<Float>,
    medianEnergy: Float,
    durationMs: Long,
  ): Long {
    if (startEnergy.size < 4 || durationMs <= 10_000L) return 0L
    val energyThreshold = max(0.25f, medianEnergy * 0.65f)
    val maxIntroSec = min(45, (durationMs / 3_000L).toInt()).coerceAtLeast(3)

    for (sec in 0 until min(startEnergy.size - 1, maxIntroSec)) {
      val sustained =
        startEnergy[sec] >= energyThreshold &&
          startEnergy[sec + 1] >= energyThreshold &&
          (startDrums.getOrElse(sec) { 0f } >= 0.25f || startBass.getOrElse(sec) { 0f } >= 0.30f)
      if (sustained) {
        return (sec * 1000L)
      }
    }
    return 0L
  }

  fun detectOutroStartMs(
    endEnergy: List<Float>,
    endDrums: List<Float>,
    endWindowStartMs: Long,
    introEndMs: Long,
    medianEnergy: Float,
    durationMs: Long,
  ): Long {
    if (endEnergy.size < 4 || durationMs <= 12_000L) {
      return (durationMs - 4_000L).coerceAtLeast(introEndMs)
    }
    val energyThreshold = max(0.22f, medianEnergy * 0.55f)
    val minAllowed = max(introEndMs + 4_000L, durationMs - 55_000L).coerceAtMost(durationMs)

    for (i in endEnergy.indices.reversed()) {
      val active = endEnergy[i] >= energyThreshold && endDrums.getOrElse(i) { 0f } >= 0.20f
      if (active) {
        val ts = (endWindowStartMs + (i + 1) * 1000L).coerceIn(minAllowed, durationMs)
        return if (durationMs - ts < 2_000L) (durationMs - 4_000L).coerceAtLeast(minAllowed) else ts
      }
    }
    return (durationMs - 10_000L).coerceAtLeast(minAllowed)
  }

  fun detectVocalBoundariesMs(
    startVocal: List<Float>,
    endVocal: List<Float>,
    endWindowStartMs: Long,
    durationMs: Long,
  ): Pair<Long, Long> {
    if (startVocal.isEmpty() || durationMs <= 8_000L) return -1L to -1L
    val threshold = 0.28f

    var vocalStartMs = -1L
    for (i in 0 until startVocal.size - 1) {
      if (startVocal[i] >= threshold && startVocal[i + 1] >= threshold) {
        vocalStartMs = i * 1000L
        break
      }
    }

    var vocalEndMs = -1L
    for (i in endVocal.indices.reversed()) {
      if (endVocal[i] >= threshold) {
        vocalEndMs = (endWindowStartMs + (i + 1) * 1000L).coerceAtMost(durationMs)
        break
      }
    }

    if (vocalStartMs == -1L && vocalEndMs == -1L) return -1L to -1L
    val resolvedStart = if (vocalStartMs >= 0L) vocalStartMs else 0L
    val resolvedEnd = if (vocalEndMs >= resolvedStart) vocalEndMs else durationMs
    return resolvedStart to resolvedEnd
  }

  fun estimateMusicalKey(chroma: FloatArray): Pair<String, Float> {
    var sum = 0f
    for (v in chroma) sum += v
    if (sum <= 1e-6f) return "C" to 0f

    var bestKey = "C"
    var bestCorr = -2f

    for (root in 0 until 12) {
      val majorCorr = pearsonCorrelation(chroma, MAJOR_PROFILE, root)
      if (majorCorr > bestCorr) {
        bestCorr = majorCorr
        bestKey = NOTE_NAMES[root]
      }
      val minorCorr = pearsonCorrelation(chroma, MINOR_PROFILE, root)
      if (minorCorr > bestCorr) {
        bestCorr = minorCorr
        bestKey = "${NOTE_NAMES[root]}m"
      }
    }
    return bestKey to bestCorr.coerceIn(0f, 1f)
  }

  private fun pearsonCorrelation(chroma: FloatArray, profile: FloatArray, shift: Int): Float {
    var meanC = 0f
    var meanP = 0f
    for (i in 0 until 12) {
      meanC += chroma[(i + shift) % 12]
      meanP += profile[i]
    }
    meanC /= 12f
    meanP /= 12f

    var num = 0f
    var denC = 0f
    var denP = 0f
    for (i in 0 until 12) {
      val dc = chroma[(i + shift) % 12] - meanC
      val dp = profile[i] - meanP
      num += dc * dp
      denC += dc * dc
      denP += dp * dp
    }
    val den = sqrt(denC * denP)
    return if (den > 1e-6f) num / den else 0f
  }

  fun classifyMoodAndStyle(
    bpm: Float,
    avgEnergy: Float,
    avgBass: Float,
    avgDrums: Float,
    musicalKey: String,
  ): Pair<String, String> {
    val isMinor = musicalKey.endsWith("m")
    val mood =
      when {
        avgEnergy >= 0.60f && bpm >= 115f -> if (isMinor) "Energetic" else "Euphoric"
        avgEnergy >= 0.44f && bpm >= 94f -> if (isMinor) "Groovy" else "Upbeat"
        isMinor -> "Moody"
        else -> "Chill"
      }

    val acousticStyle =
      when {
        bpm >= 115f && avgBass >= 0.52f && avgDrums >= 0.48f -> "Club / Bass"
        avgDrums >= 0.45f && bpm >= 95f -> "Rhythmic / Driving"
        avgEnergy >= 0.40f -> "Melodic / Mid-Tempo"
        else -> "Ambient / Soft"
      }
    return mood to acousticStyle
  }
}
