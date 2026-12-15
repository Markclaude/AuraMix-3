package com.example.data.analysis

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/**
 * Downloads the small Beat This! beat/downbeat model and its log-mel frontend once.
 *
 * The models are kept in app-private storage (not bundled in the APK and not uploaded anywhere).
 * SHA-256 is checked before a temporary download is promoted to its final filename.
 */
class BeatModelInstaller(context: Context) {
  private val modelDirectory = File(context.noBackupFilesDir, "auramix/models/beat-this").apply {
    if (!exists()) mkdirs()
  }

  data class InstalledModels(
    val beatModel: File,
    val logMelModel: File,
  )

  suspend fun installIfNeeded(
    onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
  ): InstalledModels = withContext(Dispatchers.IO) {
    require(modelDirectory.isDirectory) { "Unable to create the private model directory." }
    val requiredBytes = BeatModelCatalog.totalBytes
    require(modelDirectory.usableSpace >= requiredBytes + 2_000_000L) {
      "Not enough free storage to download the offline beat models."
    }

    val beat = downloadVerified(BeatModelCatalog.beatModel, onProgress)
    val mel = downloadVerified(BeatModelCatalog.logMelModel, onProgress)
    InstalledModels(beatModel = beat, logMelModel = mel)
  }

  fun installedModelsOrNull(): InstalledModels? {
    val beat = File(modelDirectory, BeatModelCatalog.beatModel.fileName)
    val mel = File(modelDirectory, BeatModelCatalog.logMelModel.fileName)
    return if (isValid(beat, BeatModelCatalog.beatModel) &&
      isValid(mel, BeatModelCatalog.logMelModel)
    ) InstalledModels(beat, mel) else null
  }

  private suspend fun downloadVerified(
    model: BeatModelCatalog.ModelFile,
    onProgress: (Long, Long) -> Unit,
  ): File {
    val destination = File(modelDirectory, model.fileName)
    if (isValid(destination, model)) return destination

    val partial = File(modelDirectory, "${model.fileName}.part")
    partial.delete()
    var connection: HttpURLConnection? = null
    try {
      connection = (URL(model.downloadUrl).openConnection() as HttpURLConnection).apply {
        connectTimeout = CONNECT_TIMEOUT_MS
        readTimeout = READ_TIMEOUT_MS
        instanceFollowRedirects = true
        requestMethod = "GET"
        setRequestProperty("User-Agent", "AuraMix-Android")
      }
      connection.connect()
      check(connection.responseCode in 200..299) {
        "Model download failed (HTTP ${connection.responseCode})."
      }

      val expectedLength = model.byteCount
      var downloaded = 0L
      connection.inputStream.use { input ->
        FileOutputStream(partial).use { output ->
          val buffer = ByteArray(BUFFER_SIZE)
          while (true) {
            coroutineContext.ensureActive()
            val count = input.read(buffer)
            if (count < 0) break
            downloaded += count
            check(downloaded <= expectedLength) { "Downloaded model is larger than expected." }
            output.write(buffer, 0, count)
            onProgress(downloaded, expectedLength)
          }
          output.fd.sync()
        }
      }

      check(downloaded == expectedLength) { "Model download was incomplete." }
      check(sha256(partial) == model.sha256) { "Model checksum verification failed." }
      if (destination.exists()) destination.delete()
      check(partial.renameTo(destination)) { "Could not save the verified model." }
      return destination
    } catch (error: Throwable) {
      partial.delete()
      throw error
    } finally {
      connection?.disconnect()
    }
  }

  private fun isValid(file: File, model: BeatModelCatalog.ModelFile): Boolean =
    file.isFile && file.length() == model.byteCount && runCatching { sha256(file) == model.sha256 }.getOrDefault(false)

  private fun sha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().buffered().use { input ->
      val buffer = ByteArray(BUFFER_SIZE)
      while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        digest.update(buffer, 0, count)
      }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
  }

  companion object {
    private const val BUFFER_SIZE = 64 * 1024
    private const val CONNECT_TIMEOUT_MS = 20_000
    private const val READ_TIMEOUT_MS = 45_000
  }
}

object BeatModelCatalog {
  data class ModelFile(
    val fileName: String,
    val downloadUrl: String,
    val byteCount: Long,
    val sha256: String,
  )

  // Beat This! small0 checkpoint (MIT) and its fixed log-mel frontend.
  // Pinned to the published SHA-256 hashes so an upstream file change cannot silently replace a model.
  val beatModel = ModelFile(
    fileName = "beat_this_small0.onnx",
    downloadUrl = "https://huggingface.co/nilsbc/beat-this-onnx/resolve/main/beat_this_small0.onnx",
    byteCount = 10_555_642L,
    sha256 = "53fda6e96afae7f44d898fa5f020272eda967a92839306bf7a3d0898fb8a0d9a",
  )

  val logMelModel = ModelFile(
    fileName = "logmel.onnx",
    downloadUrl = "https://huggingface.co/nilsbc/beat-this-onnx/resolve/main/logmel.onnx",
    byteCount = 4_468_830L,
    sha256 = "f5afa499f5a42b05ea89a214561170cd4b76f92d67d3227f7c9833e8d79bbb43",
  )

  val totalBytes: Long get() = beatModel.byteCount + logMelModel.byteCount
}
