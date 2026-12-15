package com.example.data.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.media3.common.Player
import kotlinx.coroutines.flow.first

private val Context.playbackResumeDataStore by preferencesDataStore(name = "automix_playback_resume")

data class PlaybackResumeSnapshot(
  val queueSongIds: List<Long>,
  val currentIndex: Int,
  val positionMs: Long,
  val shuffleEnabled: Boolean,
  val repeatMode: Int,
)

class PlaybackSnapshotRepository private constructor(context: Context) {
  private val dataStore = context.applicationContext.playbackResumeDataStore

  suspend fun saveSnapshot(
    queueSongIds: List<Long>,
    currentIndex: Int,
    positionMs: Long,
    shuffleEnabled: Boolean,
    repeatMode: Int,
  ) {
    if (queueSongIds.isEmpty() || currentIndex !in queueSongIds.indices) {
      clearSnapshot()
      return
    }
    // Cap persisted queue size around the active window to keep DataStore tiny on 2,000+ track queues
    val maxPersist = 400
    val start =
      if (queueSongIds.size <= maxPersist) 0
      else (currentIndex - maxPersist / 2).coerceIn(0, queueSongIds.size - maxPersist)
    val end = (start + maxPersist).coerceAtMost(queueSongIds.size)
    val trimmedIds = queueSongIds.subList(start, end)
    val adjustedIndex = (currentIndex - start).coerceIn(0, trimmedIds.lastIndex)

    dataStore.edit { prefs ->
      prefs[KEY_QUEUE_IDS] = trimmedIds.joinToString(",")
      prefs[KEY_CURRENT_INDEX] = adjustedIndex
      prefs[KEY_POSITION_MS] = positionMs.coerceAtLeast(0L)
      prefs[KEY_SHUFFLE] = shuffleEnabled
      prefs[KEY_REPEAT_MODE] = repeatMode
    }
  }

  suspend fun loadSnapshot(): PlaybackResumeSnapshot? {
    val prefs = dataStore.data.first()
    val rawIds = prefs[KEY_QUEUE_IDS].orEmpty()
    if (rawIds.isBlank()) return null
    val ids = rawIds.split(",").mapNotNull { it.toLongOrNull() }
    if (ids.isEmpty()) return null
    val idx = (prefs[KEY_CURRENT_INDEX] ?: 0).coerceIn(0, ids.lastIndex)
    return PlaybackResumeSnapshot(
      queueSongIds = ids,
      currentIndex = idx,
      positionMs = (prefs[KEY_POSITION_MS] ?: 0L).coerceAtLeast(0L),
      shuffleEnabled = prefs[KEY_SHUFFLE] ?: false,
      repeatMode = prefs[KEY_REPEAT_MODE] ?: Player.REPEAT_MODE_OFF,
    )
  }

  suspend fun clearSnapshot() {
    dataStore.edit { it.clear() }
  }

  companion object {
    private val KEY_QUEUE_IDS = stringPreferencesKey("queue_ids")
    private val KEY_CURRENT_INDEX = intPreferencesKey("current_index")
    private val KEY_POSITION_MS = longPreferencesKey("position_ms")
    private val KEY_SHUFFLE = booleanPreferencesKey("shuffle")
    private val KEY_REPEAT_MODE = intPreferencesKey("repeat_mode")

    @Volatile private var instance: PlaybackSnapshotRepository? = null

    fun getInstance(context: Context): PlaybackSnapshotRepository =
      instance
        ?: synchronized(this) {
          instance ?: PlaybackSnapshotRepository(context.applicationContext).also { instance = it }
        }
  }
}
