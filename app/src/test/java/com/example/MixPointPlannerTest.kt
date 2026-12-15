package com.example

import com.example.data.analysis.MixPointPlanner
import com.example.data.db.SongAnalysisEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MixPointPlannerTest {

  private fun sampleAnalysis(
    songId: Long,
    durationMs: Long = 200_000L,
    bpm: Float = 120f,
    firstBeatMs: Long = 0L,
    downbeatPhase: Int = 0,
    introEndMs: Long = 16_000L,
    outroStartMs: Long = 180_000L,
    vocalStartMs: Long = 20_000L,
    vocalEndMs: Long = 170_000L,
    energyCurve: List<Float> = List(135) { 0.8f },
    avgEnergy: Float = 0.8f,
  ): SongAnalysisEntity {
    return SongAnalysisEntity(
      songId = songId,
      fileSizeBytes = 1000L,
      dateModifiedSec = 1000L,
      durationMs = durationMs,
      bpm = bpm,
      bpmConfidence = 0.8f,
      firstBeatMs = firstBeatMs,
      downbeatPhase = downbeatPhase,
      beatTimesMsCsv = "0,500,1000",
      energyCurveCsv = energyCurve.joinToString(",") { it.toString() },
      bassCurveCsv = energyCurve.joinToString(",") { it.toString() },
      drumCurveCsv = energyCurve.joinToString(",") { it.toString() },
      introEndMs = introEndMs,
      outroStartMs = outroStartMs,
      vocalStartMs = vocalStartMs,
      vocalEndMs = vocalEndMs,
      musicalKey = "C",
      keyConfidence = 0.7f,
      loudnessDb = -10f,
      avgEnergy = avgEnergy,
      avgBass = 0.6f,
      avgDrums = 0.6f,
      mixInPointMs = 0L,
      mixOutPointMs = 0L,
      analyzedAtMs = 100L,
    )
  }

  @Test
  fun `computeBestOutPoint picks last 8 or 16 bar boundary before outro starts`() {
    // At 120 BPM with firstBeatMs=0, downbeatPhase=0:
    // 1 bar = 2000ms, 8 bars = 16000ms, 16 bars = 32000ms
    // 8-bar boundaries: 0, 16000, ..., 160000 (16-bar), 176000 (8-bar), 192000 (16-bar)
    val curve = List(135) { idx -> if (idx >= 115) 0.30f else 0.85f } // drop near tail
    val result =
      MixPointPlanner.computeBestOutPoint(
        durationMs = 200_000L,
        bpm = 120f,
        firstBeatMs = 0L,
        downbeatPhase = 0,
        introEndMs = 16_000L,
        outroStartMs = 180_000L,
        energyCurve = curve,
        avgEnergy = 0.80f,
        minReserveTailMs = 8_000L,
      )

    // Energy drops at tail index 115 (140s + 40s = 180s), last 8-bar boundary <= 180s is 176_000ms
    assertEquals(176_000L, result.outPointMs)
    assertFalse(result.isSixteenBarBoundary)
  }

  @Test
  fun `computeBestOutPoint snaps to earlier energy drop before outroStartMs`() {
    // Outro reported at 190_000ms, but tail energy drops cleanly at 165_000ms (bucket index 75+25=100)
    // START(60) + MID(15) + END(60 from 140s..200s): 165s is tail index 25 -> global index 75+25 = 100
    val curve = List(135) { idx -> if (idx >= 100) 0.20f else 0.85f }
    val result =
      MixPointPlanner.computeBestOutPoint(
        durationMs = 200_000L,
        bpm = 120f,
        firstBeatMs = 0L,
        downbeatPhase = 0,
        introEndMs = 16_000L,
        outroStartMs = 190_000L,
        energyCurve = curve,
        avgEnergy = 0.80f,
        minReserveTailMs = 8_000L,
      )

    // Last 8-bar boundary before 165_000ms energy drop is 160_000ms (16-bar boundary!)
    assertEquals(160_000L, result.outPointMs)
    assertTrue(result.isSixteenBarBoundary)
  }

  @Test
  fun `computeBestInPoint enters in intro before vocals and skips leading silence`() {
    // 2s leading silence, 120 BPM (bar=2000ms), introEnd=16s, vocalStart=20s
    val curve = List(60) { sec -> if (sec < 2) 0.01f else 0.35f }
    val inMs =
      MixPointPlanner.computeBestInPoint(
        durationMs = 180_000L,
        bpm = 120f,
        firstBeatMs = 0L,
        downbeatPhase = 0,
        introEndMs = 16_000L,
        vocalStartMs = 20_000L,
        energyCurve = curve,
        preferredLeadInMs = 8_000L,
      )
    assertTrue("Expected inPointMs >= 2000ms after silence, got $inMs", inMs >= 2_000L)
    assertTrue("Expected inPointMs before introEndMs (16000ms), got $inMs", inMs < 16_000L)
    assertEquals(0L, inMs % 2_000L)
  }

  @Test
  fun `planTransition avoids vocal-on-vocal overlap when analysis allows`() {
    // Strategy 1: Song A outro starts at 180s (initial 8-bar outPoint=176s), vocals end at 183s,
    // and an active instrumental tail runs to 206s -> shifts outPoint to 192s (after vocals finish).
    val songAWithInstrumentalTail =
      sampleAnalysis(
        songId = 1L,
        durationMs = 210_000L,
        bpm = 120f,
        outroStartMs = 180_000L,
        vocalStartMs = 18_000L,
        vocalEndMs = 183_000L,
        energyCurve = List(135) { idx -> if (idx >= 132) 0.04f else 0.70f },
      )
    val songB =
      sampleAnalysis(
        songId = 2L,
        durationMs = 190_000L,
        bpm = 120f,
        introEndMs = 6_000L,
        vocalStartMs = 5_000L,
        vocalEndMs = 160_000L,
        energyCurve = List(135) { 0.80f },
      )

    val shiftedPlan =
      MixPointPlanner.planTransition(
        analysisA = songAWithInstrumentalTail,
        durationAMs = 210_000L,
        analysisB = songB,
        durationBMs = 190_000L,
        configuredMaxFadeMs = 8_000L,
      )
    assertTrue(shiftedPlan.isPhraseAligned)
    assertTrue(shiftedPlan.vocalOverlapAvoided)
    assertTrue(
      "Expected outPointMs (${shiftedPlan.outPointMs}) >= vocalEndMs (183000)",
      shiftedPlan.outPointMs >= 183_000L,
    )

    // Strategy 2: Song A sings almost to the very end (no instrumental tail left after vocals),
    // so fade duration is shortened to finish before Song B's vocals enter at 5_000ms.
    val songASingingToEnd =
      sampleAnalysis(
        songId = 3L,
        durationMs = 200_000L,
        bpm = 120f,
        outroStartMs = 180_000L,
        vocalStartMs = 18_000L,
        vocalEndMs = 198_000L,
        energyCurve = List(135) { 0.75f },
      )
    val trimmedPlan =
      MixPointPlanner.planTransition(
        analysisA = songASingingToEnd,
        durationAMs = 200_000L,
        analysisB = songB,
        durationBMs = 190_000L,
        configuredMaxFadeMs = 8_000L,
      )
    assertTrue(trimmedPlan.isPhraseAligned)
    assertTrue(trimmedPlan.vocalOverlapAvoided)
    assertTrue(
      "Expected fade (${trimmedPlan.fadeDurationMs}ms) to complete before Song B vocals (${songB.vocalStartMs - trimmedPlan.inPointMs}ms)",
      trimmedPlan.fadeDurationMs <= (songB.vocalStartMs - trimmedPlan.inPointMs),
    )
  }

  @Test
  fun `planTransition falls back to plain crossfade when either song lacks usable analysis`() {
    val analyzed = sampleAnalysis(songId = 1L, durationMs = 180_000L)
    val failedSentinel = sampleAnalysis(songId = 2L, durationMs = 160_000L, bpm = 0f, energyCurve = emptyList())

    val missingSecond =
      MixPointPlanner.planTransition(
        analysisA = analyzed,
        durationAMs = 180_000L,
        analysisB = null,
        durationBMs = 160_000L,
        configuredMaxFadeMs = 8_000L,
      )
    assertFalse(missingSecond.isPhraseAligned)
    assertEquals(172_000L, missingSecond.outPointMs)
    assertEquals(0L, missingSecond.inPointMs)
    assertEquals(8_000L, missingSecond.fadeDurationMs)

    val failedFirst =
      MixPointPlanner.planTransition(
        analysisA = failedSentinel,
        durationAMs = 160_000L,
        analysisB = analyzed,
        durationBMs = 180_000L,
        configuredMaxFadeMs = 8_000L,
      )
    assertFalse(failedFirst.isPhraseAligned)
    assertEquals(152_000L, failedFirst.outPointMs)
    assertEquals(0L, failedFirst.inPointMs)
    assertEquals(8_000L, failedFirst.fadeDurationMs)
  }
}
