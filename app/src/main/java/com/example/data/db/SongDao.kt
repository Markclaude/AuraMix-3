package com.example.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface SongDao {
  @Query("SELECT * FROM songs ORDER BY title COLLATE NOCASE ASC")
  fun observeAllSongs(): Flow<List<SongEntity>>

  @Query("SELECT * FROM songs ORDER BY title COLLATE NOCASE ASC LIMIT :limit OFFSET :offset")
  suspend fun getSongsPage(limit: Int, offset: Int): List<SongEntity>

  @Query("SELECT * FROM songs ORDER BY title COLLATE NOCASE ASC")
  suspend fun getAllSongsSnapshot(): List<SongEntity>

  @Query(
    """
    SELECT * FROM songs
    WHERE title LIKE '%' || :query || '%'
       OR artist LIKE '%' || :query || '%'
       OR album LIKE '%' || :query || '%'
    ORDER BY title COLLATE NOCASE ASC
    """
  )
  fun searchSongs(query: String): Flow<List<SongEntity>>

  @Query(
    """
    SELECT * FROM songs
    WHERE title LIKE '%' || :query || '%'
       OR artist LIKE '%' || :query || '%'
       OR album LIKE '%' || :query || '%'
    ORDER BY title COLLATE NOCASE ASC
    LIMIT :limit OFFSET :offset
    """
  )
  suspend fun searchSongsPage(query: String, limit: Int, offset: Int): List<SongEntity>

  @Query(
    """
    SELECT * FROM songs
    WHERE title LIKE '%' || :query || '%'
       OR artist LIKE '%' || :query || '%'
       OR album LIKE '%' || :query || '%'
    ORDER BY title COLLATE NOCASE ASC
    """
  )
  suspend fun searchSongsSnapshot(query: String): List<SongEntity>

  @Query("SELECT * FROM songs WHERE id IN (:ids)")
  suspend fun getSongsByIds(ids: List<Long>): List<SongEntity>

  @Query(
    """
    SELECT artist,
           COUNT(*) AS songCount,
           COUNT(DISTINCT albumId) AS albumCount,
           MIN(albumArtUri) AS coverArtUri
    FROM songs
    GROUP BY artist
    ORDER BY artist COLLATE NOCASE ASC
    """
  )
  fun observeArtists(): Flow<List<ArtistSummary>>

  @Query(
    """
    SELECT artist,
           COUNT(*) AS songCount,
           COUNT(DISTINCT albumId) AS albumCount,
           MIN(albumArtUri) AS coverArtUri
    FROM songs
    WHERE artist LIKE '%' || :query || '%'
    GROUP BY artist
    ORDER BY artist COLLATE NOCASE ASC
    """
  )
  fun searchArtists(query: String): Flow<List<ArtistSummary>>

  @Query(
    """
    SELECT albumId,
           album,
           artist,
           COUNT(*) AS songCount,
           SUM(durationMs) AS totalDurationMs,
           MIN(albumArtUri) AS albumArtUri
    FROM songs
    GROUP BY albumId
    ORDER BY album COLLATE NOCASE ASC
    """
  )
  fun observeAlbums(): Flow<List<AlbumSummary>>

  @Query(
    """
    SELECT albumId,
           album,
           artist,
           COUNT(*) AS songCount,
           SUM(durationMs) AS totalDurationMs,
           MIN(albumArtUri) AS albumArtUri
    FROM songs
    WHERE album LIKE '%' || :query || '%' OR artist LIKE '%' || :query || '%'
    GROUP BY albumId
    ORDER BY album COLLATE NOCASE ASC
    """
  )
  fun searchAlbums(query: String): Flow<List<AlbumSummary>>

  @Query("SELECT * FROM songs WHERE artist = :artist ORDER BY album COLLATE NOCASE ASC, trackNumber ASC, title COLLATE NOCASE ASC")
  fun observeSongsByArtist(artist: String): Flow<List<SongEntity>>

  @Query("SELECT * FROM songs WHERE albumId = :albumId ORDER BY trackNumber ASC, title COLLATE NOCASE ASC")
  fun observeSongsByAlbum(albumId: Long): Flow<List<SongEntity>>

  @Query("SELECT COUNT(*) FROM songs")
  fun observeSongCount(): Flow<Int>

  @Query("SELECT id, path, sizeBytes, dateModifiedSec FROM songs")
  suspend fun getAllSyncSnapshots(): List<SongSyncSnapshot>

  @Upsert
  suspend fun upsertSongs(songs: List<SongEntity>)

  @Query("DELETE FROM songs WHERE id IN (:ids)")
  suspend fun deleteSongsByIds(ids: List<Long>)
}
