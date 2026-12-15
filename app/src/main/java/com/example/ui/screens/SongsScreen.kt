package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.SongEntity
import com.example.data.db.SongTagEntity
import com.example.ui.components.SongRow
import com.example.ui.components.formatTrackCount

@Composable
fun SongsScreen(
  songs: List<SongEntity>,
  totalSongCount: Int,
  hasMoreSongs: Boolean,
  isLoadingMore: Boolean,
  songTagsById: Map<Long, SongTagEntity>,
  currentTrackId: Long?,
  isPlaying: Boolean,
  isSearchActive: Boolean,
  onLoadMore: () -> Unit,
  onSongClick: (Int) -> Unit,
  onShuffleAll: () -> Unit,
  onRescan: () -> Unit,
  onPlayNext: (SongEntity) -> Unit,
  onAddToQueue: (SongEntity) -> Unit,
  onAddToPlaylist: (SongEntity) -> Unit,
  onEditTags: (SongEntity) -> Unit,
  bottomContentPadding: androidx.compose.ui.unit.Dp,
  modifier: Modifier = Modifier,
) {
  if (songs.isEmpty()) {
    EmptyLibraryState(
      isSearchActive = isSearchActive,
      title =
        if (isSearchActive) stringResource(R.string.empty_search_title)
        else stringResource(R.string.empty_songs_title),
      subtitle =
        if (isSearchActive) stringResource(R.string.empty_search_subtitle)
        else stringResource(R.string.empty_songs_subtitle),
      onRescan = if (isSearchActive) null else onRescan,
      modifier = modifier,
    )
    return
  }

  val listState = rememberLazyListState()
  val shouldLoadMore by remember(songs.size, hasMoreSongs) {
    derivedStateOf {
      val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
      hasMoreSongs && songs.isNotEmpty() && lastVisible >= songs.size - 12
    }
  }
  LaunchedEffect(shouldLoadMore, songs.size) {
    if (shouldLoadMore) {
      onLoadMore()
    }
  }

  val displayedCount = if (isSearchActive || hasMoreSongs && songs.size > totalSongCount) {
    songs.size
  } else if (!isSearchActive && totalSongCount > 0) {
    totalSongCount
  } else {
    songs.size
  }

  LazyColumn(
    state = listState,
    modifier = modifier.fillMaxSize().testTag("songs_list"),
    contentPadding = PaddingValues(top = 4.dp, bottom = bottomContentPadding + 16.dp),
  ) {
    item(key = "songs_header", contentType = "header") {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = formatTrackCount(displayedCount),
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FilledTonalButton(
          onClick = onShuffleAll,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.height(40.dp).testTag("shuffle_all_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Shuffle,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(text = stringResource(R.string.shuffle_all))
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

    if (isLoadingMore || hasMoreSongs) {
      item(key = "songs_loading_footer", contentType = "footer") {
        Box(
          modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
          contentAlignment = Alignment.Center,
        ) {
          CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
        }
      }
    }
  }
}

@Composable
fun EmptyLibraryState(
  isSearchActive: Boolean,
  title: String,
  subtitle: String,
  onRescan: (() -> Unit)?,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  Box(
    modifier = modifier.fillMaxSize().padding(32.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Icon(
        imageVector = if (isSearchActive) Icons.Rounded.SearchOff else Icons.Rounded.MusicNote,
        contentDescription = null,
        tint = colors.onSurfaceVariant.copy(alpha = 0.6f),
        modifier = Modifier.size(56.dp),
      )
      Spacer(modifier = Modifier.height(16.dp))
      Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        color = colors.onSurface,
        textAlign = TextAlign.Center,
      )
      Spacer(modifier = Modifier.height(8.dp))
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = colors.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
      if (onRescan != null) {
        Spacer(modifier = Modifier.height(20.dp))
        Button(
          onClick = onRescan,
          modifier = Modifier.height(48.dp).testTag("empty_rescan_button"),
          shape = RoundedCornerShape(12.dp),
        ) {
          Text(stringResource(R.string.rescan_library))
        }
      }
    }
  }
}
