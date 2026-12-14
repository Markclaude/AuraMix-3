package com.example.data.analysis

import kotlin.math.max
import kotlin.math.min

enum class InstrumentTag(
  val displayName: String,
  val isMelodicForeground: Boolean,
) {
  GUITAR("Guitar", isMelodicForeground = true),
  PIANO("Piano", isMelodicForeground = true),
  STRINGS("Strings", isMelodicForeground = true),
  SYNTHS("Synths", isMelodicForeground = true),
  DRUMS("Drums", isMelodicForeground = false),
  VOCALS("Vocals", isMelodicForeground = true),
}

data class MixSegmentFeatures(
  val frameCount: Int,
  val subBassRatio: Float,
  val warmLowMidRatio: Float,
  val coreMidRatio: Float,
  val upperHarmonicRatio: Float,
  val highAirRatio: Float,
  val meanDrumFlux: Float,
  val meanVocalScore: Float,
  val attackSharpness: Float,
  val spectralPeakiness: Float,
  val sustainSmoothness: Float,
)

data class InstrumentClashAssessment(
  val penaltyPoints: Int,
  val severity: Int, // 0 = none, 1 = mild, 2 = strong
  val clashingInstruments: List<InstrumentTag>,
  val recommendedMaxFadeMs: Long,
  val summary: String,
)

/**
 * Abstraction for on-device mix-zone instrument tagging.
 * Designed so a compact INT8 TFLite/ONNX audio classifier can replace [SpectralInstrumentTagger]
 * without modifying WorkManager, Room, or the crossfade planner.
 */
interface InstrumentTagger {
  val backendName: String
  val isNeuralModelLoaded: Boolean

  fun tagSegment(features: MixSegmentFeatures?): Set<InstrumentTag>

  fun assessClash(
    outroInstruments: Set<InstrumentTag>,
    introInstruments: Set<InstrumentTag>,
    keyScore: Int,
  ): InstrumentClashAssessment
}

/**
 * Lightweight deterministic multi-band spectral/transient estimator operating strictly on the
 * already-decoded intro/outro mix zones (first ~24s and last ~28s).
 */
class SpectralInstrumentTagger : InstrumentTagger {
  override val backendName: String = "Segment Spectral DSP (TFLite-ready interface)"
  override val isNeuralModelLoaded: Boolean = false

  override fun tagSegment(features: MixSegmentFeatures?): Set<InstrumentTag> {
    if (features == null || features.frameCount < 25) return emptySet()

    val scores = LinkedHashMap<InstrumentTag, Float>(6)

    // Drums: strong transient percussion flux + low sub/kick & high hat energy
    val drumScore =
      (features.meanDrumFlux * 1.15f + features.subBassRatio * 0.45f + features.highAirRatio * 0.65f)
    if (drumScore >= 0.42f && features.meanDrumFlux >= 0.16f) {
      scores[InstrumentTag.DRUMS] = drumScore
    }

    // Vocals: formant energy band contrast + mid modulation
    val vocalScore =
      features.meanVocalScore * 1.4f + features.coreMidRatio * 0.35f + features.spectralPeakiness * 0.20f
    if (vocalScore >= 0.40f && features.meanVocalScore >= 0.16f) {
      scores[InstrumentTag.VOCALS] = vocalScore
    }

    // Guitar: warm low-mid body + plucked attack transients without excessive sub-bass synth dominance
    val guitarScore =
      features.warmLowMidRatio * 0.95f +
        features.coreMidRatio * 0.70f +
        features.attackSharpness * 0.45f -
        features.subBassRatio * 0.35f
    if (guitarScore >= 0.56f && features.warmLowMidRatio >= 0.19f && features.attackSharpness >= 0.24f) {
      scores[InstrumentTag.GUITAR] = guitarScore
    }

    // Piano: sharp percussive onset spikes with high tonal peakiness across mid harmonics
    val pianoScore =
      features.spectralPeakiness * 0.85f +
        features.attackSharpness * 0.80f +
        features.coreMidRatio * 0.65f -
        features.sustainSmoothness * 0.30f
    if (pianoScore >= 0.68f && features.spectralPeakiness >= 0.30f && features.attackSharpness >= 0.32f) {
      scores[InstrumentTag.PIANO] = pianoScore
    }

    // Strings: smooth sustained mid/upper-mid resonance with low transient attack sharpness
    val stringsScore =
      features.sustainSmoothness * 0.95f +
        features.coreMidRatio * 0.70f +
        features.warmLowMidRatio * 0.45f -
        features.attackSharpness * 0.45f
    if (stringsScore >= 0.62f && features.sustainSmoothness >= 0.42f) {
      scores[InstrumentTag.STRINGS] = stringsScore
    }

    // Synths: heavy electronic sub + crisp upper harmonics/buzz brightness
    val synthScore =
      features.subBassRatio * 0.80f +
        features.upperHarmonicRatio * 0.90f +
        features.highAirRatio * 0.35f +
        features.sustainSmoothness * 0.25f
    if (synthScore >= 0.56f && (features.upperHarmonicRatio >= 0.16f || features.subBassRatio >= 0.28f)) {
      scores[InstrumentTag.SYNTHS] = synthScore
    }

    if (scores.isEmpty()) return emptySet()

    return scores.entries
      .sortedByDescending { it.value }
      .take(3)
      .mapTo(LinkedHashSet()) { it.key }
  }

  override fun assessClash(
    outroInstruments: Set<InstrumentTag>,
    introInstruments: Set<InstrumentTag>,
    keyScore: Int,
  ): InstrumentClashAssessment {
    if (outroInstruments.isEmpty() || introInstruments.isEmpty()) {
      return InstrumentClashAssessment(
        penaltyPoints = 0,
        severity = 0,
        clashingInstruments = emptyList(),
        recommendedMaxFadeMs = Long.MAX_VALUE,
        summary = "",
      )
    }

    val sharedMelodic =
      outroInstruments
        .intersect(introInstruments)
        .filter { it.isMelodicForeground }

    val crossMelodicConflict =
      (InstrumentTag.PIANO in outroInstruments && InstrumentTag.GUITAR in introInstruments ||
        InstrumentTag.GUITAR in outroInstruments && InstrumentTag.PIANO in introInstruments) &&
        keyScore < 72

    val sameKeyHarmonic = keyScore >= 85
    val moderateKey = keyScore >= 60

    var penalty = 0
    var severity = 0
    val clashing = sharedMelodic.toMutableList()

    if (InstrumentTag.VOCALS in sharedMelodic) {
      penalty += if (moderateKey) 8 else 12
      severity = 2
    }

    val nonVocalSame = sharedMelodic.filter { it != InstrumentTag.VOCALS }
    if (nonVocalSame.isNotEmpty()) {
      val base =
        when {
          sameKeyHarmonic -> 3 * nonVocalSame.size
          moderateKey -> 6 * nonVocalSame.size
          else -> 10 * nonVocalSame.size
        }
      penalty += base
      severity =
        max(
          severity,
          when {
            !moderateKey || nonVocalSame.size >= 2 -> 2
            else -> 1
          },
        )
    }

    if (crossMelodicConflict) {
      penalty += 5
      severity = max(severity, 1)
      if (InstrumentTag.PIANO !in clashing) clashing.add(InstrumentTag.PIANO)
      if (InstrumentTag.GUITAR !in clashing) clashing.add(InstrumentTag.GUITAR)
    }

    penalty = min(14, penalty)
    val maxFadeMs =
      when (severity) {
        2 -> 3_500L
        1 -> 6_000L
        else -> Long.MAX_VALUE
      }

    val summary =
      when (severity) {
        2 -> "Avoided heavy ${clashing.joinToString("/") { it.displayName }} overlap"
        1 -> "Trimmed mild ${clashing.joinToString("/") { it.displayName }} overlap"
        else -> ""
      }

    return InstrumentClashAssessment(
      penaltyPoints = penalty,
      severity = severity,
      clashingInstruments = clashing,
      recommendedMaxFadeMs = maxFadeMs,
      summary = summary,
    )
  }

  companion object {
    fun toCsv(tags: Set<InstrumentTag>): String = tags.joinToString(",") { it.name }

    fun fromCsv(csv: String): Set<InstrumentTag> {
      if (csv.isBlank()) return emptySet()
      return csv
        .split(',')
        .mapNotNull { token ->
          runCatching { InstrumentTag.valueOf(token.trim()) }.getOrNull()
        }
        .toCollection(LinkedHashSet())
    }

    fun formatReadable(tags: Set<InstrumentTag>): String =
      tags.joinToString(", ") { it.displayName }

    fun formatSummary(outroCsv: String, introCsv: String): String {
      val outSet = fromCsv(outroCsv)
      val inSet = fromCsv(introCsv)
      if (outSet.isEmpty() && inSet.isEmpty()) return ""
      val outText = if (outSet.isNotEmpty()) formatReadable(outSet) else "Sparse"
      val inText = if (inSet.isNotEmpty()) formatReadable(inSet) else "Sparse"
      return "Out: $outText  •  In: $inText"
    }
  }
}

/**
 * Zero-allocation scalar accumulator for mix-zone spectral signatures inside [DspSessionAccumulator].
 */
internal class InstrumentSegmentAccumulator {
  private var frames = 0
  private var sumSub = 0.0
  private var sumWarmLowMid = 0.0
  private var sumCoreMid = 0.0
  private var sumUpperHarm = 0.0
  private var sumHighAir = 0.0
  private var sumDrumFlux = 0.0
  private var sumVocal = 0.0
  private var sumAttack = 0.0
  private var sumPeakiness = 0.0
  private var sumSustain = 0.0

  fun addFrame(
    subEnergy: Float,
    warmLowMidEnergy: Float,
    coreMidEnergy: Float,
    upperHarmEnergy: Float,
    highAirEnergy: Float,
    totalSpec: Float,
    drumFlux: Float,
    vocalScore: Float,
    onsetFlux: Float,
    midPeakRatio: Float,
  ) {
    if (totalSpec <= 1e-6f) return
    frames++
    val invTotal = 1f / totalSpec
    sumSub += (subEnergy * invTotal).coerceIn(0f, 1f)
    sumWarmLowMid += (warmLowMidEnergy * invTotal).coerceIn(0f, 1f)
    sumCoreMid += (coreMidEnergy * invTotal).coerceIn(0f, 1f)
    sumUpperHarm += (upperHarmEnergy * invTotal).coerceIn(0f, 1f)
    sumHighAir += (highAirEnergy * invTotal).coerceIn(0f, 1f)

    // Normalized percussive / harmonic indicators
    val relDrum = (drumFlux / (totalSpec * 0.28f + 1e-4f)).coerceIn(0f, 1f)
    val relAttack = (onsetFlux / (totalSpec * 0.45f + 1e-4f)).coerceIn(0f, 1f)
    val relVocal = (vocalScore * 3.2f).coerceIn(0f, 1f)
    val relPeak = ((midPeakRatio - 1.5f) / 10f).coerceIn(0f, 1f)
    val relSustain = (1f - relAttack).coerceIn(0f, 1f)

    sumDrumFlux += relDrum
    sumVocal += relVocal
    sumAttack += relAttack
    sumPeakiness += relPeak
    sumSustain += relSustain
  }

  fun buildFeatures(): MixSegmentFeatures? {
    if (frames <= 0) return null
    val inv = 1.0 / frames.toDouble()
    return MixSegmentFeatures(
      frameCount = frames,
      subBassRatio = (sumSub * inv).toFloat(),
      warmLowMidRatio = (sumWarmLowMid * inv).toFloat(),
      coreMidRatio = (sumCoreMid * inv).toFloat(),
      upperHarmonicRatio = (sumUpperHarm * inv).toFloat(),
      highAirRatio = (sumHighAir * inv).toFloat(),
      meanDrumFlux = (sumDrumFlux * inv).toFloat(),
      meanVocalScore = (sumVocal * inv).toFloat(),
      attackSharpness = (sumAttack * inv).toFloat(),
      spectralPeakiness = (sumPeakiness * inv).toFloat(),
      sustainSmoothness = (sumSustain * inv).toFloat(),
    )
  }
}
