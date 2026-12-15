package com.example.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface SongAnalysisDao {
  @Upsert
  suspend fun upsertAnalysis(analysis: SongAnalysisEntity)

  @Query("SELECT * FROM song_analysis WHERE songId = :songId LIMIT 1")
  suspend fun getAnalysisForSong(songId: Long): SongAnalysisEntity?

  @Query(
    """
    SELECT COUNT(*) FROM songs s
    INNER JOIN song_analysis a ON s.id = a.songId
    WHERE a.fileSizeBytes = s.sizeBytes AND a.dateModifiedSec = s.dateModifiedSec
    """
  )
  fun observeAnalyzedCount(): Flow<Int>

  @Query(
    """
    SELECT COUNT(*) FROM songs s
    INNER JOIN song_analysis a ON s.id = a.songId
    WHERE a.fileSizeBytes = s.sizeBytes
      AND a.dateModifiedSec = s.dateModifiedSec
      AND a.instrumentSource != ''
    """
  )
  fun observeInstrumentTaggedCount(): Flow<Int>

  @Query(
    """
    SELECT AVG(analysisDurationMs) FROM song_analysis
    WHERE analysisDurationMs > 0
    """
  )
  fun observeAverageAnalysisMs(): Flow<Double?>

  @Query(
    """
    SELECT s.* FROM songs s
    LEFT JOIN song_analysis a ON s.id = a.songId
    WHERE s.id IN (:priorityIds)
      AND (a.songId IS NULL OR a.fileSizeBytes != s.sizeBytes OR a.dateModifiedSec != s.dateModifiedSec)
    """
  )
  suspend fun getUnanalyzedSongsInIds(priorityIds: List<Long>): List<SongEntity>

  @Query(
    """
    SELECT s.* FROM songs s
    LEFT JOIN song_analysis a ON s.id = a.songId
    WHERE a.songId IS NULL
       OR a.fileSizeBytes != s.sizeBytes
       OR a.dateModifiedSec != s.dateModifiedSec
    ORDER BY s.dateAddedSec DESC
    LIMIT :limit
    """
  )
  suspend fun getNextUnanalyzedSongs(limit: Int): List<SongEntity>

  @Query(
    """
    SELECT s.* FROM songs s
    INNER JOIN song_analysis a ON s.id = a.songId
    WHERE a.fileSizeBytes = s.sizeBytes
      AND a.dateModifiedSec = s.dateModifiedSec
      AND a.bpm > 0
      AND a.instrumentSource = ''
      AND s.id IN (:priorityIds)
    LIMIT :limit
    """
  )
  suspend fun getAnalyzedPrioritySongsWithoutInstruments(
    priorityIds: List<Long>,
    limit: Int,
  ): List<SongEntity>

  @Query(
    """
    SELECT s.* FROM songs s
    INNER JOIN song_analysis a ON s.id = a.songId
    WHERE a.fileSizeBytes = s.sizeBytes
      AND a.dateModifiedSec = s.dateModifiedSec
      AND a.bpm > 0
      AND a.instrumentSource = ''
    ORDER BY s.dateAddedSec DESC
    LIMIT :limit
    """
  )
  suspend fun getNextAnalyzedSongsWithoutInstruments(limit: Int): List<SongEntity>

  @Query(
    """
    UPDATE song_analysis
    SET introInstrumentsCsv = :introInstrumentsCsv,
        outroInstrumentsCsv = :outroInstrumentsCsv,
        instrumentSource = :instrumentSource,
        analysisDurationMs = CASE
          WHEN :durationMs > 0 THEN :durationMs
          ELSE analysisDurationMs
        END
    WHERE songId = :songId
    """
  )
  suspend fun updateInstrumentTags(
    songId: Long,
    introInstrumentsCsv: String,
    outroInstrumentsCsv: String,
    instrumentSource: String,
    durationMs: Long,
  )

  @Query(
    """
    SELECT COUNT(*) FROM songs s
    LEFT JOIN song_analysis a ON s.id = a.songId
    WHERE a.songId IS NULL
       OR a.fileSizeBytes != s.sizeBytes
       OR a.dateModifiedSec != s.dateModifiedSec
    """
  )
  suspend fun countPendingAnalysis(): Int

  @Query("DELETE FROM song_analysis")
  suspend fun clearAllAnalyses()
}
