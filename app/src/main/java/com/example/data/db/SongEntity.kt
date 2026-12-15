package com.example.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "songs",
  indices = [
    Index(value = ["title"]),
    Index(value = ["artist"]),
    Index(value = ["albumId"]),
    Index(value = ["album"]),
    Index(value = ["genre"]),
    Index(value = ["dateAddedSec"]),
    Index(value = ["path"]),
  ],
)
data class SongEntity(
  @PrimaryKey val id: Long,
  val contentUri: String,
  val title: String,
  val artist: String,
  val albumId: Long,
  val album: String,
  val durationMs: Long,
  val trackNumber: Int,
  val year: Int,
  val mimeType: String,
  val path: String,
  val sizeBytes: Long,
  val dateModifiedSec: Long,
  val dateAddedSec: Long,
  val albumArtUri: String,
  val genre: String = "",
)

data class SongSyncSnapshot(
  val id: Long,
  val path: String,
  val sizeBytes: Long,
  val dateModifiedSec: Long,
)

data class ArtistSummary(
  val artist: String,
  val songCount: Int,
  val albumCount: Int,
  val coverArtUri: String,
)

data class AlbumSummary(
  val albumId: Long,
  val album: String,
  val artist: String,
  val songCount: Int,
  val totalDurationMs: Long,
  val albumArtUri: String,
)
