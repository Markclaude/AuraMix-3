package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "transition_history")
data class TransitionHistoryEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val timestampMs: Long,
  val outgoingTitle: String,
  val outgoingMeta: String,
  val incomingTitle: String,
  val incomingMeta: String,
  val totalScore: Int,
  val bpmScore: Int,
  val keyScore: Int,
  val energyScore: Int,
  val genreScore: Int,
  val moodScore: Int,
  val chosenStyle: String,
  val styleLabel: String,
  val appliedStretchPct: Float,
  val fadeDurationMs: Long,
  val outPointMs: Long,
  val inPointMs: Long,
  val notes: String,
  val outgoingGenre: String = "",
  val outgoingMood: String = "",
  val incomingGenre: String = "",
  val incomingMood: String = "",
  val instrumentSummary: String = "",
)
