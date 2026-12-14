package com.example.player

import androidx.media3.common.Player
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

data class EqualPowerGains(
  val outgoingGain: Float,
  val incomingGain: Float,
)

object CrossfadeMath {
  private const val MIN_SONG_DURATION_FOR_FADE_MS = 3_500L
  private const val MIN_EFFECTIVE_FADE_MS = 1_000L
  private const val MAX_SONG_FRACTION_FOR_FADE = 0.35

  /**
   * Computes equal-power (constant-power) gain values for outgoing and incoming decks.
   * At every point t in [0, 1], outgoingGain^2 + incomingGain^2 == 1.0.
   */
  fun equalPowerGains(progress: Float): EqualPowerGains {
    val t = progress.coerceIn(0f, 1f).toDouble()
    val angle = t * (PI / 2.0)
    return EqualPowerGains(
      outgoingGain = cos(angle).toFloat().coerceIn(0f, 1f),
      incomingGain = sin(angle).toFloat().coerceIn(0f, 1f),
    )
  }

  /**
   * Determines safe crossfade length in milliseconds, capping so very short tracks are never
   * swallowed by an oversized transition. Returns 0L if either track is too short or unknown.
   */
  fun computeEffectiveFadeDurationMs(
    outgoingDurationMs: Long,
    incomingDurationMs: Long,
    configuredMaxFadeMs: Long,
  ): Long {
    if (configuredMaxFadeMs <= 0L) return 0L
    if (outgoingDurationMs < MIN_SONG_DURATION_FOR_FADE_MS) return 0L

    val maxByOutgoing = (outgoingDurationMs * MAX_SONG_FRACTION_FOR_FADE).toLong()
    val maxByIncoming =
      if (incomingDurationMs > 0L) {
        if (incomingDurationMs < MIN_SONG_DURATION_FOR_FADE_MS) return 0L
        (incomingDurationMs * MAX_SONG_FRACTION_FOR_FADE).toLong()
      } else {
        configuredMaxFadeMs
      }

    val capped = min(configuredMaxFadeMs, min(maxByOutgoing, maxByIncoming))
    return if (capped < MIN_EFFECTIVE_FADE_MS) 0L else capped
  }

  /**
   * Builds a deterministic shuffle order of [0 until size] where [anchorIndex] sits at slot 0.
   */
  fun buildShuffleOrder(size: Int, anchorIndex: Int, random: Random = Random.Default): List<Int> {
    if (size <= 0) return emptyList()
    val safeAnchor = anchorIndex.coerceIn(0, size - 1)
    val others = ArrayList<Int>(size - 1)
    for (i in 0 until size) {
      if (i != safeAnchor) others.add(i)
    }
    others.shuffle(random)
    return buildList(size) {
      add(safeAnchor)
      addAll(others)
    }
  }

  /**
   * Resolves the next queue index respecting shuffle order and repeat mode, or -1 if at the end.
   */
  fun resolveNextIndex(
    currentIndex: Int,
    queueSize: Int,
    shuffleEnabled: Boolean,
    shuffleOrder: List<Int>,
    repeatMode: Int,
  ): Int {
    if (queueSize <= 0 || currentIndex !in 0 until queueSize) return -1
    if (repeatMode == Player.REPEAT_MODE_ONE) return currentIndex

    if (shuffleEnabled && shuffleOrder.size == queueSize) {
      val pos = shuffleOrder.indexOf(currentIndex)
      if (pos == -1) return if (queueSize > 1) shuffleOrder.firstOrNull() ?: -1 else -1
      return if (pos + 1 < shuffleOrder.size) {
        shuffleOrder[pos + 1]
      } else if (repeatMode == Player.REPEAT_MODE_ALL) {
        shuffleOrder[0]
      } else {
        -1
      }
    }

    return if (currentIndex + 1 < queueSize) {
      currentIndex + 1
    } else if (repeatMode == Player.REPEAT_MODE_ALL) {
      0
    } else {
      -1
    }
  }

  /**
   * Resolves the previous queue index respecting shuffle order and repeat mode, or -1 if at start.
   */
  fun resolvePreviousIndex(
    currentIndex: Int,
    queueSize: Int,
    shuffleEnabled: Boolean,
    shuffleOrder: List<Int>,
    repeatMode: Int,
  ): Int {
    if (queueSize <= 0 || currentIndex !in 0 until queueSize) return -1
    if (repeatMode == Player.REPEAT_MODE_ONE) return currentIndex

    if (shuffleEnabled && shuffleOrder.size == queueSize) {
      val pos = shuffleOrder.indexOf(currentIndex)
      if (pos == -1) return -1
      return if (pos - 1 >= 0) {
        shuffleOrder[pos - 1]
      } else if (repeatMode == Player.REPEAT_MODE_ALL) {
        shuffleOrder.last()
      } else {
        -1
      }
    }

    return if (currentIndex - 1 >= 0) {
      currentIndex - 1
    } else if (repeatMode == Player.REPEAT_MODE_ALL) {
      queueSize - 1
    } else {
      -1
    }
  }
}
