package com.example.player

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.example.data.db.SongEntity

data class QueueTrack(
  val queueIndex: Int,
  val songId: Long,
  val title: String,
  val artist: String,
  val album: String,
  val albumArtUri: String,
  val durationMs: Long,
  val genre: String = "",
)

private const val EXTRA_DURATION_MS = "d"
private const val EXTRA_GENRE = "g"

fun SongEntity.toMediaItem(): MediaItem {
  val extras =
    Bundle(2).apply {
      putLong(EXTRA_DURATION_MS, durationMs)
      if (genre.isNotBlank()) putString(EXTRA_GENRE, genre)
    }
  val metadata =
    MediaMetadata.Builder()
      .setTitle(title)
      .setArtist(artist)
      .setAlbumTitle(album)
      .setArtworkUri(Uri.parse(albumArtUri))
      .setExtras(extras)
      .build()

  return MediaItem.Builder()
    .setMediaId(id.toString())
    .setUri(Uri.parse(contentUri))
    .setMediaMetadata(metadata)
    .build()
}

fun MediaItem.toQueueTrack(index: Int): QueueTrack {
  val md = mediaMetadata
  val duration = md.extras?.getLong(EXTRA_DURATION_MS, 0L) ?: 0L
  val genre = md.extras?.getString(EXTRA_GENRE).orEmpty()
  val artUri = md.artworkUri?.toString().orEmpty()

  return QueueTrack(
    queueIndex = index,
    songId = mediaId.toLongOrNull() ?: index.toLong(),
    title = md.title?.toString()?.ifBlank { "Unknown Track" } ?: "Unknown Track",
    artist = md.artist?.toString()?.ifBlank { "Unknown Artist" } ?: "Unknown Artist",
    album = md.albumTitle?.toString()?.ifBlank { "Unknown Album" } ?: "Unknown Album",
    albumArtUri = artUri,
    durationMs = duration,
    genre = genre,
  )
}
