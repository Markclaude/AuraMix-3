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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.SongEntity
import com.example.data.db.SongTagEntity
import com.example.data.db.TagBucketSummary
import com.example.ui.AutoPlaylistSelection
import com.example.ui.components.ArtworkThumbnail
import com.example.ui.components.SongRow
import com.example.ui.components.formatTrackCount

private enum class VibesBrowseMode {
  MOODS,
  GENRES,
}

@Composable
fun ExploreGenresMoodsScreen(
  moodSummaries: List<TagBucketSummary>,
  genreSummaries: List<TagBucketSummary>,
  selectedBucket: AutoPlaylistSelection?,
  bucketSongs: List<SongEntity>,
  songTagsById: Map<Long, SongTagEntity>,
  currentTrackId: Long?,
  isPlaying: Boolean,
  isSearchActive: Boolean,
  onSelectBucket: (AutoPlaylistSelection) -> Unit,
  onCloseBucket: () -> Unit,
  onPlayBucketSongs: (List<SongEntity>, Int, Boolean) -> Unit,
  onPlayNext: (SongEntity) -> Unit,
  onAddToQueue: (SongEntity) -> Unit,
  onAddToPlaylist: (SongEntity) -> Unit,
  onEditTags: (SongEntity) -> Unit,
  bottomContentPadding: Dp,
  modifier: Modifier = Modifier,
) {
  if (selectedBucket != null) {
    BackHandler { onCloseBucket() }
    val title =
      when (selectedBucket) {
        is AutoPlaylistSelection.Mood -> selectedBucket.name
        is AutoPlaylistSelection.Genre -> selectedBucket.name
      }
    val subtitle =
      when (selectedBucket) {
        is AutoPlaylistSelection.Mood -> "Mood Mix • ${formatTrackCount(bucketSongs.size)}"
        is AutoPlaylistSelection.Genre -> "Genre • ${formatTrackCount(bucketSongs.size)}"
      }

    BucketDetailContent(
      title = title,
      subtitle = subtitle,
      songs = bucketSongs,
      songTagsById = songTagsById,
      currentTrackId = currentTrackId,
      isPlaying = isPlaying,
      onBack = onCloseBucket,
      onSongClick = { idx -> onPlayBucketSongs(bucketSongs, idx, false) },
      onPlayAll = { onPlayBucketSongs(bucketSongs, 0, false) },
      onShuffleAll = {
        if (bucketSongs.isNotEmpty()) {
          onPlayBucketSongs(bucketSongs, bucketSongs.indices.random(), true)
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

  var mode by remember { mutableStateOf(VibesBrowseMode.MOODS) }

  Column(modifier = modifier.fillMaxSize()) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FilterChip(
        selected = mode == VibesBrowseMode.MOODS,
        onClick = { mode = VibesBrowseMode.MOODS },
        label = { Text("Moods (${moodSummaries.size})") },
        modifier = Modifier.testTag("browse_moods_chip"),
      )
      FilterChip(
        selected = mode == VibesBrowseMode.GENRES,
        onClick = { mode = VibesBrowseMode.GENRES },
        label = { Text("Genres (${genreSummaries.size})") },
        modifier = Modifier.testTag("browse_genres_chip"),
      )
    }

    when (mode) {
      VibesBrowseMode.MOODS -> {
        if (moodSummaries.isEmpty()) {
          EmptyLibraryState(
            isSearchActive = isSearchActive,
            title =
              if (isSearchActive) stringResource(R.string.empty_search_title)
              else "Moods categorizing…",
            subtitle =
              if (isSearchActive) stringResource(R.string.empty_search_subtitle)
              else "Songs are tagged automatically during idle analysis. Tagged moods like Chill, Energetic, Late Night, and Workout appear here.",
            onRescan = null,
            modifier = Modifier.weight(1f),
          )
        } else {
          LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 156.dp),
            modifier = Modifier.fillMaxSize().testTag("moods_grid"),
            contentPadding =
              PaddingValues(
                start = 14.dp,
                end = 14.dp,
                top = 6.dp,
                bottom = bottomContentPadding + 16.dp,
              ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            items(
              items = moodSummaries,
              key = { it.name },
              contentType = { "mood_card" },
            ) { mood ->
              val (bgColor, tintColor, icon) = moodCardVisuals(mood.name)
              Surface(
                color = bgColor,
                shape = RoundedCornerShape(16.dp),
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .clickable { onSelectBucket(AutoPlaylistSelection.Mood(mood.name)) }
                    .testTag("mood_card_${mood.name}"),
              ) {
                Column(modifier = Modifier.padding(14.dp)) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Icon(
                      imageVector = icon,
                      contentDescription = null,
                      tint = tintColor,
                      modifier = Modifier.size(28.dp),
                    )
                    ArtworkThumbnail(
                      artUri = mood.coverArtUri,
                      contentDescription = mood.name,
                      modifier = Modifier.size(38.dp),
                    )
                  }
                  Spacer(modifier = Modifier.height(12.dp))
                  Text(
                    text = mood.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = formatTrackCount(mood.songCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }
      }

      VibesBrowseMode.GENRES -> {
        if (genreSummaries.isEmpty()) {
          EmptyLibraryState(
            isSearchActive = isSearchActive,
            title =
              if (isSearchActive) stringResource(R.string.empty_search_title)
              else "Genres categorizing…",
            subtitle =
              if (isSearchActive) stringResource(R.string.empty_search_subtitle)
              else "Genres appear automatically from file tags and background audio features, or you can edit any track manually.",
            onRescan = null,
            modifier = Modifier.weight(1f),
          )
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("genres_list"),
            contentPadding = PaddingValues(top = 4.dp, bottom = bottomContentPadding + 16.dp),
          ) {
            items(
              items = genreSummaries,
              key = { it.name },
              contentType = { "genre_row" },
            ) { genre ->
              Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(14.dp),
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .clickable { onSelectBucket(AutoPlaylistSelection.Genre(genre.name)) }
                    .testTag("genre_row_${genre.name}"),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  ArtworkThumbnail(
                    artUri = genre.coverArtUri,
                    contentDescription = genre.name,
                    fallbackIcon = Icons.Rounded.MusicNote,
                    modifier = Modifier.size(48.dp),
                  )
                  Spacer(modifier = Modifier.width(14.dp))
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = genre.name,
                      style = MaterialTheme.typography.titleMedium,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                      text = formatTrackCount(genre.songCount),
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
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
      }
    }
  }
}

@Composable
fun BucketDetailContent(
  title: String,
  subtitle: String,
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
    modifier = modifier.fillMaxSize().testTag("bucket_detail_list"),
    contentPadding = PaddingValues(bottom = bottomContentPadding + 16.dp),
  ) {
    item(key = "bucket_header") {
      Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(
            onClick = onBack,
            modifier = Modifier.size(48.dp).testTag("bucket_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = "Back",
            )
          }
          Spacer(modifier = Modifier.width(8.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = title,
              style = MaterialTheme.typography.headlineMedium,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = subtitle,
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
            modifier = Modifier.weight(1f).height(48.dp),
          ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.play_all))
          }
          FilledTonalButton(
            onClick = onShuffleAll,
            enabled = songs.isNotEmpty(),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f).height(48.dp),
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

@Composable
fun moodCardVisuals(mood: String): Triple<Color, Color, ImageVector> {
  val colors = MaterialTheme.colorScheme
  return when (mood.trim().lowercase()) {
    "workout" ->
      Triple(colors.errorContainer.copy(alpha = 0.55f), colors.error, Icons.Rounded.DirectionsRun)
    "energetic", "euphoric" ->
      Triple(colors.primaryContainer.copy(alpha = 0.6f), colors.primary, Icons.Rounded.Bolt)
    "late night", "moody", "melancholic" ->
      Triple(colors.tertiaryContainer.copy(alpha = 0.6f), colors.tertiary, Icons.Rounded.Bedtime)
    "focus" ->
      Triple(colors.secondaryContainer.copy(alpha = 0.55f), colors.secondary, Icons.Rounded.Psychology)
    "upbeat", "groovy" ->
      Triple(colors.primaryContainer.copy(alpha = 0.45f), colors.primary, Icons.Rounded.WbSunny)
    "chill" ->
      Triple(colors.secondaryContainer.copy(alpha = 0.65f), colors.secondary, Icons.Rounded.Spa)
    else ->
      Triple(colors.surfaceContainerHigh, colors.primary, Icons.Rounded.AutoAwesome)
  }
}
