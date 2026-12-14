package com.example

import androidx.media3.common.Player
import com.example.player.CrossfadeMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class CrossfadeMathTest {

  @Test
  fun `equalPowerGains maintains constant power across entire curve`() {
    val samples = listOf(0f, 0.1f, 0.25f, 0.5f, 0.75f, 0.9f, 1f)
    for (p in samples) {
      val gains = CrossfadeMath.equalPowerGains(p)
      val power = gains.outgoingGain * gains.outgoingGain + gains.incomingGain * gains.incomingGain
      assertEquals(1.0f, power, 0.001f)
    }

    val start = CrossfadeMath.equalPowerGains(0f)
    assertEquals(1.0f, start.outgoingGain, 0.001f)
    assertEquals(0.0f, start.incomingGain, 0.001f)

    val mid = CrossfadeMath.equalPowerGains(0.5f)
    assertEquals(0.7071f, mid.outgoingGain, 0.002f)
    assertEquals(0.7071f, mid.incomingGain, 0.002f)

    val end = CrossfadeMath.equalPowerGains(1f)
    assertEquals(0.0f, end.outgoingGain, 0.001f)
    assertEquals(1.0f, end.incomingGain, 0.001f)
  }

  @Test
  fun `computeEffectiveFadeDurationMs caps short songs and disables tiny clips`() {
    // Normal 3-minute songs -> full 8s fade
    assertEquals(
      8_000L,
      CrossfadeMath.computeEffectiveFadeDurationMs(180_000L, 200_000L, 8_000L),
    )
    // Short 12s song -> capped to 35% = 4200ms
    assertEquals(
      4_200L,
      CrossfadeMath.computeEffectiveFadeDurationMs(12_000L, 180_000L, 8_000L),
    )
    // Incoming short 10s song -> capped to 35% = 3500ms
    assertEquals(
      3_500L,
      CrossfadeMath.computeEffectiveFadeDurationMs(180_000L, 10_000L, 8_000L),
    )
    // Ultra-short 2.5s clip -> fade disabled (0ms)
    assertEquals(
      0L,
      CrossfadeMath.computeEffectiveFadeDurationMs(2_500L, 180_000L, 8_000L),
    )
  }

  @Test
  fun `resolveNextIndex handles last song, repeat modes, and shuffle order`() {
    // Normal last song with REPEAT_MODE_OFF -> -1 (no next track)
    assertEquals(
      -1,
      CrossfadeMath.resolveNextIndex(
        currentIndex = 4,
        queueSize = 5,
        shuffleEnabled = false,
        shuffleOrder = emptyList(),
        repeatMode = Player.REPEAT_MODE_OFF,
      ),
    )

    // Normal last song with REPEAT_MODE_ALL -> wraps to 0
    assertEquals(
      0,
      CrossfadeMath.resolveNextIndex(
        currentIndex = 4,
        queueSize = 5,
        shuffleEnabled = false,
        shuffleOrder = emptyList(),
        repeatMode = Player.REPEAT_MODE_ALL,
      ),
    )

    // Shuffle order anchors current track at index 0 and predicts exact next track
    val order = CrossfadeMath.buildShuffleOrder(size = 5, anchorIndex = 2, random = Random(42))
    assertEquals(2, order[0])
    assertEquals(5, order.toSet().size)

    val nextAfterAnchor =
      CrossfadeMath.resolveNextIndex(
        currentIndex = 2,
        queueSize = 5,
        shuffleEnabled = true,
        shuffleOrder = order,
        repeatMode = Player.REPEAT_MODE_OFF,
      )
    assertEquals(order[1], nextAfterAnchor)

    // Last item in shuffle order with REPEAT_MODE_OFF -> -1
    val lastInShuffle =
      CrossfadeMath.resolveNextIndex(
        currentIndex = order.last(),
        queueSize = 5,
        shuffleEnabled = true,
        shuffleOrder = order,
        repeatMode = Player.REPEAT_MODE_OFF,
      )
    assertEquals(-1, lastInShuffle)

    // REPEAT_MODE_ONE always returns currentIndex
    assertEquals(
      3,
      CrossfadeMath.resolveNextIndex(
        currentIndex = 3,
        queueSize = 5,
        shuffleEnabled = true,
        shuffleOrder = order,
        repeatMode = Player.REPEAT_MODE_ONE,
      ),
    )
    assertTrue(order.size == 5)
  }
}
