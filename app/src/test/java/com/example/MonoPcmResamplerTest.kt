package com.example

import android.media.AudioFormat
import com.example.data.analysis.MonoPcmDecoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Test

class MonoPcmResamplerTest {
  @Test
  fun `44100 Hz input selects every second source sample at 22050 Hz`() {
    val output = ArrayList<Float>()
    val resampler =
      MonoPcmDecoder.StreamingMonoResampler(
        onFrame = {},
        onTargetSamples = { output.addAll(it.toList()) },
      )
    val source = shortArrayOf(0, 1000, 2000, 3000, 4000, 5000)
    val buffer =
      ByteBuffer.allocate(source.size * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
        asShortBuffer().put(source)
      }

    resampler.pushPcmBuffer(
      buffer = buffer,
      srcSampleRate = 44_100,
      channels = 1,
      pcmEncoding = AudioFormat.ENCODING_PCM_16BIT,
    )
    resampler.flushSamples()

    assertEquals(3, output.size)
    assertEquals(0f, output[0], 0.00001f)
    assertEquals(2000f / 32768f, output[1], 0.00001f)
    assertEquals(4000f / 32768f, output[2], 0.00001f)
  }
}
