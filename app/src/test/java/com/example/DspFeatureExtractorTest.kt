package com.example

import com.example.data.analysis.AnalysisWindow
import com.example.data.analysis.DspFeatureExtractor
import com.example.data.analysis.DspSessionAccumulator
import com.example.data.analysis.Fft1024
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

class DspFeatureExtractorTest {

  private fun feedSignalToAccumulator(
    signal: FloatArray,
    durationMs: Long,
    window: AnalysisWindow = AnalysisWindow.START,
    startOffsetMs: Long = 0L,
  ): DspSessionAccumulator {
    val acc = DspSessionAccumulator(durationMs = durationMs)
    acc.startWindow(window, startOffsetMs)
    val frame = FloatArray(Fft1024.SIZE)
    var pos = 0
    while (pos + Fft1024.SIZE <= signal.size) {
      System.arraycopy(signal, pos, frame, 0, Fft1024.SIZE)
      acc.processFrame(frame)
      pos += Fft1024.HOP_SIZE
    }
    acc.finishCurrentWindow()
    return acc
  }

  private fun synthesizeBeatTrain(bpm: Float, seconds: Int): FloatArray {
    val sr = Fft1024.SAMPLE_RATE
    val totalSamples = (seconds * sr).roundToInt()
    val out = FloatArray(totalSamples)
    val periodSamples = (60f * sr) / bpm

    var beatSample = 0f
    while (beatSample < totalSamples) {
      val start = beatSample.roundToInt()
      val hitLen = minOf(3000, totalSamples - start)
      for (i in 0 until hitLen) {
        val t = i / sr
        val env = exp(-t * 28.0).toFloat()
        val kick = sin(2.0 * PI * 75.0 * t).toFloat()
        val click = sin(2.0 * PI * 1800.0 * t).toFloat() * 0.4f
        out[start + i] += (kick + click) * env * 0.8f
      }
      beatSample += periodSamples
    }
    return out
  }

  @Test
  fun `estimateBpm detects steady 120 BPM and 128 BPM pulse trains`() {
    val sig120 = synthesizeBeatTrain(bpm = 120f, seconds = 20)
    val res120 = feedSignalToAccumulator(sig120, 20_000L).finalizeResult(1L, 100L, 100L)
    assertTrue("Expected ~120 BPM but got ${res120.bpm}", abs(res120.bpm - 120f) <= 2.0f)
    assertTrue(res120.bpmConfidence > 0.2f)

    val sig128 = synthesizeBeatTrain(bpm = 128f, seconds = 20)
    val res128 = feedSignalToAccumulator(sig128, 20_000L).finalizeResult(2L, 100L, 100L)
    assertTrue("Expected ~128 BPM but got ${res128.bpm}", abs(res128.bpm - 128f) <= 2.5f)
  }

  @Test
  fun `correctTempoOctave resolves half-tempo and double-tempo candidates`() {
    val frameRate = Fft1024.FRAME_RATE
    val minLag = ((60f * frameRate) / 198f).roundToInt()
    val maxLag = ((60f * frameRate) / 55f).roundToInt()

    // Half-tempo error: raw = 64 BPM, strong double-time peak at 128 BPM
    val halfScores = FloatArray(maxLag + 1)
    val lag64 = ((60f * frameRate) / 64f).roundToInt()
    val lag128 = ((60f * frameRate) / 128f).roundToInt()
    halfScores[lag64] = 1.0f
    halfScores[lag128] = 0.72f
    val doubled = DspFeatureExtractor.correctTempoOctave(64f, halfScores, minLag, maxLag, frameRate)
    assertEquals(128f, doubled, 0.1f)

    // Double-tempo error: raw = 168 BPM, strong half-time peak at 84 BPM
    val doubleScores = FloatArray(maxLag + 1)
    val lag168 = ((60f * frameRate) / 168f).roundToInt()
    val lag84 = ((60f * frameRate) / 84f).roundToInt()
    doubleScores[lag168] = 1.0f
    doubleScores[lag84] = 0.85f
    val halved = DspFeatureExtractor.correctTempoOctave(168f, doubleScores, minLag, maxLag, frameRate)
    assertEquals(84f, halved, 0.1f)

    // Genuine slow track without strong double-time harmonic stays at raw BPM
    halfScores[lag128] = 0.20f
    val unchanged = DspFeatureExtractor.correctTempoOctave(64f, halfScores, minLag, maxLag, frameRate)
    assertEquals(64f, unchanged, 0.1f)
  }

  @Test
  fun `estimateFirstBeatMs and estimateDownbeatPhase identify accented bar downbeat`() {
    val bpm = 120f
    val periodFrames = (60f * Fft1024.FRAME_RATE) / bpm
    val phaseOffsetFrames = 5 // ~116ms
    val totalFrames = 600
    val flux = MutableList(totalFrames) { 0.05f }
    val bass = MutableList(totalFrames) { 0.05f }

    var beatIdx = 0
    while (true) {
      val f = (phaseOffsetFrames + beatIdx * periodFrames).roundToInt()
      if (f >= totalFrames) break
      val isDownbeat = (beatIdx % 4) == 2 // Accent beat #2 in each 4-beat bar
      flux[f] = if (isDownbeat) 2.5f else 1.0f
      bass[f] = if (isDownbeat) 3.0f else 0.6f
      beatIdx++
    }

    val firstBeatMs = DspFeatureExtractor.estimateFirstBeatMs(flux, bpm)
    val expectedFirstMs = ((phaseOffsetFrames * 1000f) / Fft1024.FRAME_RATE).toLong()
    assertTrue(
      "Expected firstBeatMs near $expectedFirstMs, got $firstBeatMs",
      abs(firstBeatMs - expectedFirstMs) <= 30L,
    )

    val downbeatPhase = DspFeatureExtractor.estimateDownbeatPhase(flux, bass, firstBeatMs, bpm)
    assertEquals(2, downbeatPhase)
  }

  @Test
  fun `detectIntroEndMs and detectOutroStartMs locate intro and outro transitions`() {
    val startEnergy = List(60) { sec -> if (sec < 8) 0.08f else 0.85f }
    val startDrums = List(60) { sec -> if (sec < 8) 0.05f else 0.70f }
    val startBass = List(60) { sec -> if (sec < 8) 0.10f else 0.65f }

    val introEndMs =
      DspFeatureExtractor.detectIntroEndMs(
        startEnergy = startEnergy,
        startDrums = startDrums,
        startBass = startBass,
        medianEnergy = 0.80f,
        durationMs = 180_000L,
      )
    assertEquals(8_000L, introEndMs)

    val endWindowStartMs = 120_000L
    val endEnergy = List(60) { sec -> if (sec < 48) 0.82f else 0.10f }
    val endDrums = List(60) { sec -> if (sec < 48) 0.65f else 0.05f }

    val outroStartMs =
      DspFeatureExtractor.detectOutroStartMs(
        endEnergy = endEnergy,
        endDrums = endDrums,
        endWindowStartMs = endWindowStartMs,
        introEndMs = introEndMs,
        medianEnergy = 0.80f,
        durationMs = 180_000L,
      )
    assertEquals(168_000L, outroStartMs)
  }

  @Test
  fun `estimateMusicalKey detects C major and A minor triads`() {
    val sr = Fft1024.SAMPLE_RATE
    val samples = (3 * sr).roundToInt()

    // C major triad: C4 (261.63), E4 (329.63), G4 (392.00)
    val cMajorSignal =
      FloatArray(samples) { i ->
        val t = i / sr
        (0.45 * sin(2.0 * PI * 261.63 * t) +
          0.30 * sin(2.0 * PI * 329.63 * t) +
          0.35 * sin(2.0 * PI * 392.00 * t))
          .toFloat()
      }
    val cMajRes = feedSignalToAccumulator(cMajorSignal, 3_000L).finalizeResult(10L, 100L, 100L)
    assertEquals("C", cMajRes.musicalKey)
    assertTrue(cMajRes.keyConfidence > 0.4f)

    // A minor triad: A3 (220.00), C4 (261.63), E4 (329.63)
    val aMinorSignal =
      FloatArray(samples) { i ->
        val t = i / sr
        (0.45 * sin(2.0 * PI * 220.00 * t) +
          0.35 * sin(2.0 * PI * 261.63 * t) +
          0.30 * sin(2.0 * PI * 329.63 * t))
          .toFloat()
      }
    val aMinRes = feedSignalToAccumulator(aMinorSignal, 3_000L).finalizeResult(11L, 100L, 100L)
    assertEquals("Am", aMinRes.musicalKey)
    assertTrue(aMinRes.keyConfidence > 0.4f)
  }
}
