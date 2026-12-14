package com.example.data.analysis

import android.content.Context
import android.os.SystemClock
import com.example.data.db.SongEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class MixZoneInstrumentScanResult(
  val introInstruments: Set<InstrumentTag>,
  val outroInstruments: Set<InstrumentTag>,
  val instrumentSource: String,
  val durationMs: Long,
)

class SpectralOnsetAudioAnalyzer(
  context: Context,
  private val instrumentTagger: InstrumentTagger = SpectralInstrumentTagger(),
) : AudioAnalyzer {
  private val decoder = MonoPcmDecoder(context.applicationContext)

  override suspend fun analyze(
    song: SongEntity,
    shouldAbort: () -> Boolean,
    detectMixZoneInstruments: Boolean,
  ): AudioAnalysisResult? =
    withContext(Dispatchers.Default) {
      if (shouldAbort()) return@withContext null

      val startMs = SystemClock.elapsedRealtime()
      val accumulator =
        DspSessionAccumulator(
          durationMs = song.durationMs,
          detectMixZoneInstruments = detectMixZoneInstruments,
          instrumentTagger = instrumentTagger,
        )
      val decodedOk =
        decoder.decodeWindows(
          contentUri = song.contentUri,
          fallbackDurationMs = song.durationMs,
          shouldAbort = shouldAbort,
          mixZonesOnly = false,
          onWindowStart = { window, offsetMs -> accumulator.startWindow(window, offsetMs) },
          onFrame = { frame -> accumulator.processFrame(frame) },
          onWindowEnd = { accumulator.finishCurrentWindow() },
        )

      if (!decodedOk || shouldAbort()) {
        return@withContext null
      }

      val elapsedMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
      accumulator.finalizeResult(
        songId = song.id,
        fileSizeBytes = song.sizeBytes,
        dateModifiedSec = song.dateModifiedSec,
        analysisDurationMs = elapsedMs,
      )
    }

  suspend fun analyzeMixZoneInstrumentsOnly(
    song: SongEntity,
    shouldAbort: () -> Boolean,
  ): MixZoneInstrumentScanResult? =
    withContext(Dispatchers.Default) {
      if (shouldAbort()) return@withContext null

      val startMs = SystemClock.elapsedRealtime()
      val accumulator =
        DspSessionAccumulator(
          durationMs = song.durationMs,
          detectMixZoneInstruments = true,
          instrumentTagger = instrumentTagger,
        )
      val decodedOk =
        decoder.decodeWindows(
          contentUri = song.contentUri,
          fallbackDurationMs = song.durationMs,
          shouldAbort = shouldAbort,
          mixZonesOnly = true,
          onWindowStart = { window, offsetMs -> accumulator.startWindow(window, offsetMs) },
          onFrame = { frame -> accumulator.processFrame(frame) },
          onWindowEnd = { accumulator.finishCurrentWindow() },
        )

      if (!decodedOk || shouldAbort()) {
        return@withContext null
      }

      val (intro, outro) = accumulator.finalizeMixZoneInstrumentsOnly()
      val elapsedMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
      MixZoneInstrumentScanResult(
        introInstruments = intro,
        outroInstruments = outro,
        instrumentSource = DspSessionAccumulator.INSTRUMENT_SOURCE_SPECTRAL_DSP,
        durationMs = elapsedMs,
      )
    }
}
