package com.example.data.db

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SongTagDao {
  @Query("SELECT * FROM song_tags")
  fun observeAllTags(): Flow<List<SongTagEntity>>

  @Query("SELECT * FROM song_tags WHERE songId = :songId LIMIT 1")
  suspend fun getTagForSong(songId: Long): SongTagEntity?

  @Query(
    """
    INSERT INTO song_tags (songId, autoGenre, autoMood, userGenre, userMood, isGenreFromMetadata, taggedAtMs)
    VALUES (:songId, :autoGenre, :autoMood, NULL, NULL, :isGenreFromMetadata, :taggedAtMs)
    ON CONFLICT(songId) DO UPDATE SET
      autoGenre = excluded.autoGenre,
      autoMood = excluded.autoMood,
      isGenreFromMetadata = excluded.isGenreFromMetadata,
      taggedAtMs = excluded.taggedAtMs
    """
  )
  suspend fun upsertAutoTagPreservingUserCorrection(
    songId: Long,
    autoGenre: String,
    autoMood: String,
    isGenreFromMetadata: Boolean,
    taggedAtMs: Long,
  )

  @Query(
    """
    INSERT INTO song_tags (songId, autoGenre, autoMood, userGenre, userMood, isGenreFromMetadata, taggedAtMs)
    VALUES (:songId, '', '', :userGenre, :userMood, 0, :taggedAtMs)
    ON CONFLICT(songId) DO UPDATE SET
      userGenre = excluded.userGenre,
      userMood = excluded.userMood,
      taggedAtMs = excluded.taggedAtMs
    """
  )
  suspend fun saveUserCorrection(
    songId: Long,
    userGenre: String?,
    userMood: String?,
    taggedAtMs: Long,
  )

  @Query(
    """
    SELECT s.* FROM songs s
    INNER JOIN song_analysis a ON s.id = a.songId
    LEFT JOIN song_tags t ON s.id = t.songId
    WHERE a.fileSizeBytes = s.sizeBytes
      AND a.dateModifiedSec = s.dateModifiedSec
      AND s.id IN (:priorityIds)
      AND (t.songId IS NULL OR t.autoGenre = '' OR t.autoMood = '')
    """
  )
  suspend fun getAnalyzedPrioritySongsWithoutTags(priorityIds: List<Long>): List<SongEntity>

  @Query(
    """
    SELECT s.* FROM songs s
    INNER JOIN song_analysis a ON s.id = a.songId
    LEFT JOIN song_tags t ON s.id = t.songId
    WHERE a.fileSizeBytes = s.sizeBytes
      AND a.dateModifiedSec = s.dateModifiedSec
      AND (t.songId IS NULL OR t.autoGenre = '' OR t.autoMood = '')
    ORDER BY s.dateAddedSec DESC
    LIMIT :limit
    """
  )
  suspend fun getNextAnalyzedSongsWithoutTags(limit: Int): List<SongEntity>

  @Query(
    """
    SELECT COUNT(*) FROM songs s
    INNER JOIN song_analysis a ON s.id = a.songId
    INNER JOIN song_tags t ON s.id = t.songId
    WHERE a.fileSizeBytes = s.sizeBytes
      AND a.dateModifiedSec = s.dateModifiedSec
      AND t.autoGenre != ''
      AND t.autoMood != ''
    """
  )
  fun observeAnalyzedAndTaggedCount(): Flow<Int>

  @Query(
    """
    SELECT COALESCE(NULLIF(TRIM(t.userGenre), ''), NULLIF(TRIM(t.autoGenre), '')) AS name,
           COUNT(*) AS songCount,
           MIN(s.albumArtUri) AS coverArtUri
    FROM songs s
    INNER JOIN song_tags t ON s.id = t.songId
    WHERE COALESCE(NULLIF(TRIM(t.userGenre), ''), NULLIF(TRIM(t.autoGenre), '')) IS NOT NULL
    GROUP BY name
    ORDER BY songCount DESC, name COLLATE NOCASE ASC
    """
  )
  fun observeGenreSummaries(): Flow<List<TagBucketSummary>>

  @Query(
    """
    SELECT COALESCE(NULLIF(TRIM(t.userGenre), ''), NULLIF(TRIM(t.autoGenre), '')) AS name,
           COUNT(*) AS songCount,
           MIN(s.albumArtUri) AS coverArtUri
    FROM songs s
    INNER JOIN song_tags t ON s.id = t.songId
    WHERE COALESCE(NULLIF(TRIM(t.userGenre), ''), NULLIF(TRIM(t.autoGenre), '')) LIKE '%' || :query || '%'
    GROUP BY name
    ORDER BY songCount DESC, name COLLATE NOCASE ASC
    """
  )
  fun searchGenreSummaries(query: String): Flow<List<TagBucketSummary>>

  @Query(
    """
    SELECT COALESCE(NULLIF(TRIM(t.userMood), ''), NULLIF(TRIM(t.autoMood), '')) AS name,
           COUNT(*) AS songCount,
           MIN(s.albumArtUri) AS coverArtUri
    FROM songs s
    INNER JOIN song_tags t ON s.id = t.songId
    WHERE COALESCE(NULLIF(TRIM(t.userMood), ''), NULLIF(TRIM(t.autoMood), '')) IS NOT NULL
    GROUP BY name
    ORDER BY songCount DESC, name COLLATE NOCASE ASC
    """
  )
  fun observeMoodSummaries(): Flow<List<TagBucketSummary>>

  @Query(
    """
    SELECT COALESCE(NULLIF(TRIM(t.userMood), ''), NULLIF(TRIM(t.autoMood), '')) AS name,
           COUNT(*) AS songCount,
           MIN(s.albumArtUri) AS coverArtUri
    FROM songs s
    INNER JOIN song_tags t ON s.id = t.songId
    WHERE COALESCE(NULLIF(TRIM(t.userMood), ''), NULLIF(TRIM(t.autoMood), '')) LIKE '%' || :query || '%'
    GROUP BY name
    ORDER BY songCount DESC, name COLLATE NOCASE ASC
    """
  )
  fun searchMoodSummaries(query: String): Flow<List<TagBucketSummary>>

  @Query(
    """
    SELECT s.* FROM songs s
    INNER JOIN song_tags t ON s.id = t.songId
    WHERE COALESCE(NULLIF(TRIM(t.userGenre), ''), NULLIF(TRIM(t.autoGenre), '')) = :genre
    ORDER BY s.title COLLATE NOCASE ASC
    """
  )
  fun observeSongsByGenre(genre: String): Flow<List<SongEntity>>

  @Query(
    """
    SELECT s.* FROM songs s
    INNER JOIN song_tags t ON s.id = t.songId
    WHERE COALESCE(NULLIF(TRIM(t.userMood), ''), NULLIF(TRIM(t.autoMood), '')) = :mood
    ORDER BY s.title COLLATE NOCASE ASC
    """
  )
  fun observeSongsByMood(mood: String): Flow<List<SongEntity>>

  @Query("UPDATE song_tags SET autoGenre = '', autoMood = '', isGenreFromMetadata = 0")
  suspend fun clearAutoTags()

  @Query(
    "DELETE FROM song_tags WHERE (userGenre IS NULL OR TRIM(userGenre) = '') AND (userMood IS NULL OR TRIM(userMood) = '')"
  )
  suspend fun deleteEmptyUserTags()
}
