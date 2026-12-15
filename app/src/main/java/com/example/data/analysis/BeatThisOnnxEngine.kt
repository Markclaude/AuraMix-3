package com.example.data.analysis

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.Closeable
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * CPU-only inference for the downloaded Beat This! small0 ONNX models.
 *
 * Input audio must be mono float PCM at 22,050 Hz, normalized to [-1, 1].
 * The log-mel model performs the reference 128-band / 50-fps frontend.
 * Each neural beat-model call is limited to 1,500 frames (30 seconds).
 */
class BeatThisOnnxEngine(
  private val models: BeatModelInstaller.InstalledModels,
  private val threads: Int = 2,
) : Closeable {
  private val environment = OrtEnvironment.getEnvironment()
  private val options = OrtSession.SessionOptions().apply {
    setIntraOpNumThreads(threads.coerceIn(1, 2))
    setInterOpNumThreads(1)
    setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL)
  }
  private val logMelSession = environment.createSession(models.logMelModel.absolutePath, options)
  private val beatSession = environment.createSession(models.beatModel.absolutePath, options)

  data class Result(
    val beatTimesMs: List<Long>,
    val downbeatTimesMs: List<Long>,
    val bpm: Float,
    val confidence: Float,
  )

  fun analyze(monoPcm22050: FloatArray): Result {
    require(monoPcm22050.isNotEmpty()) { "Audio is empty." }
    val sanitized = FloatArray(monoPcm22050.size) { i ->
      monoPcm22050[i].takeIf { it.isFinite() }?.coerceIn(-1f, 1f) ?: 0f
    }

    val mel = runLogMel(sanitized)
    require(mel.size >= MEL_BANDS) { "Log-mel model returned too few values." }
    val frameCount = mel.size / MEL_BANDS
    val beatLogits = FloatArray(frameCount)
    val downbeatLogits = FloatArray(frameCount)

    // Use overlapping 30-second windows; keep the first prediction in overlaps.
    var start = 0
    while (start < frameCount) {
      val count = minOf(WINDOW_FRAMES, frameCount - start)
      val input = FloatArray(WINDOW_FRAMES * MEL_BANDS)
      System.arraycopy(mel, start * MEL_BANDS, input, 0, count * MEL_BANDS)
      val prediction = runBeatModel(input)
      val sourceOffset = if (start == 0) 0 else WINDOW_BORDER
      val destinationOffset = start + sourceOffset
      val copyCount = (count - sourceOffset).coerceAtLeast(0)
      System.arraycopy(prediction.first, sourceOffset, beatLogits, destinationOffset, copyCount)
      System.arraycopy(prediction.second, sourceOffset, downbeatLogits, destinationOffset, copyCount)
      if (start + WINDOW_FRAMES >= frameCount) break
      start += WINDOW_FRAMES - WINDOW_BORDER
    }

    val beats = pickPeaks(beatLogits)
    val downbeats = pickPeaks(downbeatLogits)
    val intervals = beats.zipWithNext { a, b -> (b - a).toFloat() / FRAMES_PER_SECOND }
      .filter { it in MIN_BEAT_SECONDS..MAX_BEAT_SECONDS }
    val bpm = if (intervals.isEmpty()) 0f else 60f / intervals.sorted()[intervals.size / 2]
    val confidence = if (beats.isEmpty()) 0f else {
      beats.map { 1f / (1f + kotlin.math.exp(-beatLogits[it])) }
        .average().toFloat().coerceIn(0f, 1f)
    }

    return Result(
      beatTimesMs = beats.map { (it * 1000f / FRAMES_PER_SECOND).roundToInt().toLong() },
      downbeatTimesMs = downbeats.map { (it * 1000f / FRAMES_PER_SECOND).roundToInt().toLong() },
      bpm = bpm,
      confidence = confidence,
    )
  }

  private fun runLogMel(audio: FloatArray): FloatArray {
    OnnxTensor.createTensor(environment, FloatBuffer.wrap(audio), longArrayOf(audio.size.toLong())).use { input ->
      logMelSession.run(mapOf("audio" to input)).use { outputs ->
        val tensor = outputs.get("spect").orElseThrow { IllegalStateException("Missing log-mel output 'spect'.") } as OnnxTensor
        return tensor.floatBuffer.toFloatArray()
      }
    }
  }

  private fun runBeatModel(spectrogram: FloatArray): Pair<FloatArray, FloatArray> {
    OnnxTensor.createTensor(
      environment,
      FloatBuffer.wrap(spectrogram),
      longArrayOf(1L, WINDOW_FRAMES.toLong(), MEL_BANDS.toLong()),
    ).use { input ->
      beatSession.run(mapOf("spect" to input)).use { outputs ->
        val beat = outputs.get("beat").orElseThrow { IllegalStateException("Missing beat output.") } as OnnxTensor
        val downbeat = outputs.get("downbeat").orElseThrow { IllegalStateException("Missing downbeat output.") } as OnnxTensor
        return beat.floatBuffer.toFloatArray() to downbeat.floatBuffer.toFloatArray()
      }
    }
  }

  private fun pickPeaks(logits: FloatArray): List<Int> {
    val candidates = ArrayList<Int>()
    for (i in logits.indices) {
      if (logits[i] <= 0f) continue
      var isMaximum = true
      for (j in maxOf(0, i - PEAK_RADIUS)..minOf(logits.lastIndex, i + PEAK_RADIUS)) {
        if (logits[j] > logits[i] || (logits[j] == logits[i] && j < i)) {
          isMaximum = false
          break
        }
      }
      if (isMaximum) candidates.add(i)
    }

    // Merge candidates closer than the seven-frame peak neighbourhood.
    val merged = ArrayList<Int>()
    for (candidate in candidates) {
      val last = merged.lastOrNull()
      if (last == null || candidate - last > PEAK_RADIUS * 2) {
        merged.add(candidate)
      } else if (logits[candidate] > logits[last]) {
        merged[merged.lastIndex] = candidate
      }
    }
    return merged
  }

  private fun FloatBuffer.toFloatArray(): FloatArray {
    val duplicate = duplicate()
    duplicate.rewind()
    return FloatArray(duplicate.remaining()).also(duplicate::get)
  }

  override fun close() {
    runCatching { beatSession.close() }
    runCatching { logMelSession.close() }
    runCatching { options.close() }
  }

  companion object {
    private const val MEL_BANDS = 128
    private const val FRAMES_PER_SECOND = 50f
    private const val WINDOW_FRAMES = 1500
    private const val WINDOW_BORDER = 6
    private const val PEAK_RADIUS = 3
    private const val MIN_BEAT_SECONDS = 60f / 215f
    private const val MAX_BEAT_SECONDS = 60f / 55f
  }
}
