package com.example.data.analysis

import com.example.data.db.SongAnalysisEntity
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class TransitionStyle(val displayLabel: String) {
  BEATMATCH_BLEND_WITH_BASS_SWAP("Beat-Matched Blend + Bass Swap"),
  DOWNBEAT_FILTER_SWEEP("Downbeat Blend + Filter Sweep"),
  DOWNBEAT_ECHO_OUT("Downbeat Blend + Echo-Out"),
  BEAT_CUT("Clean Beat Cut"),
  SHORT_FADE("Short Downbeat Fade"),
  PLAIN_FALLBACK("Plain Crossfade"),
}

data class CompatibilityBreakdown(
  val totalScore: Int,
  val bpmScore: Int,
  val keyScore: Int,
  val energyScore: Int,
  val genreScore: Int,
  val moodScore: Int,
  val bpmGapPct: Float,
  val moodA: String,
  val moodB: String,
  val styleA: String,
  val styleB: String,
  val instrumentClashPenalty: Int = 0,
  val instrumentSummary: String = "",
  val clashNote: String = "",
)

data class StyledTransitionPlan(
  val basePlan: TransitionPlan,
  val style: TransitionStyle,
  val styleLabel: String,
  val compatibility: CompatibilityBreakdown,
  val incomingTempoScale: Float,
  val applyBassSwap: Boolean,
  val notes: String,
)

object TransitionStylePlanner {
  private const val MAX_TEMPO_STRETCH = 0.08f
  private const val SIMILAR_SCORE_THRESHOLD = 68
  private const val DIFFERENT_SCORE_THRESHOLD = 40
  private val instrumentTagger: InstrumentTagger = SpectralInstrumentTagger()

  fun planStyledTransition(
    analysisA: SongAnalysisEntity?,
    durationAMs: Long,
    genreA: String,
    analysisB: SongAnalysisEntity?,
    durationBMs: Long,
    genreB: String,
    configuredMaxFadeMs: Long,
    moodA: String = "",
    moodB: String = "",
    tempoMatchingEnabled: Boolean = true,
  ): StyledTransitionPlan {
    val fallbackBase =
      MixPointPlanner.planTransition(
        analysisA = analysisA,
        durationAMs = durationAMs,
        analysisB = analysisB,
        durationBMs = durationBMs,
        configuredMaxFadeMs = configuredMaxFadeMs,
      )

    if (!MixPointPlanner.hasUsableAnalysis(analysisA) ||
      !MixPointPlanner.hasUsableAnalysis(analysisB) ||
      configuredMaxFadeMs <= 0L
    ) {
      return StyledTransitionPlan(
        basePlan = fallbackBase,
        style = TransitionStyle.PLAIN_FALLBACK,
        styleLabel = TransitionStyle.PLAIN_FALLBACK.displayLabel,
        compatibility =
          CompatibilityBreakdown(
            totalScore = 0,
            bpmScore = 0,
            keyScore = 0,
            energyScore = 0,
            genreScore = 0,
            moodScore = 0,
            bpmGapPct = 0f,
            moodA = moodA.ifBlank { analysisA?.mood.orEmpty() },
            moodB = moodB.ifBlank { analysisB?.mood.orEmpty() },
            styleA = genreA.ifBlank { analysisA?.acousticStyle.orEmpty() },
            styleB = genreB.ifBlank { analysisB?.acousticStyle.orEmpty() },
          ),
        incomingTempoScale = 1.0f,
        applyBassSwap = false,
        notes = "Plain equal-power fallback (analysis pending for one or both tracks)",
      )
    }

    val a = analysisA!!
    val b = analysisB!!
    val compat = scoreCompatibility(a, genreA, b, genreB, moodA, moodB)
    val clash =
      instrumentTagger.assessClash(
        outroInstruments = SpectralInstrumentTagger.fromCsv(a.outroInstrumentsCsv),
        introInstruments = SpectralInstrumentTagger.fromCsv(b.introInstrumentsCsv),
        keyScore = compat.keyScore,
      )

    val safeDurA = max(durationAMs, a.durationMs)
    val safeDurB = max(durationBMs, b.durationMs)
    val outPointMs = fallbackBase.outPointMs
    val inPointMs = fallbackBase.inPointMs
    val remainingA = (safeDurA - outPointMs - 120L).coerceAtLeast(0L)
    val remainingB = (safeDurB - inPointMs - 120L).coerceAtLeast(0L)
    val maxTrackTailMs = min(remainingA, remainingB)

    // Hard anti-clash guards: never force a long beat-matched blend when BPM, key, energy,
    // vocals, or mix-zone foreground instruments clash strongly.
    val effectiveMaxTempoGap = if (tempoMatchingEnabled) MAX_TEMPO_STRETCH + 0.005f else 0.025f
    val canBeatmatchTempo = compat.bpmGapPct <= effectiveMaxTempoGap
    val severeKeyOrEnergyClash = compat.keyScore < 35 || compat.energyScore < 38
    val severeVocalClash =
      a.vocalEndMs > outPointMs &&
        b.vocalStartMs in 0L until (inPointMs + 3_000L)
    val severeInstrumentClash = clash.severity >= 2

    return when {
      compat.totalScore >= SIMILAR_SCORE_THRESHOLD &&
        canBeatmatchTempo &&
        !severeKeyOrEnergyClash &&
        !severeVocalClash &&
        !severeInstrumentClash -> {
        buildSimilarBeatmatchPlan(
          a = a,
          b = b,
          safeDurA = safeDurA,
          safeDurB = safeDurB,
          baseOutMs = outPointMs,
          baseInMs = inPointMs,
          maxTrackTailMs = maxTrackTailMs,
          configuredMaxFadeMs = configuredMaxFadeMs,
          compat = compat,
          clash = clash,
          tempoMatchingEnabled = tempoMatchingEnabled,
        )
      }

      compat.totalScore >= DIFFERENT_SCORE_THRESHOLD &&
        !(compat.bpmGapPct > 0.22f && compat.keyScore < 30) -> {
        buildDifferentDownbeatPlan(
          a = a,
          b = b,
          baseOutMs = outPointMs,
          baseInMs = inPointMs,
          maxTrackTailMs = maxTrackTailMs,
          configuredMaxFadeMs = configuredMaxFadeMs,
          compat = compat,
          clash = clash,
        )
      }

      else -> {
        buildClashingCutOrShortFadePlan(
          a = a,
          safeDurA = safeDurA,
          baseOutMs = outPointMs,
          baseInMs = inPointMs,
          maxTrackTailMs = maxTrackTailMs,
          configuredMaxFadeMs = configuredMaxFadeMs,
          compat = compat,
          clash = clash,
        )
      }
    }
  }

  private fun buildSimilarBeatmatchPlan(
    a: SongAnalysisEntity,
    b: SongAnalysisEntity,
    safeDurA: Long,
    safeDurB: Long,
    baseOutMs: Long,
    baseInMs: Long,
    maxTrackTailMs: Long,
    configuredMaxFadeMs: Long,
    compat: CompatibilityBreakdown,
    clash: InstrumentClashAssessment,
    tempoMatchingEnabled: Boolean,
  ): StyledTransitionPlan {
    val barMsA = (240_000.0 / a.bpm.toDouble()).toLong().coerceAtLeast(800L)
    val stretchRatio =
      if (tempoMatchingEnabled) {
        (a.bpm / b.bpm).coerceIn(1f - MAX_TEMPO_STRETCH, 1f + MAX_TEMPO_STRETCH)
      } else {
        1.0f
      }
    val stretchPct = (stretchRatio - 1f) * 100f

    // Target 8 to 16 bars for similar tracks, capping overlap when mild instrument clash exists
    val baseFullRange =
      if (configuredMaxFadeMs < 8_000L) configuredMaxFadeMs
      else max(configuredMaxFadeMs, 16 * barMsA).coerceAtMost(36_000L)
    val allowFullPhraseRange = min(baseFullRange, clash.recommendedMaxFadeMs)

    val desiredBars = if (compat.totalScore >= 84 && allowFullPhraseRange >= 14 * barMsA) 16 else 8
    var fadeMs = min(desiredBars * barMsA, allowFullPhraseRange)

    // Ensure enough audio after outPointMs; if Song A's outro was short, step back by 8-bar phrase if needed
    var outMs = baseOutMs
    if (safeDurA - outMs - 120L < fadeMs) {
      val steppedBack = (outMs - 8 * barMsA)
      if (steppedBack >= (safeDurA * 0.45).toLong()) {
        outMs = steppedBack
      }
    }
    val availA = (safeDurA - outMs - 120L).coerceAtLeast(0L)
    val availB = (safeDurB - baseInMs - 120L).coerceAtLeast(0L)
    val usableCap = min(availA, availB).coerceAtMost(allowFullPhraseRange)

    fadeMs =
      when {
        usableCap >= 16 * barMsA && compat.totalScore >= 84 -> 16 * barMsA
        usableCap >= 8 * barMsA -> 8 * barMsA
        usableCap >= 4 * barMsA -> 4 * barMsA
        else -> usableCap.coerceAtLeast(min(2_500L, maxTrackTailMs))
      }

    // Keep vocals safe if Song A sings near outMs and Song B sings early
    var vocalSafe = false
    if (a.vocalEndMs > outMs && b.vocalStartMs in 0L until (baseInMs + fadeMs)) {
      val bHeadroom = (b.vocalStartMs - baseInMs).coerceAtLeast(4 * barMsA)
      if (bHeadroom < fadeMs) {
        fadeMs = min(fadeMs, bHeadroom)
        vocalSafe = true
      }
    }

    val barsActual = (fadeMs.toFloat() / barMsA.toFloat()).roundToInt().coerceAtLeast(1)
    val stretchTag =
      if (abs(stretchPct) < 0.3f) "exact BPM"
      else String.format(java.util.Locale.US, "%+.1f%% stretch", stretchPct)
    val clashSuffix = if (clash.summary.isNotBlank()) " • ${clash.summary}" else ""

    return StyledTransitionPlan(
      basePlan =
        TransitionPlan(
          isPhraseAligned = true,
          outPointMs = outMs,
          inPointMs = baseInMs,
          fadeDurationMs = fadeMs,
          vocalOverlapAvoided = vocalSafe || clash.severity > 0,
          reason = "${barsActual}-bar beatmatch ($stretchTag) + bass swap",
        ),
      style = TransitionStyle.BEATMATCH_BLEND_WITH_BASS_SWAP,
      styleLabel = TransitionStyle.BEATMATCH_BLEND_WITH_BASS_SWAP.displayLabel,
      compatibility = compat,
      incomingTempoScale = stretchRatio,
      applyBassSwap = true,
      notes =
        "Score ${compat.totalScore}/100 (BPM ${compat.bpmScore}, Key ${compat.keyScore}, Energy ${compat.energyScore}) • $barsActual bars, $stretchTag, bass swap$clashSuffix",
    )
  }

  private fun buildDifferentDownbeatPlan(
    a: SongAnalysisEntity,
    b: SongAnalysisEntity,
    baseOutMs: Long,
    baseInMs: Long,
    maxTrackTailMs: Long,
    configuredMaxFadeMs: Long,
    compat: CompatibilityBreakdown,
    clash: InstrumentClashAssessment,
  ): StyledTransitionPlan {
    val barMsA = (240_000.0 / a.bpm.toDouble()).toLong().coerceAtLeast(800L)
    val effectiveCeiling = min(min(6_000L, configuredMaxFadeMs), clash.recommendedMaxFadeMs)
    val targetFloor = min(2_500L, effectiveCeiling)
    val targetCeiling = effectiveCeiling.coerceAtLeast(targetFloor)
    val twoBars = 2 * barMsA
    val oneBar = barMsA
    val desiredFade =
      when {
        twoBars in targetFloor..targetCeiling -> twoBars
        oneBar in targetFloor..targetCeiling -> oneBar
        else -> ((targetFloor + targetCeiling) / 2L).coerceIn(targetFloor, targetCeiling)
      }
    var fadeMs = min(desiredFade, maxTrackTailMs).coerceAtLeast(min(2_000L, maxTrackTailMs))

    var vocalSafe = false
    if (a.vocalEndMs > baseOutMs && b.vocalStartMs in 0L until (baseInMs + fadeMs)) {
      val headroom = (b.vocalStartMs - baseInMs).coerceAtLeast(2_500L)
      fadeMs = min(fadeMs, headroom)
      vocalSafe = true
    }

    // Use Echo-Out when outgoing energy drops cleanly, keys diverge, or melodic instruments clash
    val useEcho =
      compat.keyScore < 55 ||
        clash.severity >= 1 ||
        (a.energyCurveCsv.isNotBlank() && a.avgEnergy > b.avgEnergy + 0.12f)
    val style =
      if (useEcho) TransitionStyle.DOWNBEAT_ECHO_OUT
      else TransitionStyle.DOWNBEAT_FILTER_SWEEP
    val fxTag = if (useEcho) "echo-out" else "HP filter sweep"
    val clashSuffix = if (clash.summary.isNotBlank()) " • ${clash.summary}" else ""

    return StyledTransitionPlan(
      basePlan =
        TransitionPlan(
          isPhraseAligned = true,
          outPointMs = baseOutMs,
          inPointMs = baseInMs,
          fadeDurationMs = fadeMs,
          vocalOverlapAvoided = vocalSafe || clash.severity > 0,
          reason = "Downbeat ${(fadeMs / 1000f).roundToInt()}s + $fxTag",
        ),
      style = style,
      styleLabel = style.displayLabel,
      compatibility = compat,
      incomingTempoScale = 1.0f,
      applyBassSwap = false,
      notes =
        "Score ${compat.totalScore}/100 (different BPM/key/mood) • %.1fs downbeat blend with $fxTag%s"
          .format(java.util.Locale.US, fadeMs / 1000f, clashSuffix),
    )
  }

  private fun buildClashingCutOrShortFadePlan(
    a: SongAnalysisEntity,
    safeDurA: Long,
    baseOutMs: Long,
    baseInMs: Long,
    maxTrackTailMs: Long,
    configuredMaxFadeMs: Long,
    compat: CompatibilityBreakdown,
    clash: InstrumentClashAssessment,
  ): StyledTransitionPlan {
    // Push out-point closer to the end if long outro isn't needed for a short cut/fade
    val beatMsA = (60_000.0 / a.bpm.toDouble()).toLong().coerceAtLeast(250L)
    val useCleanCut = compat.totalScore < 28 || compat.bpmGapPct > 0.20f || compat.keyScore < 25

    val fadeMs =
      if (useCleanCut) {
        // Ultra-fast 350ms de-click cut right on the downbeat
        min(350L, maxTrackTailMs).coerceAtLeast(150L)
      } else {
        min(min(2_000L, configuredMaxFadeMs), maxTrackTailMs).coerceAtLeast(min(1_000L, maxTrackTailMs))
      }

    val style = if (useCleanCut) TransitionStyle.BEAT_CUT else TransitionStyle.SHORT_FADE
    val outMs =
      if (safeDurA - baseOutMs > 24_000L) {
        // Snap closer to outro start on a beat so we don't chop 25s early for a 0.35s cut
        val beatsFromStart = ((baseOutMs - a.firstBeatMs) / beatMsA).coerceAtLeast(0L)
        val stepBeats = ((safeDurA - baseOutMs - 10_000L) / beatMsA / 4L).coerceAtLeast(0L) * 4L
        min(safeDurA - max(fadeMs + 500L, 2_000L), a.firstBeatMs + (beatsFromStart + stepBeats) * beatMsA)
      } else {
        baseOutMs
      }
    val clashSuffix = if (clash.summary.isNotBlank()) " • ${clash.summary}" else ""

    return StyledTransitionPlan(
      basePlan =
        TransitionPlan(
          isPhraseAligned = true,
          outPointMs = outMs,
          inPointMs = baseInMs,
          fadeDurationMs = fadeMs,
          vocalOverlapAvoided = true,
          reason = if (useCleanCut) "Clean beat cut (clash guard)" else "Short fade (clash guard)",
        ),
      style = style,
      styleLabel = style.displayLabel,
      compatibility = compat,
      incomingTempoScale = 1.0f,
      applyBassSwap = false,
      notes =
        "Score ${compat.totalScore}/100 (BPM gap ${(compat.bpmGapPct * 100).roundToInt()}%, Key ${compat.keyScore}) • avoided long blend$clashSuffix",
    )
  }

  fun scoreCompatibility(
    a: SongAnalysisEntity,
    genreA: String,
    b: SongAnalysisEntity,
    genreB: String,
    moodOverrideA: String = "",
    moodOverrideB: String = "",
  ): CompatibilityBreakdown {
    // 1. BPM Gap Score (0..1)
    val maxBpm = max(a.bpm, b.bpm).coerceAtLeast(1f)
    val bpmGapPct = abs(a.bpm - b.bpm) / maxBpm
    val bpmScoreF =
      when {
        bpmGapPct <= 0.03f -> 1.0f
        bpmGapPct <= 0.085f -> 1.0f - ((bpmGapPct - 0.03f) / 0.055f) * 0.28f
        bpmGapPct <= 0.16f -> 0.72f - ((bpmGapPct - 0.085f) / 0.075f) * 0.47f
        bpmGapPct <= 0.28f -> 0.25f - ((bpmGapPct - 0.16f) / 0.12f) * 0.25f
        else -> 0f
      }.coerceIn(0f, 1f)

    // 2. Camelot Key Score (0..1)
    val keyScoreF = scoreCamelotKeys(a.musicalKey, a.keyConfidence, b.musicalKey, b.keyConfidence)

    // 3. Energy & Dynamics Score (0..1)
    val energyDiff = abs(a.avgEnergy - b.avgEnergy)
    val drumDiff = abs(a.avgDrums - b.avgDrums)
    val loudDiff = abs(a.loudnessDb - b.loudnessDb) / 24f
    val combinedEnergyDelta = energyDiff * 0.55f + drumDiff * 0.25f + loudDiff.coerceIn(0f, 1f) * 0.20f
    val energyScoreF = (1f - (combinedEnergyDelta / 0.55f)).coerceIn(0f, 1f)

    // 4. Genre / Acoustic Style Score (0..1)
    val resolvedStyleA = a.acousticStyle.ifBlank {
      DspFeatureExtractor.classifyMoodAndStyle(a.bpm, a.avgEnergy, a.avgBass, a.avgDrums, a.musicalKey).second
    }
    val resolvedStyleB = b.acousticStyle.ifBlank {
      DspFeatureExtractor.classifyMoodAndStyle(b.bpm, b.avgEnergy, b.avgBass, b.avgDrums, b.musicalKey).second
    }
    val genreScoreF = scoreGenreOrStyle(genreA, resolvedStyleA, genreB, resolvedStyleB)

    // 5. Mood Score (0..1)
    val resolvedMoodA = moodOverrideA.ifBlank {
      a.mood.ifBlank {
        DspFeatureExtractor.classifyMoodAndStyle(a.bpm, a.avgEnergy, a.avgBass, a.avgDrums, a.musicalKey).first
      }
    }
    val resolvedMoodB = moodOverrideB.ifBlank {
      b.mood.ifBlank {
        DspFeatureExtractor.classifyMoodAndStyle(b.bpm, b.avgEnergy, b.avgBass, b.avgDrums, b.musicalKey).first
      }
    }
    val moodScoreF = scoreMoods(resolvedMoodA, resolvedMoodB)

    val keyScoreInt = (keyScoreF * 100f).roundToInt()
    val clash =
      instrumentTagger.assessClash(
        outroInstruments = SpectralInstrumentTagger.fromCsv(a.outroInstrumentsCsv),
        introInstruments = SpectralInstrumentTagger.fromCsv(b.introInstrumentsCsv),
        keyScore = keyScoreInt,
      )
    val instSummary =
      SpectralInstrumentTagger.formatSummary(a.outroInstrumentsCsv, b.introInstrumentsCsv)

    val rawTotal =
      ((bpmScoreF * 0.32f +
        keyScoreF * 0.22f +
        energyScoreF * 0.22f +
        genreScoreF * 0.12f +
        moodScoreF * 0.12f) * 100f)
        .roundToInt()
    val total = (rawTotal - clash.penaltyPoints).coerceIn(0, 100)

    return CompatibilityBreakdown(
      totalScore = total,
      bpmScore = (bpmScoreF * 100f).roundToInt(),
      keyScore = keyScoreInt,
      energyScore = (energyScoreF * 100f).roundToInt(),
      genreScore = (genreScoreF * 100f).roundToInt(),
      moodScore = (moodScoreF * 100f).roundToInt(),
      bpmGapPct = bpmGapPct,
      moodA = resolvedMoodA,
      moodB = resolvedMoodB,
      styleA = genreA.ifBlank { resolvedStyleA },
      styleB = genreB.ifBlank { resolvedStyleB },
      instrumentClashPenalty = clash.penaltyPoints,
      instrumentSummary = instSummary,
      clashNote = clash.summary,
    )
  }

  private fun scoreCamelotKeys(
    keyA: String,
    confA: Float,
    keyB: String,
    confB: Float,
  ): Float {
    val camA = CAMELOT_MAP[keyA]
    val camB = CAMELOT_MAP[keyB]
    if (camA == null || camB == null || confA < 0.15f || confB < 0.15f) {
      return 0.55f
    }

    val rawDiff = abs(camA.first - camB.first)
    val wheelDist = min(rawDiff, 12 - rawDiff)
    val sameMode = camA.second == camB.second

    return when {
      wheelDist == 0 && sameMode -> 1.0f
      wheelDist == 0 && !sameMode -> 0.90f // Relative major/minor (e.g. 8A <-> 8B)
      wheelDist == 1 && sameMode -> 0.90f // Adjacent +/-1 same mode
      wheelDist == 1 && !sameMode -> 0.55f
      wheelDist == 2 -> 0.50f
      wheelDist == 3 -> 0.28f
      else -> 0.08f
    }
  }

  private fun scoreGenreOrStyle(
    genreA: String,
    styleA: String,
    genreB: String,
    styleB: String,
  ): Float {
    val normA = genreA.trim().lowercase()
    val normB = genreB.trim().lowercase()
    if (normA.isNotEmpty() && normB.isNotEmpty()) {
      if (normA == normB) return 1.0f
      val famA = genreFamily(normA)
      val famB = genreFamily(normB)
      return when {
        famA == famB -> 0.82f
        (famA == "electronic" && famB == "pop") || (famA == "pop" && famB == "electronic") -> 0.58f
        (famA == "hiphop" && famB == "pop") || (famA == "pop" && famB == "hiphop") -> 0.55f
        (famA == "rock" && famB == "pop") || (famA == "pop" && famB == "rock") -> 0.50f
        else -> 0.15f
      }
    }

    // Fallback: compare coarse acoustic profile without fabricating ID3 genres
    if (styleA == styleB) return 0.85f
    val order = listOf("Ambient / Soft", "Melodic / Mid-Tempo", "Rhythmic / Driving", "Club / Bass")
    val iA = order.indexOf(styleA)
    val iB = order.indexOf(styleB)
    if (iA >= 0 && iB >= 0) {
      return when (abs(iA - iB)) {
        1 -> 0.55f
        2 -> 0.30f
        else -> 0.12f
      }
    }
    return 0.45f
  }

  private fun genreFamily(g: String): String =
    when {
      "house" in g || "techno" in g || "trance" in g || "edm" in g || "electro" in g || "dance" in g || "drum" in g ->
        "electronic"
      "hip" in g || "rap" in g || "trap" in g || "r&b" in g || "rnb" in g || "soul" in g || "lo-fi" in g || "lofi" in g ->
        "hiphop"
      "rock" in g || "metal" in g || "punk" in g || "indie" in g || "alt" in g ->
        "rock"
      "jazz" in g || "blues" in g || "classical" in g || "ambient" in g || "acoustic" in g || "folk" in g ->
        "acoustic"
      "pop" in g || "disco" in g || "funk" in g ->
        "pop"
      else -> g
    }

  private fun scoreMoods(moodA: String, moodB: String): Float {
    val normA = moodA.trim().lowercase()
    val normB = moodB.trim().lowercase()
    if (normA.isEmpty() || normB.isEmpty()) return 0.50f
    if (normA == normB) return 1.0f

    val bandA = moodBand(normA)
    val bandB = moodBand(normB)
    return when {
      bandA == bandB -> 0.80f
      (bandA == "high" && bandB == "mid") || (bandA == "mid" && bandB == "high") -> 0.54f
      (bandA == "mid" && bandB == "low") || (bandA == "low" && bandB == "mid") -> 0.54f
      else -> 0.16f
    }
  }

  private fun moodBand(moodLower: String): String =
    when (moodLower) {
      "workout", "energetic", "euphoric" -> "high"
      "upbeat", "groovy", "late night", "focus" -> "mid"
      else -> "low" // chill, melancholic, moody
    }

  private val CAMELOT_MAP =
    mapOf(
      "Abm" to (1 to 'A'),
      "G#m" to (1 to 'A'),
      "B" to (1 to 'B'),
      "Ebm" to (2 to 'A'),
      "D#m" to (2 to 'A'),
      "F#" to (2 to 'B'),
      "Gb" to (2 to 'B'),
      "Bbm" to (3 to 'A'),
      "A#m" to (3 to 'A'),
      "C#" to (3 to 'B'),
      "Db" to (3 to 'B'),
      "Fm" to (4 to 'A'),
      "Ab" to (4 to 'B'),
      "G#" to (4 to 'B'),
      "Cm" to (5 to 'A'),
      "Eb" to (5 to 'B'),
      "D#" to (5 to 'B'),
      "Gm" to (6 to 'A'),
      "Bb" to (6 to 'B'),
      "A#" to (6 to 'B'),
      "Dm" to (7 to 'A'),
      "F" to (7 to 'B'),
      "Am" to (8 to 'A'),
      "C" to (8 to 'B'),
      "Em" to (9 to 'A'),
      "G" to (9 to 'B'),
      "Bm" to (10 to 'A'),
      "D" to (10 to 'B'),
      "F#m" to (11 to 'A'),
      "Gbm" to (11 to 'A'),
      "A" to (11 to 'B'),
      "C#m" to (12 to 'A'),
      "Dbm" to (12 to 'A'),
      "E" to (12 to 'B'),
    )
}
