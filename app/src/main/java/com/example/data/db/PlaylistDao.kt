package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {
  @Query(
    """
    SELECT p.playlistId,
           p.name,
           p.createdAtMs,
           COUNT(ps.songId) AS songCount,
           (
             SELECT s.albumArtUri
             FROM playlist_songs ps2
             INNER JOIN songs s ON s.id = ps2.songId
             WHERE ps2.playlistId = p.playlistId
             ORDER BY ps2.position ASC
             LIMIT 1
           ) AS coverArtUri
    FROM playlists p
    LEFT JOIN playlist_songs ps ON p.playlistId = ps.playlistId
    GROUP BY p.playlistId
    ORDER BY p.createdAtMs DESC
    """
  )
  fun observePlaylists(): Flow<List<PlaylistSummary>>

  @Query(
    """
    SELECT p.playlistId,
           p.name,
           p.createdAtMs,
           COUNT(ps.songId) AS songCount,
           (
             SELECT s.albumArtUri
             FROM playlist_songs ps2
             INNER JOIN songs s ON s.id = ps2.songId
             WHERE ps2.playlistId = p.playlistId
             ORDER BY ps2.position ASC
             LIMIT 1
           ) AS coverArtUri
    FROM playlists p
    LEFT JOIN playlist_songs ps ON p.playlistId = ps.playlistId
    WHERE p.name LIKE '%' || :query || '%'
    GROUP BY p.playlistId
    ORDER BY p.createdAtMs DESC
    """
  )
  fun searchPlaylists(query: String): Flow<List<PlaylistSummary>>

  @Query(
    """
    SELECT s.*
    FROM songs s
    INNER JOIN playlist_songs ps ON ps.songId = s.id
    WHERE ps.playlistId = :playlistId
    ORDER BY ps.position ASC
    """
  )
  fun observeSongsForPlaylist(playlistId: Long): Flow<List<SongEntity>>

  @Query("SELECT songId FROM playlist_songs WHERE playlistId = :playlistId")
  fun observeSongIdsForPlaylist(playlistId: Long): Flow<List<Long>>

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertPlaylist(playlist: PlaylistEntity): Long

  @Query("UPDATE playlists SET name = :name WHERE playlistId = :playlistId")
  suspend fun renamePlaylist(playlistId: Long, name: String)

  @Query("DELETE FROM playlists WHERE playlistId = :playlistId")
  suspend fun deletePlaylist(playlistId: Long)

  @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_songs WHERE playlistId = :playlistId")
  suspend fun getMaxPosition(playlistId: Long): Int

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertPlaylistSongs(refs: List<PlaylistSongCrossRef>)

  @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId AND songId = :songId")
  suspend fun removeSongFromPlaylist(playlistId: Long, songId: Long)
}
