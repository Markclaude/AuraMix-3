package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Person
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
import com.example.data.db.ArtistSummary
import com.example.data.db.SongEntity
import com.example.data.db.SongTagEntity
import com.example.ui.components.ArtworkThumbnail
import com.example.ui.components.SongRow
import com.example.ui.components.formatTrackCount

@Composable
fun ArtistsScreen(
  artists: List<ArtistSummary>,
  selectedArtist: ArtistSummary?,
  artistSongs: List<SongEntity>,
  songTagsById: Map<Long, SongTagEntity>,
  currentTrackId: Long?,
  isPlaying: Boolean,
  isSearchActive: Boolean,
  onArtistClick: (ArtistSummary) -> Unit,
  onCloseArtist: () -> Unit,
  onPlayArtistSongs: (List<SongEntity>, Int, Boolean) -> Unit,
  onPlayNext: (SongEntity) -> Unit,
  onAddToQueue: (SongEntity) -> Unit,
  onAddToPlaylist: (SongEntity) -> Unit,
  onEditTags: (SongEntity) -> Unit,
  bottomContentPadding: Dp,
  modifier: Modifier = Modifier,
) {
  if (selectedArtist != null) {
    BackHandler { onCloseArtist() }
    ArtistDetailContent(
      artist = selectedArtist,
      songs = artistSongs,
      songTagsById = songTagsById,
      currentTrackId = currentTrackId,
      isPlaying = isPlaying,
      onBack = onCloseArtist,
      onSongClick = { idx -> onPlayArtistSongs(artistSongs, idx, false) },
      onPlayAll = { onPlayArtistSongs(artistSongs, 0, false) },
      onShuffleAll = {
        if (artistSongs.isNotEmpty()) {
          onPlayArtistSongs(artistSongs, artistSongs.indices.random(), true)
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

  if (artists.isEmpty()) {
    EmptyLibraryState(
      isSearchActive = isSearchActive,
      title =
        if (isSearchActive) stringResource(R.string.empty_search_title)
        else "No artists yet",
      subtitle =
        if (isSearchActive) stringResource(R.string.empty_search_subtitle)
        else "Artists appear automatically once your local music is synced.",
      onRescan = null,
      modifier = modifier,
    )
    return
  }

  LazyColumn(
    modifier = modifier.fillMaxSize().testTag("artists_list"),
    contentPadding = PaddingValues(top = 6.dp, bottom = bottomContentPadding + 16.dp),
  ) {
    items(
      items = artists,
      key = { it.artist },
      contentType = { "artist_row" },
    ) { artist ->
      Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        modifier =
          Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .clickable { onArtistClick(artist) }
            .testTag("artist_row_${artist.artist}"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          ArtworkThumbnail(
            artUri = artist.coverArtUri,
            contentDescription = artist.artist,
            shape = CircleShape,
            fallbackIcon = Icons.Rounded.Person,
            modifier = Modifier.size(48.dp),
          )
          Spacer(modifier = Modifier.width(14.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = artist.artist,
              style = MaterialTheme.typography.titleMedium,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            val albumText = if (artist.albumCount == 1) "1 album" else "${artist.albumCount} albums"
            Text(
              text = "$albumText • ${formatTrackCount(artist.songCount)}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
            )
          }
          Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
private fun ArtistDetailContent(
  artist: ArtistSummary,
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
    modifier = modifier.fillMaxSize().testTag("artist_detail_list"),
    contentPadding = PaddingValues(bottom = bottomContentPadding + 16.dp),
  ) {
    item(key = "artist_header") {
      Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(
            onClick = onBack,
            modifier = Modifier.size(48.dp).testTag("artist_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = "Back to artists",
            )
          }
          Spacer(modifier = Modifier.width(8.dp))
          ArtworkThumbnail(
            artUri = artist.coverArtUri,
            contentDescription = artist.artist,
            shape = CircleShape,
            fallbackIcon = Icons.Rounded.Person,
            modifier = Modifier.size(56.dp),
          )
          Spacer(modifier = Modifier.width(14.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = artist.artist,
              style = MaterialTheme.typography.headlineMedium,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = formatTrackCount(songs.size),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          Button(
            onClick = onPlayAll,
            enabled = songs.isNotEmpty(),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f).height(48.dp).testTag("artist_play_all_button"),
          ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.play_all))
          }
          FilledTonalButton(
            onClick = onShuffleAll,
            enabled = songs.isNotEmpty(),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f).height(48.dp).testTag("artist_shuffle_button"),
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
