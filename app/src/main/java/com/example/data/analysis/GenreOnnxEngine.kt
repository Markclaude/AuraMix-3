package com.example.data.analysis

import android.content.Context
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import org.json.JSONObject
import java.io.Closeable
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.exp
import kotlin.math.max

data class GenrePrediction(
  val genre: String,
  val confidence: Float,
  val isConfident: Boolean = true,
)

internal class GenreOnnxEngine(
  context: Context,
  private val threads: Int = 1,
) : Closeable {
  private val environment = OrtEnvironment.getEnvironment()
  private val options = OrtSession.SessionOptions().apply {
    setIntraOpNumThreads(threads.coerceIn(1, 2))
    setInterOpNumThreads(1)
    setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL)
  }
  private val modelFile: File
  private val means: FloatArray
  private val standardDeviations: FloatArray
  private val genres: List<String>
  private val confidenceThreshold: Float
  private val session: OrtSession
  private val inputName: String
  private val outputName: String

  init {
    val appContext = context.applicationContext
    modelFile = File(appContext.filesDir, MODEL_FILE)
    if (!modelFile.exists() || modelFile.length() != EXPECTED_MODEL_BYTES) {
      appContext.assets.open(ASSET_NAME).use { input ->
        modelFile.outputStream().use { output -> input.copyTo(output) }
      }
    }
    require(modelFile.length() == EXPECTED_MODEL_BYTES) {
      "Genre ONNX asset has an unexpected size."
    }

    val stats = appContext.assets.open(STATS_ASSET).bufferedReader().use { it.readText() }
    val json = JSONObject(stats)
    means = json.getJSONArray("feature_mean").let { array ->
      FloatArray(array.length()) { array.getDouble(it).toFloat() }
    }
    standardDeviations = json.getJSONArray("feature_std").let { array ->
      FloatArray(array.length()) { array.getDouble(it).toFloat() }
    }
    genres = json.getJSONArray("genres").let { array ->
      List(array.length()) { array.getString(it) }
    }
    confidenceThreshold = json.optDouble("threshold", 0.20).toFloat()

    require(means.size == FEATURE_COUNT && standardDeviations.size == FEATURE_COUNT) {
      "Genre feature statistics must contain exactly 45 values."
    }
    require(standardDeviations.all { it.isFinite() && it > 0f }) {
      "Genre feature standard deviations are invalid."
    }
    require(genres.size == OUTPUT_COUNT) {
      "Genre label list must contain exactly 12 classes."
    }

    session = environment.createSession(modelFile.absolutePath, options)
    inputName = session.inputNames.firstOrNull()
      ?: throw IllegalStateException("Genre ONNX model has no input.")
    outputName = session.outputNames.firstOrNull()
      ?: throw IllegalStateException("Genre ONNX model has no output.")
  }

  fun predict(monoPcm22050: FloatArray): GenrePrediction? {
    val rawFeatures = GenreFeatureExtractor.extract(monoPcm22050) ?: return null
    val normalized = FloatArray(FEATURE_COUNT) { index ->
      ((rawFeatures[index] - means[index]) / standardDeviations[index]).coerceIn(-8f, 8f)
    }
    if (!normalized.all { it.isFinite() }) return null

    OnnxTensor.createTensor(
      environment,
      FloatBuffer.wrap(normalized),
      longArrayOf(1L, FEATURE_COUNT.toLong()),
    ).use { tensor ->
      session.run(mapOf(inputName to tensor)).use { outputs ->
        val output = outputs.get(outputName).orElseThrow {
          IllegalStateException("Missing genre ONNX output '$outputName'.")
        } as OnnxTensor
        val buffer = output.floatBuffer
        buffer.rewind()
        val values = FloatArray(OUTPUT_COUNT) {
          if (buffer.hasRemaining()) buffer.get() else Float.NaN
        }
        if (!values.all { it.isFinite() }) return null

        val sum = values.sum()
        val probabilities =
          if (values.all { it in 0f..1f } && kotlin.math.abs(sum - 1f) < 0.02f) {
            values
          } else {
            val maxLogit = values.maxOrNull() ?: return null
            val exponents = FloatArray(values.size) { exp((values[it] - maxLogit).toDouble()).toFloat() }
            val denominator = exponents.sum().takeIf { it > 0f } ?: return null
            FloatArray(values.size) { exponents[it] / denominator }
          }

        val bestIndex = probabilities.indices.maxByOrNull { probabilities[it] } ?: return null
        val confidence = probabilities[bestIndex]
        return GenrePrediction(
          genre = genres[bestIndex],
          confidence = confidence,
          isConfident = confidence >= confidenceThreshold,
        )
      }
    }
  }

  override fun close() {
    runCatching { session.close() }
    runCatching { options.close() }
  }

  companion object {
    private const val ASSET_NAME = "genre_final_v1_standalone.onnx"
    private const val STATS_ASSET = "genre_feature_stats.json"
    private const val MODEL_FILE = "genre_final_v1_standalone.onnx"
    private const val EXPECTED_MODEL_BYTES = 22_897L
    private const val FEATURE_COUNT = 45
    private const val OUTPUT_COUNT = 12
  }
}
