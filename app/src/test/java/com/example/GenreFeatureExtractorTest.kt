package com.example

import com.example.data.analysis.GenreFeatureExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class GenreFeatureExtractorTest {
  @Test
  fun `extracts finite 45-value vector from mono audio`() {
    val sampleRate = 22_050
    val audio = FloatArray(sampleRate * 8) { index ->
      val time = index.toDouble() / sampleRate
      (0.35 * sin(2.0 * PI * 220.0 * time) +
        0.18 * sin(2.0 * PI * 440.0 * time)).toFloat()
    }

    val features = GenreFeatureExtractor.extract(audio)

    assertTrue(features != null)
    assertEquals(45, features!!.size)
    assertTrue(features.all { it.isFinite() })
    assertTrue(features[40] > 0f) // RMS
    assertTrue(features[41] > 0f) // Spectral centroid
  }

  @Test
  fun `rejects audio shorter than three seconds`() {
    assertTrue(GenreFeatureExtractor.extract(FloatArray(22_050 * 2)) == null)
  }
}
