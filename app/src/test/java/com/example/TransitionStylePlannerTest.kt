package com.example

import com.example.data.analysis.TransitionStyle
import com.example.data.analysis.TransitionStylePlanner
import com.example.data.db.SongAnalysisEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransitionStylePlannerTest {

  private fun trackAnalysis(
    songId: Long,
    bpm: Float,
    key: String,
    avgEnergy: Float = 0.72f,
    avgBass: Float = 0.65f,
    avgDrums: Float = 0.62f,
    loudnessDb: Float = -9f,
    mood: String = "",
    acousticStyle: String = "",
    durationMs: Long = 200_000L,
  ): SongAnalysisEntity =
    SongAnalysisEntity(
      songId = songId,
      fileSizeBytes = 2000L,
      dateModifiedSec = 1000L,
      durationMs = durationMs,
      bpm = bpm,
      bpmConfidence = 0.85f,
      firstBeatMs = 0L,
      downbeatPhase = 0,
      beatTimesMsCsv = "0,500,1000",
      energyCurveCsv = List(135) { if (it >= 115) 0.25f else avgEnergy }.joinToString(","),
      bassCurveCsv = List(135) { avgBass }.joinToString(","),
      drumCurveCsv = List(135) { avgDrums }.joinToString(","),
      introEndMs = 16_000L,
      outroStartMs = 180_000L,
      vocalStartMs = 20_000L,
      vocalEndMs = 170_000L,
      musicalKey = key,
      keyConfidence = 0.80f,
      loudnessDb = loudnessDb,
      avgEnergy = avgEnergy,
      avgBass = avgBass,
      avgDrums = avgDrums,
      mixInPointMs = 0L,
      mixOutPointMs = 160_000L,
      mood = mood,
      acousticStyle = acousticStyle,
      analyzedAtMs = 100L,
    )

  @Test
  fun `similar songs select 8 to 16 bar beatmatched blend with bass swap and max 8pct stretch`() {
    val songA = trackAnalysis(1L, bpm = 124f, key = "Am", avgEnergy = 0.75f, mood = "Energetic")
    val songB = trackAnalysis(2L, bpm = 119f, key = "C", avgEnergy = 0.72f, mood = "Energetic") // relative major (8A <-> 8B), +4.2% stretch

    val plan =
      TransitionStylePlanner.planStyledTransition(
        analysisA = songA,
        durationAMs = 200_000L,
        genreA = "House",
        analysisB = songB,
        durationBMs = 200_000L,
        genreB = "Tech House",
        configuredMaxFadeMs = 24_000L,
      )

    assertEquals(TransitionStyle.BEATMATCH_BLEND_WITH_BASS_SWAP, plan.style)
    assertTrue(plan.compatibility.totalScore >= 68)
    assertTrue(plan.applyBassSwap)
    // Incoming tempo scale matches 124 / 119 (~1.042), well within 8% cap
    assertEquals(124f / 119f, plan.incomingTempoScale, 0.005f)
    assertTrue(plan.incomingTempoScale in 0.92f..1.08f)

    // Length between 8 and 16 bars at 124 BPM (~15.5s .. 31s)
    val barMsA = (240_000.0 / 124.0).toLong()
    assertTrue(plan.basePlan.fadeDurationMs >= 8 * barMsA - 200L)
    assertTrue(plan.basePlan.fadeDurationMs <= 16 * barMsA + 200L)
  }

  @Test
  fun `different songs select 3 to 6s downbeat filter sweep or echo-out without tempo warp`() {
    // 12% BPM gap exceeds 8% stretch limit, adjacent-ish energy -> Different songs
    val songA = trackAnalysis(1L, bpm = 120f, key = "C", avgEnergy = 0.72f)
    val songB = trackAnalysis(2L, bpm = 104f, key = "F", avgEnergy = 0.58f)

    val plan =
      TransitionStylePlanner.planStyledTransition(
        analysisA = songA,
        durationAMs = 200_000L,
        genreA = "Pop",
        analysisB = songB,
        durationBMs = 200_000L,
        genreB = "Hip-Hop",
        configuredMaxFadeMs = 16_000L,
      )

    assertTrue(
      "Expected filter sweep or echo-out, got ${plan.style}",
      plan.style == TransitionStyle.DOWNBEAT_FILTER_SWEEP ||
        plan.style == TransitionStyle.DOWNBEAT_ECHO_OUT,
    )
    assertFalse(plan.applyBassSwap)
    assertEquals(1.0f, plan.incomingTempoScale, 0.001f)
    assertTrue(
      "Expected 3-6s blend, got ${plan.basePlan.fadeDurationMs}ms",
      plan.basePlan.fadeDurationMs in 3_000L..6_000L,
    )
  }

  @Test
  fun `clashing songs never force a long blend and pick beat cut or short fade`() {
    // Huge BPM gap (90 vs 145), clashing tritone keys (C vs F#), contrasting energy/mood/genre
    val songA = trackAnalysis(1L, bpm = 90f, key = "C", avgEnergy = 0.30f, avgDrums = 0.25f, loudnessDb = -18f, mood = "Chill")
    val songB = trackAnalysis(2L, bpm = 148f, key = "F#", avgEnergy = 0.90f, avgDrums = 0.85f, loudnessDb = -6f, mood = "Energetic")

    val plan =
      TransitionStylePlanner.planStyledTransition(
        analysisA = songA,
        durationAMs = 200_000L,
        genreA = "Classical",
        analysisB = songB,
        durationBMs = 200_000L,
        genreB = "Hard Techno",
        configuredMaxFadeMs = 24_000L,
      )

    assertTrue(plan.compatibility.totalScore < 40)
    assertTrue(
      "Expected BEAT_CUT or SHORT_FADE, got ${plan.style}",
      plan.style == TransitionStyle.BEAT_CUT || plan.style == TransitionStyle.SHORT_FADE,
    )
    assertFalse(plan.applyBassSwap)
    assertEquals(1.0f, plan.incomingTempoScale, 0.001f)
    assertTrue(
      "Must never force long blend between clashing songs, got ${plan.basePlan.fadeDurationMs}ms",
      plan.basePlan.fadeDurationMs <= 2_200L,
    )
  }

  @Test
  fun `missing analysis falls back cleanly to plain crossfade`() {
    val songA = trackAnalysis(1L, bpm = 120f, key = "Am")
    val plan =
      TransitionStylePlanner.planStyledTransition(
        analysisA = songA,
        durationAMs = 180_000L,
        genreA = "",
        analysisB = null,
        durationBMs = 180_000L,
        genreB = "",
        configuredMaxFadeMs = 8_000L,
      )

    assertEquals(TransitionStyle.PLAIN_FALLBACK, plan.style)
    assertFalse(plan.basePlan.isPhraseAligned)
    assertEquals(8_000L, plan.basePlan.fadeDurationMs)
  }

  @Test
  fun `explicit step 6 genre and mood tags influence compatibility score`() {
    val songA = trackAnalysis(1L, bpm = 124f, key = "Am", avgEnergy = 0.72f)
    val songB = trackAnalysis(2L, bpm = 124f, key = "Am", avgEnergy = 0.72f)

    val matchedPlan =
      TransitionStylePlanner.planStyledTransition(
        analysisA = songA,
        durationAMs = 200_000L,
        genreA = "House",
        analysisB = songB,
        durationBMs = 200_000L,
        genreB = "House",
        configuredMaxFadeMs = 24_000L,
        moodA = "Workout",
        moodB = "Workout",
      )

    val mismatchedPlan =
      TransitionStylePlanner.planStyledTransition(
        analysisA = songA,
        durationAMs = 200_000L,
        genreA = "House",
        analysisB = songB,
        durationBMs = 200_000L,
        genreB = "Classical",
        configuredMaxFadeMs = 24_000L,
        moodA = "Workout",
        moodB = "Chill",
      )

    assertEquals(100, matchedPlan.compatibility.genreScore)
    assertEquals(100, matchedPlan.compatibility.moodScore)
    assertEquals("Workout", matchedPlan.compatibility.moodA)
    assertTrue(matchedPlan.compatibility.totalScore > mismatchedPlan.compatibility.totalScore + 15)
  }

  @Test
  fun `disabling tempo matching preserves original speed and avoids stretching 4pct gap`() {
    val songA = trackAnalysis(1L, bpm = 124f, key = "Am", avgEnergy = 0.75f, mood = "Energetic")
    val songB = trackAnalysis(2L, bpm = 119f, key = "C", avgEnergy = 0.72f, mood = "Energetic")

    val plan =
      TransitionStylePlanner.planStyledTransition(
        analysisA = songA,
        durationAMs = 200_000L,
        genreA = "House",
        analysisB = songB,
        durationBMs = 200_000L,
        genreB = "House",
        configuredMaxFadeMs = 24_000L,
        tempoMatchingEnabled = false,
      )

    assertEquals(1.0f, plan.incomingTempoScale, 0.0001f)
    assertTrue(
      "Expected downbeat FX transition instead of stretched beatmatch when tempo matching is off, got ${plan.style}",
      plan.style == TransitionStyle.DOWNBEAT_FILTER_SWEEP ||
        plan.style == TransitionStyle.DOWNBEAT_ECHO_OUT,
    )
  }
}
