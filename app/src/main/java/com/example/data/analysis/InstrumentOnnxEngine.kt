package com.example.data.analysis

import android.content.Context
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.Closeable
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * On-device inference for AuraMix's OpenMIC multi-label instrument model.
 *
 * Input is mono float PCM at 22,050 Hz. Each inference uses one 10-second clip.
 * The frontend mirrors ml/instrument/train_openmic.py:
 * librosa 96-band Slaney mel power spectrogram, n_fft=2048, hop=512,
 * centered zero padding, power_to_db(ref=max, top_db=80), then [0,1] scaling.
 *
 * Scores are sigmoid outputs, not calibrated probabilities.
 */
internal class InstrumentOnnxEngine(
  context: Context,
  private val threads: Int = 1,
) : Closeable {
  data class Prediction(val label: String, val score: Float)

  private val environment = OrtEnvironment.getEnvironment()
  private val options = OrtSession.SessionOptions().apply {
    setIntraOpNumThreads(threads.coerceIn(1, 2))
    setInterOpNumThreads(1)
    setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL)
  }
  private val modelFile: File
  private val session: OrtSession

  init {
    val appContext = context.applicationContext
    modelFile = File(appContext.filesDir, MODEL_FILE)
    if (!modelFile.exists() || modelFile.length() != EXPECTED_MODEL_BYTES) {
      appContext.assets.open(ASSET_NAME).use { input ->
        modelFile.outputStream().use { output -> input.copyTo(output) }
      }
    }
    require(modelFile.length() == EXPECTED_MODEL_BYTES) {
      "Instrument ONNX asset has an unexpected size."
    }
    session = environment.createSession(modelFile.absolutePath, options)
  }

  fun predict(monoPcm22050: FloatArray, threshold: Float = DEFAULT_THRESHOLD): List<Prediction> {
    require(monoPcm22050.isNotEmpty()) { "Audio is empty." }
    val inputFeatures = LogMelFrontend.extract(monoPcm22050)
    OnnxTensor.createTensor(
      environment,
      FloatBuffer.wrap(inputFeatures),
      longArrayOf(1L, 1L, MEL_BANDS.toLong(), FRAME_COUNT.toLong()),
    ).use { tensor ->
      session.run(mapOf(INPUT_NAME to tensor)).use { outputs ->
        val output = outputs.get(OUTPUT_NAME).orElseThrow {
          IllegalStateException("Missing ONNX output '$OUTPUT_NAME'.")
        } as OnnxTensor
        val buffer = output.floatBuffer
        buffer.rewind()
        return CLASSES.mapIndexed { index, label ->
          val logit = buffer.get(index)
          val score = (1.0 / (1.0 + kotlin.math.exp(-logit.toDouble()))).toFloat()
          Prediction(label, score)
        }.filter { it.score >= threshold }.sortedByDescending { it.score }
      }
    }
  }

  override fun close() {
    runCatching { session.close() }
    runCatching { options.close() }
  }

  private object LogMelFrontend {
    private val melFilters: Array<FloatArray> = buildMelFilters()

    fun extract(audio: FloatArray): FloatArray {
      val wanted = SAMPLE_RATE * CLIP_SECONDS
      val padded = FloatArray(wanted)
      val copyCount = min(audio.size, wanted)
      for (i in 0 until copyCount) {
        val value = audio[i]
        padded[i] = if (value.isFinite()) value.coerceIn(-1f, 1f) else 0f
      }

      val output = FloatArray(MEL_BANDS * FRAME_COUNT)
      val real = FloatArray(N_FFT)
      val imag = FloatArray(N_FFT)
      val power = FloatArray(N_FFT / 2 + 1)
      val window = FloatArray(N_FFT) { i ->
        (0.5 - 0.5 * cos(2.0 * PI * i / N_FFT)).toFloat()
      }
      var maxPower = 1e-10f

      for (frame in 0 until FRAME_COUNT) {
        val frameStart = frame * HOP_LENGTH - N_FFT / 2
        for (i in 0 until N_FFT) {
          val sampleIndex = frameStart + i
          val sample = if (sampleIndex in padded.indices) padded[sampleIndex] else 0f
          real[i] = sample * window[i]
          imag[i] = 0f
        }
        fft(real, imag)
        for (bin in power.indices) {
          val re = real[bin]
          val im = imag[bin]
          power[bin] = re * re + im * im
        }
        for (band in 0 until MEL_BANDS) {
          var energy = 0f
          val filter = melFilters[band]
          for (bin in power.indices) energy += power[bin] * filter[bin]
          output[band * FRAME_COUNT + frame] = max(energy, 1e-10f)
          if (energy > maxPower) maxPower = energy
        }
      }

      val referenceDb = 10.0 * log10(maxPower.toDouble())
      for (i in output.indices) {
        val db = 10.0 * log10(output[i].toDouble()) - referenceDb
        output[i] = (((db.coerceAtLeast(-80.0) + 80.0) / 80.0).toFloat()).coerceIn(0f, 1f)
      }
      return output
    }

    private fun buildMelFilters(): Array<FloatArray> {
      val minMel = hzToSlaneyMel(MIN_FREQUENCY)
      val maxMel = hzToSlaneyMel(MAX_FREQUENCY)
      val points = DoubleArray(MEL_BANDS + 2) { i ->
        slaneyMelToHz(minMel + (maxMel - minMel) * i / (MEL_BANDS + 1))
      }
      return Array(MEL_BANDS) { band ->
        val left = points[band]
        val center = points[band + 1]
        val right = points[band + 2]
        val norm = 2.0 / (right - left)
        FloatArray(N_FFT / 2 + 1) { bin ->
          val frequency = bin.toDouble() * SAMPLE_RATE / N_FFT
          val lower = (frequency - left) / (center - left)
          val upper = (right - frequency) / (right - center)
          (max(0.0, min(lower, upper)) * norm).toFloat()
        }
      }
    }

    private fun hzToSlaneyMel(hz: Double): Double {
      val fSp = 200.0 / 3.0
      return if (hz < 1000.0) hz / fSp
      else 15.0 + ln(hz / 1000.0) / (ln(6.4) / 27.0)
    }

    private fun slaneyMelToHz(mel: Double): Double {
      val fSp = 200.0 / 3.0
      return if (mel < 15.0) mel * fSp
      else 1000.0 * exp((ln(6.4) / 27.0) * (mel - 15.0))
    }

    private fun fft(real: FloatArray, imag: FloatArray) {
      var j = 0
      for (i in 1 until N_FFT) {
        var bit = N_FFT shr 1
        while ((j and bit) != 0) {
          j = j xor bit
          bit = bit shr 1
        }
        j = j xor bit
        if (i < j) {
          val tr = real[i]; real[i] = real[j]; real[j] = tr
          val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
        }
      }

      var length = 2
      while (length <= N_FFT) {
        val angle = -2.0 * PI / length
        val stepReal = cos(angle)
        val stepImag = sin(angle)
        val half = length / 2
        var start = 0
        while (start < N_FFT) {
          var wr = 1.0
          var wi = 0.0
          for (k in 0 until half) {
            val even = start + k
            val odd = even + half
            val oddReal = real[odd] * wr - imag[odd] * wi
            val oddImag = real[odd] * wi + imag[odd] * wr
            val evenReal = real[even]
            val evenImag = imag[even]
            real[even] = (evenReal + oddReal).toFloat()
            imag[even] = (evenImag + oddImag).toFloat()
            real[odd] = (evenReal - oddReal).toFloat()
            imag[odd] = (evenImag - oddImag).toFloat()
            val nextWr = wr * stepReal - wi * stepImag
            wi = wr * stepImag + wi * stepReal
            wr = nextWr
          }
          start += length
        }
        length = length shl 1
      }
    }
  }

  companion object {
    private const val ASSET_NAME = "instrument_multilabel.onnx"
    private const val MODEL_FILE = "instrument_multilabel.onnx"
    private const val EXPECTED_MODEL_BYTES = 80_731L
    private const val INPUT_NAME = "logmel"
    private const val OUTPUT_NAME = "logits"
    private const val SAMPLE_RATE = 22_050
    private const val CLIP_SECONDS = 10
    private const val N_FFT = 2_048
    private const val HOP_LENGTH = 512
    private const val MEL_BANDS = 96
    private const val FRAME_COUNT = 431
    private const val MIN_FREQUENCY = 30.0
    private const val MAX_FREQUENCY = 11_025.0
    private const val DEFAULT_THRESHOLD = 0.5f

    private val CLASSES = listOf(
      "accordion", "banjo", "bass", "cello", "clarinet",
      "cymbals", "drums", "flute", "guitar", "mallet percussion",
      "mandolin", "organ", "piano", "saxophone", "synthesizer",
      "trombone", "trumpet", "ukulele", "violin", "voice",
    )
  }
}
