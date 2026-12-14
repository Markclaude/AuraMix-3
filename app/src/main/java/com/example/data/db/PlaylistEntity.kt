package com.example.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "playlists")
data class PlaylistEntity(
  @PrimaryKey(autoGenerate = true) val playlistId: Long = 0,
  val name: String,
  val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "playlist_songs",
  primaryKeys = ["playlistId", "songId"],
  foreignKeys = [
    ForeignKey(
      entity = PlaylistEntity::class,
      parentColumns = ["playlistId"],
      childColumns = ["playlistId"],
      onDelete = ForeignKey.CASCADE,
    ),
    ForeignKey(
      entity = SongEntity::class,
      parentColumns = ["id"],
      childColumns = ["songId"],
      onDelete = ForeignKey.CASCADE,
    ),
  ],
  indices = [Index(value = ["playlistId"]), Index(value = ["songId"])],
)
data class PlaylistSongCrossRef(
  val playlistId: Long,
  val songId: Long,
  val position: Int,
)

data class PlaylistSummary(
  val playlistId: Long,
  val name: String,
  val createdAtMs: Long,
  val songCount: Int,
  val coverArtUri: String?,
)
