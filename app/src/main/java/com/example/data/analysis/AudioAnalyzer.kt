package com.example.data.analysis

import com.example.data.db.SongAnalysisEntity
import com.example.data.db.SongEntity

data class AudioAnalysisResult(
  val songId: Long,
  val fileSizeBytes: Long,
  val dateModifiedSec: Long,
  val durationMs: Long,
  val bpm: Float,
  val bpmConfidence: Float,
  val firstBeatMs: Long,
  val downbeatPhase: Int,
  val beatTimesMs: List<Long>,
  val energyCurve: List<Float>,
  val bassCurve: List<Float>,
  val drumCurve: List<Float>,
  val introEndMs: Long,
  val outroStartMs: Long,
  val vocalStartMs: Long,
  val vocalEndMs: Long,
  val musicalKey: String,
  val keyConfidence: Float,
  val loudnessDb: Float,
  val avgEnergy: Float,
  val avgBass: Float,
  val avgDrums: Float,
  val mixInPointMs: Long = 0L,
  val mixOutPointMs: Long = 0L,
  val mood: String = "",
  val acousticStyle: String = "",
  val introInstruments: Set<InstrumentTag> = emptySet(),
  val outroInstruments: Set<InstrumentTag> = emptySet(),
  val instrumentSource: String = "",
  val analysisDurationMs: Long = 0L,
  val genrePrediction: GenrePrediction? = null,
) {
  fun toEntity(analyzedAtMs: Long = System.currentTimeMillis()): SongAnalysisEntity =
    SongAnalysisEntity(
      songId = songId,
      fileSizeBytes = fileSizeBytes,
      dateModifiedSec = dateModifiedSec,
      durationMs = durationMs,
      bpm = bpm,
      bpmConfidence = bpmConfidence,
      firstBeatMs = firstBeatMs,
      downbeatPhase = downbeatPhase,
      beatTimesMsCsv = beatTimesMs.joinToString(","),
      energyCurveCsv = energyCurve.joinToString(",") { "%.3f".format(java.util.Locale.US, it) },
      bassCurveCsv = bassCurve.joinToString(",") { "%.3f".format(java.util.Locale.US, it) },
      drumCurveCsv = drumCurve.joinToString(",") { "%.3f".format(java.util.Locale.US, it) },
      introEndMs = introEndMs,
      outroStartMs = outroStartMs,
      vocalStartMs = vocalStartMs,
      vocalEndMs = vocalEndMs,
      musicalKey = musicalKey,
      keyConfidence = keyConfidence,
      loudnessDb = loudnessDb,
      avgEnergy = avgEnergy,
      avgBass = avgBass,
      avgDrums = avgDrums,
      mixInPointMs = mixInPointMs,
      mixOutPointMs = mixOutPointMs,
      mood = mood,
      acousticStyle = acousticStyle,
      introInstrumentsCsv = SpectralInstrumentTagger.toCsv(introInstruments),
      outroInstrumentsCsv = SpectralInstrumentTagger.toCsv(outroInstruments),
      instrumentSource = instrumentSource,
      analysisDurationMs = analysisDurationMs,
      analyzedAtMs = analyzedAtMs,
    )
}

/**
 * Abstraction for offline per-song audio feature extraction.
 * Can be swapped later for Essentia or a TFLite beat-tracking model without touching WorkManager or Room.
 */
interface AudioAnalyzer {
  suspend fun analyze(
    song: SongEntity,
    shouldAbort: () -> Boolean,
    detectMixZoneInstruments: Boolean = false,
  ): AudioAnalysisResult?
}
