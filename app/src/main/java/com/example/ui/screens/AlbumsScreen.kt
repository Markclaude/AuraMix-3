package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.AlbumSummary
import com.example.data.db.SongEntity
import com.example.data.db.SongTagEntity
import com.example.ui.components.AlbumFallbackThumbnail
import com.example.ui.components.SongRow
import com.example.ui.components.formatDurationMs
import com.example.ui.components.formatTrackCount

@Composable
fun AlbumsScreen(
  albums: List<AlbumSummary>,
  selectedAlbum: AlbumSummary?,
  albumSongs: List<SongEntity>,
  songTagsById: Map<Long, SongTagEntity>,
  currentTrackId: Long?,
  isPlaying: Boolean,
  isSearchActive: Boolean,
  onAlbumClick: (AlbumSummary) -> Unit,
  onCloseAlbum: () -> Unit,
  onPlayAlbumSongs: (List<SongEntity>, Int, Boolean) -> Unit,
  onPlayNext: (SongEntity) -> Unit,
  onAddToQueue: (SongEntity) -> Unit,
  onAddToPlaylist: (SongEntity) -> Unit,
  onEditTags: (SongEntity) -> Unit,
  bottomContentPadding: Dp,
  modifier: Modifier = Modifier,
) {
  if (selectedAlbum != null) {
    BackHandler { onCloseAlbum() }
    AlbumDetailContent(
      album = selectedAlbum,
      songs = albumSongs,
      songTagsById = songTagsById,
      currentTrackId = currentTrackId,
      isPlaying = isPlaying,
      onBack = onCloseAlbum,
      onSongClick = { idx -> onPlayAlbumSongs(albumSongs, idx, false) },
      onPlayAll = { onPlayAlbumSongs(albumSongs, 0, false) },
      onShuffleAll = {
        if (albumSongs.isNotEmpty()) {
          onPlayAlbumSongs(albumSongs, albumSongs.indices.random(), true)
        }
      },
      onPlayNext = onPlayNext,
      onAddToQueue = onAddToQueue,
      onAddToPlaylist = onAddToPlaylist,
      onEditTags = onEditTags,
      bottomContentPadding = bottomContentPadding,
      modifier = modifier,
    )
    return
  }

  if (albums.isEmpty()) {
    EmptyLibraryState(
      isSearchActive = isSearchActive,
      title =
        if (isSearchActive) stringResource(R.string.empty_search_title)
        else "No albums yet",
      subtitle =
        if (isSearchActive) stringResource(R.string.empty_search_subtitle)
        else "Albums appear automatically once your local music is synced.",
      onRescan = null,
      modifier = modifier,
    )
    return
  }

  LazyVerticalGrid(
    columns = GridCells.Adaptive(minSize = 156.dp),
    modifier = modifier.fillMaxSize().testTag("albums_grid"),
    contentPadding =
      PaddingValues(
        start = 14.dp,
        end = 14.dp,
        top = 8.dp,
        bottom = bottomContentPadding + 16.dp,
      ),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    items(
      items = albums,
      key = { it.albumId },
      contentType = { "album_card" },
    ) { album ->
      Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
        modifier =
          Modifier
            .fillMaxWidth()
            .clickable { onAlbumClick(album) }
            .testTag("album_card_${album.albumId}"),
      ) {
        Column(modifier = Modifier.padding(10.dp)) {
          AlbumFallbackThumbnail(
            artUri = album.albumArtUri,
            contentDescription = album.album,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
          )
          Spacer(modifier = Modifier.height(10.dp))
          Text(
            text = album.album,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "${album.artist} • ${formatTrackCount(album.songCount)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@Composable
private fun AlbumDetailContent(
  album: AlbumSummary,
  songs: List<SongEntity>,
  songTagsById: Map<Long, SongTagEntity>,
  currentTrackId: Long?,
  isPlaying: Boolean,
  onBack: () -> Unit,
  onSongClick: (Int) -> Unit,
  onPlayAll: () -> Unit,
  onShuffleAll: () -> Unit,
  onPlayNext: (SongEntity) -> Unit,
  onAddToQueue: (SongEntity) -> Unit,
  onAddToPlaylist: (SongEntity) -> Unit,
  onEditTags: (SongEntity) -> Unit,
  bottomContentPadding: Dp,
  modifier: Modifier = Modifier,
) {
  LazyColumn(
    modifier = modifier.fillMaxSize().testTag("album_detail_list"),
    contentPadding = PaddingValues(bottom = bottomContentPadding + 16.dp),
  ) {
    item(key = "album_header") {
      Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(
            onClick = onBack,
            modifier = Modifier.size(48.dp).testTag("album_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = "Back to albums",
            )
          }
          Spacer(modifier = Modifier.width(8.dp))
          AlbumFallbackThumbnail(
            artUri = album.albumArtUri,
            contentDescription = album.album,
            modifier = Modifier.size(72.dp),
          )
          Spacer(modifier = Modifier.width(14.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = album.album,
              style = MaterialTheme.typography.titleLarge,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = album.artist,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "${formatTrackCount(songs.size)} • ${formatDurationMs(album.totalDurationMs)}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          Button(
            onClick = onPlayAll,
            enabled = songs.isNotEmpty(),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f).height(48.dp).testTag("album_play_all_button"),
          ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.play_all))
          }
          FilledTonalButton(
            onClick = onShuffleAll,
            enabled = songs.isNotEmpty(),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f).height(48.dp).testTag("album_shuffle_button"),
          ) {
            Icon(Icons.Rounded.Shuffle, contentDescription = null)
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.shuffle_all))
          }
        }
      }
    }

    itemsIndexed(
      items = songs,
      key = { _, song -> song.id },
      contentType = { _, _ -> "song_row" },
    ) { index, song ->
      SongRow(
        song = song,
        isCurrentTrack = song.id == currentTrackId,
        isPlaying = isPlaying,
        onClick = { onSongClick(index) },
        onPlayNext = { onPlayNext(song) },
        onAddToQueue = { onAddToQueue(song) },
        onAddToPlaylist = { onAddToPlaylist(song) },
        songTag = songTagsById[song.id],
        onEditTags = { onEditTags(song) },
      )
    }
  }
}
