package com.example.data.analysis

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object AnalysisPriorityStore {
  private val _isPlaybackActive = MutableStateFlow(false)
  val isPlaybackActive: StateFlow<Boolean> = _isPlaybackActive.asStateFlow()

  private val _prioritySongIds = MutableStateFlow<List<Long>>(emptyList())
  val prioritySongIds: StateFlow<List<Long>> = _prioritySongIds.asStateFlow()

  private val _isWorkerRunning = MutableStateFlow(false)
  val isWorkerRunning: StateFlow<Boolean> = _isWorkerRunning.asStateFlow()

  private val _currentAnalyzingTitle = MutableStateFlow<String?>(null)
  val currentAnalyzingTitle: StateFlow<String?> = _currentAnalyzingTitle.asStateFlow()

  private val _pausedReason = MutableStateFlow<String?>(null)
  val pausedReason: StateFlow<String?> = _pausedReason.asStateFlow()

  @Volatile
  var tagRevision: Long = 0L
    private set

  fun bumpTagRevision() {
    tagRevision++
  }

  fun updatePlaybackActive(active: Boolean) {
    _isPlaybackActive.value = active
  }

  fun updatePriorityQueue(songIds: List<Long>) {
    _prioritySongIds.value = songIds.distinct().take(25)
  }

  fun setPausedReason(reason: String?) {
    _pausedReason.value = reason
  }

  fun setWorkerRunning(running: Boolean, currentTitle: String? = null) {
    _isWorkerRunning.value = running
    _currentAnalyzingTitle.value = if (running) currentTitle else null
    if (running) {
      _pausedReason.value = null
    }
  }
}
