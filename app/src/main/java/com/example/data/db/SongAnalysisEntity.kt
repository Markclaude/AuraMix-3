package com.example.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "song_analysis",
  foreignKeys = [
    ForeignKey(
      entity = SongEntity::class,
      parentColumns = ["id"],
      childColumns = ["songId"],
      onDelete = ForeignKey.CASCADE,
    )
  ],
  indices = [
    Index(value = ["songId"], unique = true),
    Index(value = ["fileSizeBytes", "dateModifiedSec"]),
  ],
)
data class SongAnalysisEntity(
  @PrimaryKey val songId: Long,
  val fileSizeBytes: Long,
  val dateModifiedSec: Long,
  val durationMs: Long,
  val bpm: Float,
  val bpmConfidence: Float,
  val firstBeatMs: Long,
  val downbeatPhase: Int,
  val beatTimesMsCsv: String,
  val energyCurveCsv: String,
  val bassCurveCsv: String,
  val drumCurveCsv: String,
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
  val introInstrumentsCsv: String = "",
  val outroInstrumentsCsv: String = "",
  val instrumentSource: String = "",
  val analysisDurationMs: Long = 0L,
  val analyzedAtMs: Long,
)
