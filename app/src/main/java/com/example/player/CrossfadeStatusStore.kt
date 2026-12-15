package com.example.player

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class UpcomingTransitionPreview(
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

data class CrossfadeStatus(
  val isCrossfading: Boolean = false,
  val outgoingTitle: String = "",
  val incomingTitle: String = "",
  val progress: Float = 0f,
  val effectiveFadeMs: Long = 0L,
  val preloadedNextTitle: String? = null,
  val isPhraseAligned: Boolean = false,
  val plannedOutPointMs: Long = 0L,
  val plannedInPointMs: Long = 0L,
  val mixDetailLabel: String = "",
  val compatibilityScore: Int = 0,
  val transitionStyleLabel: String = "",
  val upcomingPreview: UpcomingTransitionPreview? = null,
  val lastErrorMessage: String? = null,
)

object CrossfadeStatusStore {
  private val _status = MutableStateFlow(CrossfadeStatus())
  val status: StateFlow<CrossfadeStatus> = _status.asStateFlow()

  fun update(transform: (CrossfadeStatus) -> CrossfadeStatus) {
    _status.value = transform(_status.value)
  }

  fun clearError() {
    _status.value = _status.value.copy(lastErrorMessage = null)
  }

  fun clearCrossfade() {
    _status.value =
      _status.value.copy(
        isCrossfading = false,
        outgoingTitle = "",
        incomingTitle = "",
        progress = 0f,
        effectiveFadeMs = 0L,
      )
  }

  fun resetAll() {
    _status.value = CrossfadeStatus(lastErrorMessage = _status.value.lastErrorMessage)
  }
}
