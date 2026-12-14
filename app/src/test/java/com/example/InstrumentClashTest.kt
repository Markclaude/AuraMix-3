package com.example

import com.example.data.analysis.InstrumentTag
import com.example.data.analysis.MixSegmentFeatures
import com.example.data.analysis.SpectralInstrumentTagger
import com.example.data.analysis.TransitionStyle
import com.example.data.analysis.TransitionStylePlanner
import com.example.data.db.SongAnalysisEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InstrumentClashTest {

  private val tagger = SpectralInstrumentTagger()

  @Test
  fun spectralTaggerDetectsDrumsAndVocalsWithinMixSegment() {
    val features =
      MixSegmentFeatures(
        frameCount = 200,
        subBassRatio = 0.25f,
        warmLowMidRatio = 0.14f,
        coreMidRatio = 0.36f,
        upperHarmonicRatio = 0.15f,
        highAirRatio = 0.28f,
        meanDrumFlux = 0.38f,
        meanVocalScore = 0.34f,
        attackSharpness = 0.32f,
        spectralPeakiness = 0.35f,
        sustainSmoothness = 0.30f,
      )

    val tags = tagger.tagSegment(features)
    assertTrue(InstrumentTag.DRUMS in tags)
    assertTrue(InstrumentTag.VOCALS in tags)
    assertFalse(tagger.isNeuralModelLoaded)
  }

  @Test
  fun drumsOverlapIsNotPenalizedAsMelodicClash() {
    val clash =
      tagger.assessClash(
        outroInstruments = setOf(InstrumentTag.DRUMS),
        introInstruments = setOf(InstrumentTag.DRUMS),
        keyScore = 70,
      )
    assertEquals(0, clash.penaltyPoints)
    assertEquals(0, clash.severity)
  }

  @Test
  fun strongGuitarAndVocalClashDowngradesLongBeatmatchBlend() {
    val trackA =
      fakeAnalysis(
        songId = 1L,
        bpm = 124f,
        key = "Am",
        energy = 0.68f,
        outroInstrumentsCsv = "GUITAR,VOCALS,DRUMS",
      )
    val trackB =
      fakeAnalysis(
        songId = 2L,
        bpm = 124f,
        key = "F#",
        energy = 0.66f,
        introInstrumentsCsv = "GUITAR,VOCALS,DRUMS",
      )

    val plan =
      TransitionStylePlanner.planStyledTransition(
        analysisA = trackA,
        durationAMs = trackA.durationMs,
        genreA = "Rock",
        analysisB = trackB,
        durationBMs = trackB.durationMs,
        genreB = "Rock",
        configuredMaxFadeMs = 16_000L,
        moodA = "Energetic",
        moodB = "Energetic",
      )

    // Clashing outro guitar+vocals into intro guitar+vocals must NOT force an 8-16 bar beatmatch blend
    assertTrue(plan.style != TransitionStyle.BEATMATCH_BLEND_WITH_BASS_SWAP)
    assertTrue(plan.basePlan.fadeDurationMs <= 6_000L)
    assertTrue(plan.compatibility.instrumentClashPenalty > 0)
  }

  private fun fakeAnalysis(
    songId: Long,
    bpm: Float,
    key: String,
    energy: Float,
    introInstrumentsCsv: String = "",
    outroInstrumentsCsv: String = "",
  ): SongAnalysisEntity =
    SongAnalysisEntity(
      songId = songId,
      fileSizeBytes = 1000L,
      dateModifiedSec = 1000L,
      durationMs = 200_000L,
      bpm = bpm,
      bpmConfidence = 0.9f,
      firstBeatMs = 200L,
      downbeatPhase = 0,
      beatTimesMsCsv = "200,680,1160",
      energyCurveCsv = List(135) { energy }.joinToString(","),
      bassCurveCsv = List(135) { 0.55f }.joinToString(","),
      drumCurveCsv = List(135) { 0.55f }.joinToString(","),
      introEndMs = 18_000L,
      outroStartMs = 180_000L,
      vocalStartMs = 20_000L,
      vocalEndMs = 170_000L,
      musicalKey = key,
      keyConfidence = 0.85f,
      loudnessDb = -8f,
      avgEnergy = energy,
      avgBass = 0.55f,
      avgDrums = 0.55f,
      mixInPointMs = 200L,
      mixOutPointMs = 165_000L,
      mood = "Energetic",
      acousticStyle = "Rhythmic / Driving",
      introInstrumentsCsv = introInstrumentsCsv,
      outroInstrumentsCsv = outroInstrumentsCsv,
      instrumentSource = "DSP_SEGMENTS_V1",
      analysisDurationMs = 140L,
      analyzedAtMs = 1L,
    )
}
