package com.example.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

enum class DeckEffectMode {
  NONE,
  LOW_SHELF_CUT,
  HIGH_PASS_SWEEP,
  ECHO_OUT,
}

/**
 * Lightweight, zero-allocation-per-buffer PCM audio effect processor for ExoPlayer decks.
 * Supports real-time DJ Bass Swap (low-end cut), High-Pass Filter Sweep, and Echo-Out tail.
 */
@OptIn(UnstableApi::class)
class DeckDspAudioProcessor : BaseAudioProcessor() {

  @Volatile private var effectMode: DeckEffectMode = DeckEffectMode.NONE
  @Volatile private var effectIntensity: Float = 0f
  @Volatile private var echoDelayMs: Float = 360f

  private var sampleRate = 44100
  private var channels = 2

  // Filter state for up to 2 channels
  private val lpState = FloatArray(2)
  private val hpState = FloatArray(2)
  private val prevSample = FloatArray(2)

  // Compact ring buffer for Echo-Out (~0.5s max delay)
  private var delayRing = FloatArray(0)
  private var delayFramesCap = 0
  private var delayWriteFrame = 0
  private var echoWasActive = false

  fun setEffect(mode: DeckEffectMode, intensity: Float, echoDelayMs: Float = 360f) {
    this.effectMode = mode
    this.effectIntensity = intensity.coerceIn(0f, 1f)
    this.echoDelayMs = echoDelayMs.coerceIn(180f, 480f)
  }

  fun clearEffect() {
    this.effectMode = DeckEffectMode.NONE
    this.effectIntensity = 0f
  }

  override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
    if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
      throw UnhandledAudioFormatException(inputAudioFormat)
    }
    if (inputAudioFormat.channelCount !in 1..2) {
      throw UnhandledAudioFormatException(inputAudioFormat)
    }
    sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8000)
    channels = inputAudioFormat.channelCount
    val neededCap = (sampleRate / 2).coerceAtLeast(4000) // 500ms buffer
    if (delayFramesCap != neededCap || delayRing.size != neededCap * channels) {
      delayFramesCap = neededCap
      delayRing = FloatArray(neededCap * channels)
    } else {
      delayRing.fill(0f)
    }
    resetFilterState()
    return inputAudioFormat
  }

  override fun queueInput(inputBuffer: ByteBuffer) {
    val remaining = inputBuffer.remaining()
    if (remaining == 0) return

    val mode = effectMode
    val intensity = effectIntensity

    if (mode == DeckEffectMode.NONE && intensity <= 0.001f && !echoWasActive) {
      val out = replaceOutputBuffer(remaining)
      out.put(inputBuffer)
      out.flip()
      return
    }

    val bytesPerFrame = channels * 2
    val frameCount = remaining / bytesPerFrame
    if (frameCount == 0) return

    val out = replaceOutputBuffer(frameCount * bytesPerFrame)
    inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
    out.order(ByteOrder.LITTLE_ENDIAN)

    val dt = 1.0 / sampleRate.toDouble()
    val lpRc = 1.0 / (2.0 * PI * 185.0)
    val lpAlpha = (dt / (lpRc + dt)).toFloat()

    val hpCutoffHz = 60.0 * 44.0.pow(intensity.toDouble()) // 60 Hz -> ~2640 Hz
    val hpRc = 1.0 / (2.0 * PI * hpCutoffHz)
    val hpAlpha = (hpRc / (hpRc + dt)).toFloat()

    val delayFrames =
      if (delayFramesCap > 2) ((echoDelayMs / 1000f) * sampleRate).roundToInt().coerceIn(1, delayFramesCap - 1)
      else 1

    if (mode == DeckEffectMode.ECHO_OUT) {
      echoWasActive = true
    } else if (echoWasActive && mode == DeckEffectMode.NONE) {
      delayRing.fill(0f)
      echoWasActive = false
    }

    for (f in 0 until frameCount) {
      val readFrame =
        if (delayFramesCap > 0) {
          (delayWriteFrame - delayFrames + delayFramesCap) % delayFramesCap
        } else 0

      for (c in 0 until channels) {
        val raw = inputBuffer.short.toFloat() / 32768f

        val processed =
          when (mode) {
            DeckEffectMode.NONE -> raw

            DeckEffectMode.LOW_SHELF_CUT -> {
              lpState[c] += lpAlpha * (raw - lpState[c])
              val cut = intensity * 0.94f
              raw - cut * lpState[c]
            }

            DeckEffectMode.HIGH_PASS_SWEEP -> {
              val hp = hpAlpha * (hpState[c] + raw - prevSample[c])
              hpState[c] = hp
              prevSample[c] = raw
              val wetMix = (intensity * 4f).coerceIn(0f, 1f)
              raw * (1f - wetMix) + hp * wetMix
            }

            DeckEffectMode.ECHO_OUT -> {
              if (delayFramesCap > 0) {
                val rIdx = readFrame * channels + c
                val wIdx = delayWriteFrame * channels + c
                val delayed = delayRing[rIdx]
                val dryGain = (1f - intensity * 0.85f).coerceIn(0f, 1f)
                val wetSend = (0.70f * (1f - intensity * 0.55f)).coerceIn(0f, 0.75f)
                val feedback = 0.46f
                delayRing[wIdx] = (raw * wetSend + delayed * feedback).coerceIn(-1.5f, 1.5f)
                val wetMix = (0.18f + intensity * 0.62f).coerceIn(0f, 0.8f)
                raw * dryGain + delayed * wetMix
              } else {
                raw
              }
            }
          }

        val clamped = (processed * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
        out.putShort(clamped)
      }

      if (delayFramesCap > 0 && mode == DeckEffectMode.ECHO_OUT) {
        delayWriteFrame = (delayWriteFrame + 1) % delayFramesCap
      }
    }

    // Flush leftover bytes if any (should always be frame-aligned)
    while (inputBuffer.hasRemaining()) {
      out.put(inputBuffer.get())
    }
    out.flip()
  }

  override fun onFlush() {
    resetFilterState()
    if (delayRing.isNotEmpty()) {
      delayRing.fill(0f)
    }
    echoWasActive = false
  }

  override fun onReset() {
    resetFilterState()
    delayRing = FloatArray(0)
    delayFramesCap = 0
    echoWasActive = false
  }

  private fun resetFilterState() {
    lpState.fill(0f)
    hpState.fill(0f)
    prevSample.fill(0f)
    delayWriteFrame = 0
    if (abs(effectIntensity) < 0.001f) {
      echoWasActive = false
    }
  }
}
