package com.example.data.analysis

import com.example.data.db.SongAnalysisEntity
import com.example.player.CrossfadeMath
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class PhraseOutPoint(
  val outPointMs: Long,
  val isSixteenBarBoundary: Boolean,
  val energyDropMs: Long,
)

data class TransitionPlan(
  val isPhraseAligned: Boolean,
  val outPointMs: Long,
  val inPointMs: Long,
  val fadeDurationMs: Long,
  val vocalOverlapAvoided: Boolean,
  val reason: String,
)

object MixPointPlanner {
  private const val MIN_USABLE_FADE_MS = 2_000L
  private const val MIN_VOCAL_SAFE_FADE_MS = 2_500L
  private const val DEFAULT_TAIL_RESERVE_MS = 8_000L

  fun hasUsableAnalysis(analysis: SongAnalysisEntity?): Boolean {
    if (analysis == null) return false
    return analysis.bpm > 0f &&
      analysis.durationMs > 3_500L &&
      analysis.energyCurveCsv.isNotBlank()
  }

  /**
   * Computes the best mix-out point for a song: the last 8-bar or 16-bar phrase boundary
   * occurring before the outro starts or the song's tail energy noticeably drops, while
   * keeping enough remaining audio to execute a smooth transition.
   */
  fun computeBestOutPoint(
    durationMs: Long,
    bpm: Float,
    firstBeatMs: Long,
    downbeatPhase: Int,
    introEndMs: Long,
    outroStartMs: Long,
    energyCurve: List<Float>,
    avgEnergy: Float,
    minReserveTailMs: Long = DEFAULT_TAIL_RESERVE_MS,
  ): PhraseOutPoint {
    if (durationMs <= 8_000L || bpm <= 0f) {
      val fallbackOut = (durationMs - min(minReserveTailMs, durationMs / 3L)).coerceAtLeast(0L)
      return PhraseOutPoint(fallbackOut, isSixteenBarBoundary = false, energyDropMs = outroStartMs)
    }

    val beatPeriodMs = 60_000.0 / bpm.toDouble()
    val barMs = 4.0 * beatPeriodMs
    val phrase8Ms = 8.0 * barMs
    val firstDownbeatMs = firstBeatMs.toDouble() + (downbeatPhase.coerceIn(0, 3) * beatPeriodMs)

    val energyDropMs =
      detectTailEnergyDropMs(
        durationMs = durationMs,
        introEndMs = introEndMs,
        energyCurve = energyCurve,
        avgEnergy = avgEnergy,
      )
    val safeOutroStart = if (outroStartMs in 1L..durationMs) outroStartMs else durationMs
    val dropLimitMs = min(safeOutroStart, energyDropMs)

    val requiredTailMs = min(max(minReserveTailMs, MIN_USABLE_FADE_MS), (durationMs * 0.45).toLong())
    val maxOutByDuration = (durationMs - requiredTailMs).coerceAtLeast(0L)
    val minOutMs = max(introEndMs, (durationMs * 0.35).toLong()).coerceAtMost(maxOutByDuration)

    // Allow a small tolerance (3/4 beat) in case the energy drop lands right at/before a phrase downbeat
    val dropToleranceMs = (beatPeriodMs * 0.75).toLong()
    val upperLimitMs = min(maxOutByDuration, dropLimitMs + dropToleranceMs)

    val boundaries = buildPhraseBoundaries(firstDownbeatMs, phrase8Ms, maxOutByDuration)
    val candidatesBeforeDrop =
      boundaries.filter { it.timeMs in minOutMs..upperLimitMs }

    if (candidatesBeforeDrop.isNotEmpty()) {
      val best = candidatesBeforeDrop.last()
      return PhraseOutPoint(
        outPointMs = best.timeMs,
        isSixteenBarBoundary = best.isSixteenBar,
        energyDropMs = dropLimitMs,
      )
    }

    // Fallback for shorter tracks where an 8-bar stride doesn't fit in [minOutMs..upperLimitMs]:
    // try 4-bar phrase boundaries before the drop.
    val phrase4Boundaries = buildPhraseBoundaries(firstDownbeatMs, 4.0 * barMs, maxOutByDuration)
    val candidates4 = phrase4Boundaries.filter { it.timeMs in minOutMs..upperLimitMs }
    if (candidates4.isNotEmpty()) {
      val best = candidates4.last()
      return PhraseOutPoint(
        outPointMs = best.timeMs,
        isSixteenBarBoundary = false,
        energyDropMs = dropLimitMs,
      )
    }

    // Final bar-aligned fallback before drop/EOF
    val clampedTarget = min(dropLimitMs, maxOutByDuration).coerceAtLeast(minOutMs)
    val barSnapped = snapToNearestBar(clampedTarget, firstDownbeatMs, barMs, 0L, maxOutByDuration)
    return PhraseOutPoint(
      outPointMs = barSnapped,
      isSixteenBarBoundary = false,
      energyDropMs = dropLimitMs,
    )
  }

  /**
   * Computes the best mix-in point for a song: positioned in the intro section on a bar/phrase
   * boundary after any leading silence and before main energy or vocals arrive.
   */
  fun computeBestInPoint(
    durationMs: Long,
    bpm: Float,
    firstBeatMs: Long,
    downbeatPhase: Int,
    introEndMs: Long,
    vocalStartMs: Long,
    energyCurve: List<Float>,
    preferredLeadInMs: Long = 8_000L,
  ): Long {
    if (durationMs <= 8_000L || bpm <= 0f) return 0L

    val beatPeriodMs = 60_000.0 / bpm.toDouble()
    val barMs = 4.0 * beatPeriodMs
    val phrase8Ms = 8.0 * barMs
    val firstDownbeatMs = firstBeatMs.toDouble() + (downbeatPhase.coerceIn(0, 3) * beatPeriodMs)

    // Skip leading pure digital silence (e.g. >1s of near-zero RMS)
    var leadingSilenceSec = 0
    val maxSilenceScan = min(energyCurve.size, 20)
    while (leadingSilenceSec < maxSilenceScan && energyCurve[leadingSilenceSec] < 0.025f) {
      leadingSilenceSec++
    }
    val afterSilenceMs = leadingSilenceSec * 1000L

    val arrivalCandidates = buildList {
      if (introEndMs > 0L) add(introEndMs)
      if (vocalStartMs >= 0L) add(vocalStartMs)
    }
    val mainArrivalMs = arrivalCandidates.minOrNull() ?: 0L

    // Cold-open song (main energy or vocals start right away): start cleanly at first downbeat (or 0 if >1.2s in)
    if (mainArrivalMs <= 2_500L) {
      return if (afterSilenceMs > 0L) {
        snapToNearestBar(afterSilenceMs, firstDownbeatMs, barMs, 0L, min(durationMs / 4L, afterSilenceMs + barMs.toLong()))
      } else if (firstDownbeatMs <= 1_200.0) {
        firstDownbeatMs.toLong().coerceAtLeast(0L)
      } else {
        0L
      }
    }

    // Standard intro: start at first non-silent downbeat inside the intro
    val introStartAnchor =
      if (afterSilenceMs == 0L && firstDownbeatMs <= 1_500.0) {
        firstDownbeatMs.toLong().coerceAtLeast(0L)
      } else {
        snapToNearestBar(
          targetMs = afterSilenceMs,
          firstDownbeatMs = firstDownbeatMs,
          barMs = barMs,
          minMs = afterSilenceMs,
          maxMs = max(afterSilenceMs, mainArrivalMs - 2_000L),
        )
      }

    // Very long atmospheric intro: advance by 8-bar phrases so we enter within [preferredLeadInMs..16s]
    // of main energy/vocals arriving, while still comfortably before them.
    val desiredHeadroomMs = max(preferredLeadInMs, 8_000L)
    if (mainArrivalMs - introStartAnchor > desiredHeadroomMs + phrase8Ms.toLong()) {
      val latestSafeStart = (mainArrivalMs - desiredHeadroomMs).coerceAtLeast(introStartAnchor)
      val phraseBoundaries = buildPhraseBoundaries(firstDownbeatMs, phrase8Ms, latestSafeStart)
      val lateIntroPhrase = phraseBoundaries.lastOrNull { it.timeMs >= introStartAnchor && it.timeMs <= latestSafeStart }
      if (lateIntroPhrase != null) {
        return lateIntroPhrase.timeMs
      }
    }

    return introStartAnchor.coerceIn(0L, max(0L, mainArrivalMs - 1_500L))
  }

  /**
   * Plans the automatic transition from [analysisA] into [analysisB].
   * Falls back to Step 2's plain equal-power crossfade whenever either song lacks usable analysis.
   */
  fun planTransition(
    analysisA: SongAnalysisEntity?,
    durationAMs: Long,
    analysisB: SongAnalysisEntity?,
    durationBMs: Long,
    configuredMaxFadeMs: Long,
  ): TransitionPlan {
    val safeDurationA = max(durationAMs, analysisA?.durationMs ?: 0L)
    val safeDurationB = max(durationBMs, analysisB?.durationMs ?: 0L)
    val plainFade =
      CrossfadeMath.computeEffectiveFadeDurationMs(
        outgoingDurationMs = safeDurationA,
        incomingDurationMs = safeDurationB,
        configuredMaxFadeMs = configuredMaxFadeMs,
      )

    if (configuredMaxFadeMs <= 0L || plainFade <= 0L) {
      return TransitionPlan(
        isPhraseAligned = false,
        outPointMs = safeDurationA,
        inPointMs = 0L,
        fadeDurationMs = 0L,
        vocalOverlapAvoided = false,
        reason = "Crossfade disabled",
      )
    }

    if (!hasUsableAnalysis(analysisA) || !hasUsableAnalysis(analysisB)) {
      return TransitionPlan(
        isPhraseAligned = false,
        outPointMs = (safeDurationA - plainFade).coerceAtLeast(0L),
        inPointMs = 0L,
        fadeDurationMs = plainFade,
        vocalOverlapAvoided = false,
        reason = "Plain crossfade fallback",
      )
    }

    val a = analysisA!!
    val b = analysisB!!

    val energyCurveA = parseFloatCsv(a.energyCurveCsv)
    val energyCurveB = parseFloatCsv(b.energyCurveCsv)

    val outPointInfo =
      computeBestOutPoint(
        durationMs = safeDurationA,
        bpm = a.bpm,
        firstBeatMs = a.firstBeatMs,
        downbeatPhase = a.downbeatPhase,
        introEndMs = a.introEndMs,
        outroStartMs = a.outroStartMs,
        energyCurve = energyCurveA,
        avgEnergy = a.avgEnergy,
        minReserveTailMs = min(configuredMaxFadeMs, max(DEFAULT_TAIL_RESERVE_MS, plainFade)),
      )

    var outPointMs = outPointInfo.outPointMs
    var isSixteenBar = outPointInfo.isSixteenBarBoundary

    var inPointMs =
      computeBestInPoint(
        durationMs = safeDurationB,
        bpm = b.bpm,
        firstBeatMs = b.firstBeatMs,
        downbeatPhase = b.downbeatPhase,
        introEndMs = b.introEndMs,
        vocalStartMs = b.vocalStartMs,
        energyCurve = energyCurveB,
        preferredLeadInMs = plainFade,
      )

    // Choose bar-aligned fade length within [MIN_USABLE_FADE_MS .. min(configuredMaxFadeMs, remainingA)]
    val remainingA = (safeDurationA - outPointMs).coerceAtLeast(0L)
    val remainingB = (safeDurationB - inPointMs).coerceAtLeast(0L)
    val maxPossibleFade = min(plainFade, min(remainingA - 120L, remainingB - 120L)).coerceAtLeast(0L)
    if (maxPossibleFade < 1_000L) {
      return TransitionPlan(
        isPhraseAligned = false,
        outPointMs = (safeDurationA - plainFade).coerceAtLeast(0L),
        inPointMs = 0L,
        fadeDurationMs = plainFade,
        vocalOverlapAvoided = false,
        reason = "Plain crossfade fallback",
      )
    }

    var fadeDurationMs = chooseBarAlignedFadeMs(a.bpm, maxPossibleFade)
    var vocalOverlapAvoided = false

    // Vocal overlap avoidance
    val aHasVocalsAtOut = a.vocalEndMs >= 0L && a.vocalEndMs > outPointMs
    val bVocalsInWindow = b.vocalStartMs >= 0L && b.vocalStartMs < inPointMs + fadeDurationMs

    if (aHasVocalsAtOut && bVocalsInWindow) {
      // 1. Check if incoming song has an earlier point in its intro that buys vocal-free headroom
      val bEarlyIn =
        computeBestInPoint(
          durationMs = safeDurationB,
          bpm = b.bpm,
          firstBeatMs = b.firstBeatMs,
          downbeatPhase = b.downbeatPhase,
          introEndMs = b.introEndMs,
          vocalStartMs = b.vocalStartMs,
          energyCurve = energyCurveB,
          preferredLeadInMs = max(plainFade, fadeDurationMs + 4_000L),
        )
      if (bEarlyIn < inPointMs && b.vocalStartMs >= bEarlyIn + MIN_VOCAL_SAFE_FADE_MS) {
        inPointMs = bEarlyIn
        vocalOverlapAvoided = true
      }

      // 2. Check if outgoing song has an instrumental post-vocal phrase boundary with enough active audio
      val lastActiveAudioMs = findLastActiveTailMs(safeDurationA, energyCurveA)
      if (a.vocalEndMs + MIN_USABLE_FADE_MS <= lastActiveAudioMs) {
        val barMs = (240_000.0 / a.bpm)
        val phrase8Ms = 8.0 * barMs
        val firstDownbeatMs = a.firstBeatMs.toDouble() + (a.downbeatPhase.coerceIn(0, 3) * (60_000.0 / a.bpm))
        val postVocalPhrases =
          buildPhraseBoundaries(firstDownbeatMs, phrase8Ms, lastActiveAudioMs - MIN_VOCAL_SAFE_FADE_MS)
            .filter { it.timeMs >= a.vocalEndMs }
        val postVocalBar =
          postVocalPhrases.firstOrNull()
            ?: buildPhraseBoundaries(firstDownbeatMs, 4.0 * barMs, lastActiveAudioMs - MIN_VOCAL_SAFE_FADE_MS)
              .firstOrNull { it.timeMs >= a.vocalEndMs }

        if (postVocalBar != null) {
          outPointMs = postVocalBar.timeMs
          isSixteenBar = postVocalBar.isSixteenBar
          val postVocalAvail = min(plainFade, (safeDurationA - outPointMs - 120L).coerceAtLeast(0L))
          fadeDurationMs = chooseBarAlignedFadeMs(a.bpm, min(postVocalAvail, remainingB - 120L))
          vocalOverlapAvoided = true
        }
      }

      // 3. If Song A still has vocals at outPointMs, trim fade length so Song A clears before Song B's vocals start
      val stillOverlap = (a.vocalEndMs > outPointMs) && (b.vocalStartMs < inPointMs + fadeDurationMs)
      if (stillOverlap) {
        val vocalFreeHeadroomB = b.vocalStartMs - inPointMs
        if (vocalFreeHeadroomB >= MIN_VOCAL_SAFE_FADE_MS) {
          fadeDurationMs = min(fadeDurationMs, vocalFreeHeadroomB)
          vocalOverlapAvoided = true
        } else {
          // Incoming track starts vocals right away; keep fade brief (3s max) to minimize clash
          fadeDurationMs = min(fadeDurationMs, 3_000L).coerceAtLeast(min(MIN_VOCAL_SAFE_FADE_MS, maxPossibleFade))
          vocalOverlapAvoided = true
        }
      }
    }

    val outroInstruments = SpectralInstrumentTagger.fromCsv(a.outroInstrumentsCsv)
    val introInstruments = SpectralInstrumentTagger.fromCsv(b.introInstrumentsCsv)
    val melodicOverlap =
      outroInstruments.intersect(introInstruments).filter { it.isMelodicForeground }
    var instrumentSafe = false
    if (melodicOverlap.isNotEmpty() && fadeDurationMs > 3_500L) {
      val trimmed = min(fadeDurationMs, 4_000L).coerceAtLeast(min(MIN_VOCAL_SAFE_FADE_MS, maxPossibleFade))
      if (trimmed < fadeDurationMs) {
        fadeDurationMs = trimmed
        instrumentSafe = true
      }
    }

    val barTag = if (isSixteenBar) "16-bar" else "8-bar"
    val vocalNote = if (vocalOverlapAvoided) " • vocal-safe" else ""
    val instNote = if (instrumentSafe) " • inst-safe" else ""
    return TransitionPlan(
      isPhraseAligned = true,
      outPointMs = outPointMs,
      inPointMs = inPointMs,
      fadeDurationMs = fadeDurationMs.coerceIn(1_000L, configuredMaxFadeMs),
      vocalOverlapAvoided = vocalOverlapAvoided || instrumentSafe,
      reason = "$barTag phrase mix$vocalNote$instNote",
    )
  }

  private fun chooseBarAlignedFadeMs(bpm: Float, maxFadeMs: Long): Long {
    if (bpm <= 0f || maxFadeMs <= MIN_USABLE_FADE_MS) return maxFadeMs
    val barMs = 240_000.0 / bpm.toDouble()
    for (bars in intArrayOf(8, 4, 2, 1)) {
      val candidate = (bars * barMs).toLong()
      if (candidate in MIN_USABLE_FADE_MS..maxFadeMs) {
        return candidate
      }
    }
    return maxFadeMs
  }

  private fun detectTailEnergyDropMs(
    durationMs: Long,
    introEndMs: Long,
    energyCurve: List<Float>,
    avgEnergy: Float,
  ): Long {
    if (energyCurve.size < 8) return durationMs
    val tailWindowCount = min(energyCurve.size, 60)
    val tailStartIdx = energyCurve.size - tailWindowCount
    val endWindowStartMs =
      if (durationMs <= 65_000L) 0L
      else max(60_000L, durationMs - tailWindowCount * 1000L)

    val refEnergy = max(0.35f, avgEnergy)
    val lowThreshold = refEnergy * 0.58f
    val scanMinMs = max(introEndMs + 6_000L, durationMs - 52_000L).coerceAtMost(durationMs)

    var consecutiveLow = 0
    for (idx in tailStartIdx until energyCurve.size) {
      val localSec = idx - tailStartIdx
      val tsMs = endWindowStartMs + localSec * 1000L
      if (tsMs < scanMinMs) continue

      if (energyCurve[idx] < lowThreshold) {
        consecutiveLow++
        if (consecutiveLow >= 3) {
          val dropStartTs = (tsMs - 2_000L).coerceIn(scanMinMs, durationMs)
          return dropStartTs
        }
      } else {
        consecutiveLow = 0
      }
    }
    return durationMs
  }

  private fun findLastActiveTailMs(durationMs: Long, energyCurve: List<Float>): Long {
    if (energyCurve.isEmpty()) return durationMs
    val tailWindowCount = min(energyCurve.size, 60)
    val tailStartIdx = energyCurve.size - tailWindowCount
    val endWindowStartMs =
      if (durationMs <= 65_000L) 0L
      else max(60_000L, durationMs - tailWindowCount * 1000L)

    for (idx in energyCurve.indices.reversed()) {
      if (idx < tailStartIdx) break
      if (energyCurve[idx] >= 0.08f) {
        val localSec = idx - tailStartIdx
        return min(durationMs, endWindowStartMs + (localSec + 1) * 1000L)
      }
    }
    return durationMs
  }

  private data class PhraseBoundary(val timeMs: Long, val isSixteenBar: Boolean)

  private fun buildPhraseBoundaries(
    firstDownbeatMs: Double,
    strideMs: Double,
    maxTimeMs: Long,
  ): List<PhraseBoundary> {
    if (strideMs <= 500.0 || maxTimeMs <= 0L) return emptyList()
    val result = ArrayList<PhraseBoundary>()
    var n = 0
    while (true) {
      val t = (firstDownbeatMs + n * strideMs).toLong()
      if (t > maxTimeMs) break
      if (t >= 0L) {
        result.add(PhraseBoundary(timeMs = t, isSixteenBar = (n % 2 == 0)))
      }
      n++
    }
    return result
  }

  private fun snapToNearestBar(
    targetMs: Long,
    firstDownbeatMs: Double,
    barMs: Double,
    minMs: Long,
    maxMs: Long,
  ): Long {
    if (barMs <= 100.0 || maxMs <= minMs) return targetMs.coerceIn(minMs, maxMs)
    val n = ((targetMs - firstDownbeatMs) / barMs).roundToInt().coerceAtLeast(0)
    val candidates =
      listOf(
        (firstDownbeatMs + max(0, n - 1) * barMs).toLong(),
        (firstDownbeatMs + n * barMs).toLong(),
        (firstDownbeatMs + (n + 1) * barMs).toLong(),
      ).filter { it in minMs..maxMs }

    return candidates.minByOrNull { abs(it - targetMs) } ?: targetMs.coerceIn(minMs, maxMs)
  }

  fun parseFloatCsv(csv: String): List<Float> {
    if (csv.isBlank()) return emptyList()
    return csv.split(',').mapNotNull { it.toFloatOrNull() }
  }
}
