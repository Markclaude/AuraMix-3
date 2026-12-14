package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TransitionHistoryDao {
  @Insert
  suspend fun insert(entry: TransitionHistoryEntity)

  @Query("SELECT * FROM transition_history ORDER BY timestampMs DESC, id DESC LIMIT :limit")
  fun observeRecent(limit: Int = 25): Flow<List<TransitionHistoryEntity>>

  @Query("DELETE FROM transition_history WHERE id NOT IN (SELECT id FROM transition_history ORDER BY timestampMs DESC, id DESC LIMIT 40)")
  suspend fun trimOldEntries()

  @Query("DELETE FROM transition_history")
  suspend fun clearAll()
}
