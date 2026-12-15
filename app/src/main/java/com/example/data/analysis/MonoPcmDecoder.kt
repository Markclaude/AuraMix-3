package com.example.data.analysis

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min

internal class MonoPcmDecoder(private val context: Context) {

  private data class DecodeWindowSpec(
    val window: AnalysisWindow,
    val startUs: Long,
    val endUs: Long,
  )

  fun decodeWindows(
    contentUri: String,
    fallbackDurationMs: Long,
    shouldAbort: () -> Boolean,
    mixZonesOnly: Boolean = false,
    onWindowStart: (AnalysisWindow, Long) -> Unit,
    onFrame: (FloatArray) -> Unit,
    onWindowEnd: () -> Unit,
    onTargetSamples: ((FloatArray) -> Unit)? = null,
  ): Boolean {
    if (shouldAbort()) return false

    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
      extractor.setDataSource(context, Uri.parse(contentUri), null)
      var audioTrackIdx = -1
      var trackFormat: MediaFormat? = null
      for (i in 0 until extractor.trackCount) {
        val fmt = extractor.getTrackFormat(i)
        val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
        if (mime.startsWith("audio/")) {
          audioTrackIdx = i
          trackFormat = fmt
          break
        }
      }
      if (audioTrackIdx < 0 || trackFormat == null) return false

      extractor.selectTrack(audioTrackIdx)
      val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: return false
      val durationUs =
        if (trackFormat.containsKey(MediaFormat.KEY_DURATION)) {
          trackFormat.getLong(MediaFormat.KEY_DURATION)
        } else {
          fallbackDurationMs * 1000L
        }
      if (durationUs <= 0L) return false

      val windows =
        if (mixZonesOnly) planMixZoneWindows(durationUs) else planWindows(durationUs)
      codec = MediaCodec.createDecoderByType(mime)
      codec.configure(trackFormat, null, null, 0)
      codec.start()

      val resampler = StreamingMonoResampler(onFrame, onTargetSamples)
      var srcSampleRate =
        (if (trackFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
          trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        } else 44100).coerceIn(8000, 192000)
      var srcChannels =
        (if (trackFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
          trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        } else 2).coerceIn(1, 8)
      var pcmEncoding =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
          trackFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)
        ) {
          trackFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
        } else AudioFormat.ENCODING_PCM_16BIT

      val bufferInfo = MediaCodec.BufferInfo()

      for ((winIdx, spec) in windows.withIndex()) {
        if (shouldAbort()) return false

        if (winIdx > 0) {
          codec.flush()
          extractor.seekTo(spec.startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        }
        resampler.reset()
        onWindowStart(spec.window, spec.startUs / 1000L)

        var inputDone = false
        var outputDone = false
        var idleRounds = 0
        var loopIterations = 0

        while (!outputDone && !shouldAbort() && loopIterations++ < MAX_WINDOW_ITERATIONS) {
          if (!inputDone) {
            val inIdx = codec.dequeueInputBuffer(CODEC_TIMEOUT_US)
            if (inIdx >= 0) {
              val inBuf = codec.getInputBuffer(inIdx)
              if (inBuf != null) {
                val sampleSize = extractor.readSampleData(inBuf, 0)
                val pts = extractor.sampleTime
                if (sampleSize < 0 || pts > spec.endUs + SEEK_TAIL_MARGIN_US) {
                  codec.queueInputBuffer(
                    inIdx,
                    0,
                    0,
                    0L,
                    MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                  )
                  inputDone = true
                } else {
                  codec.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                  extractor.advance()
                }
              }
            }
          }

          val outIdx = codec.dequeueOutputBuffer(bufferInfo, CODEC_TIMEOUT_US)
          when {
            outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
              val outFmt = codec.outputFormat
              if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                srcSampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceIn(8000, 192000)
              }
              if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                srcChannels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
              }
              if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)
              ) {
                pcmEncoding = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
              }
            }
            outIdx >= 0 -> {
              idleRounds = 0
              val outBuf = codec.getOutputBuffer(outIdx)
              val pts = bufferInfo.presentationTimeUs
              if (outBuf != null && bufferInfo.size > 0 && pts >= spec.startUs - 50_000L && pts <= spec.endUs) {
                outBuf.position(bufferInfo.offset)
                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                resampler.pushPcmBuffer(
                  buffer = outBuf,
                  srcSampleRate = srcSampleRate,
                  channels = srcChannels,
                  pcmEncoding = pcmEncoding,
                )
              }
              codec.releaseOutputBuffer(outIdx, false)
              if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0 ||
                pts >= spec.endUs
              ) {
                outputDone = true
              }
            }
            outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
              idleRounds++
              if (idleRounds > 120 && inputDone) {
                outputDone = true
              }
            }
          }
        }
        resampler.flushSamples()
        onWindowEnd()
      }

      return !shouldAbort()
    } catch (_: Throwable) {
      return false
    } finally {
      try {
        codec?.stop()
      } catch (_: Throwable) {}
      try {
        codec?.release()
      } catch (_: Throwable) {}
      try {
        extractor.release()
      } catch (_: Throwable) {}
    }
  }

  private fun planWindows(durationUs: Long): List<DecodeWindowSpec> {
    if (durationUs <= WINDOW_MAIN_US + 5_000_000L) {
      return listOf(DecodeWindowSpec(AnalysisWindow.START, 0L, durationUs))
    }

    val list = ArrayList<DecodeWindowSpec>(3)
    list.add(DecodeWindowSpec(AnalysisWindow.START, 0L, WINDOW_MAIN_US))

    val endStart = max(WINDOW_MAIN_US, durationUs - WINDOW_MAIN_US)
    if (endStart > WINDOW_MAIN_US + WINDOW_MIDDLE_US + 4_000_000L) {
      val midCenter = durationUs / 2L
      val midStart = (midCenter - WINDOW_MIDDLE_US / 2L).coerceAtLeast(WINDOW_MAIN_US)
      val midEnd = (midStart + WINDOW_MIDDLE_US).coerceAtMost(endStart)
      if (midEnd - midStart >= 4_000_000L) {
        list.add(DecodeWindowSpec(AnalysisWindow.MIDDLE, midStart, midEnd))
      }
    }

    list.add(DecodeWindowSpec(AnalysisWindow.END, endStart, durationUs))
    return list
  }

  private fun planMixZoneWindows(durationUs: Long): List<DecodeWindowSpec> {
    if (durationUs <= MIX_ZONE_INTRO_US + MIX_ZONE_OUTRO_US + 4_000_000L) {
      return listOf(DecodeWindowSpec(AnalysisWindow.START, 0L, durationUs))
    }
    return listOf(
      DecodeWindowSpec(AnalysisWindow.START, 0L, MIX_ZONE_INTRO_US),
      DecodeWindowSpec(
        AnalysisWindow.END,
        (durationUs - MIX_ZONE_OUTRO_US).coerceAtLeast(MIX_ZONE_INTRO_US),
        durationUs,
      ),
    )
  }

  internal class StreamingMonoResampler(
    private val onFrame: (FloatArray) -> Unit,
    private val onTargetSamples: ((FloatArray) -> Unit)?,
  ) {
    private val sampleChunk = FloatArray(SAMPLE_CHUNK_SIZE)
    private var sampleChunkSize = 0
    private val frameBuf = FloatArray(Fft1024.SIZE)
    private var frameFill = 0
    private var sourceSampleIndex = -1L
    private var nextOutputPosition = 0.0
    private var prevMonoSample = 0f
    private var hasPrevSample = false

    fun reset() {
      frameFill = 0
      sourceSampleIndex = -1L
      nextOutputPosition = 0.0
      prevMonoSample = 0f
      hasPrevSample = false
    }

    fun pushPcmBuffer(
      buffer: ByteBuffer,
      srcSampleRate: Int,
      channels: Int,
      pcmEncoding: Int,
    ) {
      val ch = channels.coerceIn(1, 8)
      val safeRate = srcSampleRate.coerceIn(8000, 192000)
      val step = (safeRate.toDouble() / TARGET_SAMPLE_RATE).coerceAtLeast(0.05)
      buffer.order(ByteOrder.LITTLE_ENDIAN)

      val monoCount: Int
      if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
        val fb = buffer.asFloatBuffer()
        val totalFrames = fb.remaining() / ch
        monoCount = totalFrames
        for (i in 0 until monoCount) {
          var sum = 0f
          for (c in 0 until ch) sum += fb.get()
          emitSourceSample(sum / ch, step)
        }
      } else {
        val sb = buffer.asShortBuffer()
        val totalFrames = sb.remaining() / ch
        monoCount = totalFrames
        for (i in 0 until monoCount) {
          var sum = 0f
          for (c in 0 until ch) sum += sb.get() / 32768f
          emitSourceSample(sum / ch, step)
        }
      }
    }

    private fun emitSourceSample(currentSample: Float, step: Double) {
      if (!hasPrevSample) {
        prevMonoSample = currentSample
        hasPrevSample = true
        sourceSampleIndex = 0L
        pushTargetSample(currentSample)
        nextOutputPosition = step
        return
      }

      sourceSampleIndex++
      val leftIndex = (sourceSampleIndex - 1L).toDouble()
      while (nextOutputPosition <= sourceSampleIndex.toDouble()) {
        val fraction = (nextOutputPosition - leftIndex).toFloat().coerceIn(0f, 1f)
        val resampled = prevMonoSample + (currentSample - prevMonoSample) * fraction
        pushTargetSample(resampled)
        nextOutputPosition += step
      }
      prevMonoSample = currentSample
    }

    fun flushSamples() {
      if (sampleChunkSize > 0) {
        onTargetSamples?.invoke(sampleChunk.copyOf(sampleChunkSize))
        sampleChunkSize = 0
      }
    }

    private fun pushTargetSample(sample: Float) {
      if (onTargetSamples != null) {
        sampleChunk[sampleChunkSize++] = sample
        if (sampleChunkSize == sampleChunk.size) flushSamples()
      }
      frameBuf[frameFill++] = sample
      if (frameFill == Fft1024.SIZE) {
        onFrame(frameBuf)
        System.arraycopy(
          frameBuf,
          Fft1024.HOP_SIZE,
          frameBuf,
          0,
          Fft1024.SIZE - Fft1024.HOP_SIZE,
        )
        frameFill = Fft1024.SIZE - Fft1024.HOP_SIZE
      }
    }
  }

  companion object {
    private const val SAMPLE_CHUNK_SIZE = 4096
    private const val TARGET_SAMPLE_RATE = 22050.0
    private const val WINDOW_MAIN_US = 60_000_000L
    private const val WINDOW_MIDDLE_US = 15_000_000L
    private const val MIX_ZONE_INTRO_US = 24_000_000L
    private const val MIX_ZONE_OUTRO_US = 28_000_000L
    private const val SEEK_TAIL_MARGIN_US = 250_000L
    private const val CODEC_TIMEOUT_US = 5_000L
    private const val MAX_WINDOW_ITERATIONS = 35_000
  }
}
