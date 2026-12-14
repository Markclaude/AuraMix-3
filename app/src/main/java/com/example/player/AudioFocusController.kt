package com.example.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build

class AudioFocusController(
  context: Context,
  private val onFocusLostPermanent: () -> Unit,
  private val onFocusLostTransient: () -> Unit,
  private val onFocusGained: () -> Unit,
  private val onDuckChanged: (Float) -> Unit,
) {
  private val audioManager =
    context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

  private var hasFocus = false
  private var focusRequest: AudioFocusRequest? = null

  private val listener =
    AudioManager.OnAudioFocusChangeListener { focusChange ->
      when (focusChange) {
        AudioManager.AUDIOFOCUS_GAIN -> {
          hasFocus = true
          onDuckChanged(1.0f)
          onFocusGained()
        }
        AudioManager.AUDIOFOCUS_LOSS -> {
          hasFocus = false
          onDuckChanged(1.0f)
          onFocusLostPermanent()
        }
        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
          hasFocus = false
          onFocusLostTransient()
        }
        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
          onDuckChanged(0.25f)
        }
      }
    }

  fun requestFocus(): Boolean {
    if (hasFocus) return true
    val result =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val attrs =
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val req =
          AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs)
            .setAcceptsDelayedFocusGain(false)
            .setOnAudioFocusChangeListener(listener)
            .build()
        focusRequest = req
        audioManager.requestAudioFocus(req)
      } else {
        @Suppress("DEPRECATION")
        audioManager.requestAudioFocus(
          listener,
          AudioManager.STREAM_MUSIC,
          AudioManager.AUDIOFOCUS_GAIN,
        )
      }
    hasFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    return hasFocus
  }

  fun abandonFocus() {
    if (!hasFocus && focusRequest == null) return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
    } else {
      @Suppress("DEPRECATION")
      audioManager.abandonAudioFocus(listener)
    }
    hasFocus = false
  }
}
