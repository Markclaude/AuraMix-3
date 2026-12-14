package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.PlaylistSummary
import com.example.data.db.SongEntity
import com.example.data.db.SongTagEntity
import com.example.data.db.TagBucketSummary
import com.example.ui.AutoPlaylistSelection
import com.example.ui.components.ArtworkThumbnail
import com.example.ui.components.SongRow
import com.example.ui.components.formatTrackCount

@Composable
fun PlaylistsScreen(
  playlists: List<PlaylistSummary>,
  selectedPlaylist: PlaylistSummary?,
  playlistSongs: List<SongEntity>,
  existingPlaylistSongIds: List<Long>,
  moodSummaries: List<TagBucketSummary>,
  genreSummaries: List<TagBucketSummary>,
  selectedAutoPlaylist: AutoPlaylistSelection?,
  autoPlaylistSongs: List<SongEntity>,
  songTagsById: Map<Long, SongTagEntity>,
  allSongs: List<SongEntity>,
  currentTrackId: Long?,
  isPlaying: Boolean,
  isSearchActive: Boolean,
  onPlaylistClick: (PlaylistSummary) -> Unit,
  onClosePlaylist: () -> Unit,
  onOpenAutoPlaylist: (AutoPlaylistSelection) -> Unit,
  onCloseAutoPlaylist: () -> Unit,
  onCreatePlaylist: (String) -> Unit,
  onRenamePlaylist: (Long, String) -> Unit,
  onDeletePlaylist: (Long) -> Unit,
  onAddSongsToPlaylist: (Long, List<Long>) -> Unit,
  onRemoveSongFromPlaylist: (Long, Long) -> Unit,
  onPlayPlaylistSongs: (List<SongEntity>, Int, Boolean) -> Unit,
  onPlayNext: (SongEntity) -> Unit,
  onAddToQueue: (SongEntity) -> Unit,
  onAddToOtherPlaylist: (SongEntity) -> Unit,
  onEditTags: (SongEntity) -> Unit,
  onOpenAddSongsPicker: () -> Unit = {},
  bottomContentPadding: Dp,
  modifier: Modifier = Modifier,
) {
  var showCreateDialog by remember { mutableStateOf(false) }
  var playlistToRename by remember { mutableStateOf<PlaylistSummary?>(null) }
  var showAddSongsPicker by remember { mutableStateOf(false) }

  if (selectedAutoPlaylist != null) {
    BackHandler { onCloseAutoPlaylist() }
    val autoTitle =
      when (selectedAutoPlaylist) {
        is AutoPlaylistSelection.Mood -> "${selectedAutoPlaylist.name} Mix"
        is AutoPlaylistSelection.Genre -> "${selectedAutoPlaylist.name} Radio"
      }
    val autoSubtitle =
      when (selectedAutoPlaylist) {
        is AutoPlaylistSelection.Mood ->
          "Auto Mood Playlist • ${formatTrackCount(autoPlaylistSongs.size)}"
        is AutoPlaylistSelection.Genre ->
          "Auto Genre Playlist • ${formatTrackCount(autoPlaylistSongs.size)}"
      }
    BucketDetailContent(
      title = autoTitle,
      subtitle = autoSubtitle,
      songs = autoPlaylistSongs,
      songTagsById = songTagsById,
      currentTrackId = currentTrackId,
      isPlaying = isPlaying,
      onBack = onCloseAutoPlaylist,
      onSongClick = { idx -> onPlayPlaylistSongs(autoPlaylistSongs, idx, false) },
      onPlayAll = { onPlayPlaylistSongs(autoPlaylistSongs, 0, false) },
      onShuffleAll = {
        if (autoPlaylistSongs.isNotEmpty()) {
          onPlayPlaylistSongs(autoPlaylistSongs, autoPlaylistSongs.indices.random(), true)
        }
      },
      onPlayNext = onPlayNext,
      onAddToQueue = onAddToQueue,
      onAddToPlaylist = onAddToOtherPlaylist,
      onEditTags = onEditTags,
      bottomContentPadding = bottomContentPadding,
      modifier = modifier,
    )
    return
  }

  if (selectedPlaylist != null) {
    BackHandler { onClosePlaylist() }
    PlaylistDetailContent(
      playlist = selectedPlaylist,
      songs = playlistSongs,
      songTagsById = songTagsById,
      currentTrackId = currentTrackId,
      isPlaying = isPlaying,
      onBack = onClosePlaylist,
      onAddSongsClick = {
        onOpenAddSongsPicker()
        showAddSongsPicker = true
      },
      onSongClick = { idx -> onPlayPlaylistSongs(playlistSongs, idx, false) },
      onPlayAll = { onPlayPlaylistSongs(playlistSongs, 0, false) },
      onShuffleAll = {
        if (playlistSongs.isNotEmpty()) {
          onPlayPlaylistSongs(playlistSongs, playlistSongs.indices.random(), true)
        }
      },
      onPlayNext = onPlayNext,
      onAddToQueue = onAddToQueue,
      onAddToOtherPlaylist = onAddToOtherPlaylist,
      onEditTags = onEditTags,
      onRemoveFromPlaylist = { song ->
        onRemoveSongFromPlaylist(selectedPlaylist.playlistId, song.id)
      },
      bottomContentPadding = bottomContentPadding,
      modifier = modifier,
    )

    if (showAddSongsPicker) {
      AddSongsToPlaylistDialog(
        playlistName = selectedPlaylist.name,
        allSongs = allSongs,
        alreadyInPlaylist = existingPlaylistSongIds.toSet(),
        onDismiss = { showAddSongsPicker = false },
        onConfirm = { pickedIds ->
          onAddSongsToPlaylist(selectedPlaylist.playlistId, pickedIds)
          showAddSongsPicker = false
        },
      )
    }
    return
  }

  val autoEntries: List<Pair<AutoPlaylistSelection, TagBucketSummary>> =
    remember(moodSummaries, genreSummaries) {
      val moods = moodSummaries.map { AutoPlaylistSelection.Mood(it.name) to it }
      val genres = genreSummaries.take(8).map { AutoPlaylistSelection.Genre(it.name) to it }
      moods + genres
    }

  Column(modifier = modifier.fillMaxSize()) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = if (playlists.size == 1) "1 playlist" else "${playlists.size} playlists",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Button(
        onClick = { showCreateDialog = true },
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.height(44.dp).testTag("create_playlist_button"),
      ) {
        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(stringResource(R.string.new_playlist))
      }
    }

    if (playlists.isEmpty() && autoEntries.isEmpty()) {
      EmptyLibraryState(
        isSearchActive = isSearchActive,
        title =
          if (isSearchActive) stringResource(R.string.empty_search_title)
          else "No playlists yet",
        subtitle =
          if (isSearchActive) stringResource(R.string.empty_search_subtitle)
          else "Create a playlist or let background tagging build mood & genre mixes automatically.",
        onRescan = null,
        modifier = Modifier.weight(1f),
      )
    } else {
      LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("playlists_list"),
        contentPadding = PaddingValues(bottom = bottomContentPadding + 16.dp),
      ) {
        if (autoEntries.isNotEmpty()) {
          item(key = "auto_playlists_section", contentType = "auto_playlists_carousel") {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = Icons.Rounded.AutoAwesome,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.secondary,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = "Auto Playlists (Mood & Genre)",
                  style = MaterialTheme.typography.titleSmall,
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
              Spacer(modifier = Modifier.height(6.dp))
              LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                items(
                  items = autoEntries,
                  key = { (sel, _) ->
                    when (sel) {
                      is AutoPlaylistSelection.Mood -> "auto_mood_${sel.name}"
                      is AutoPlaylistSelection.Genre -> "auto_genre_${sel.name}"
                    }
                  },
                ) { (selection, bucket) ->
                  val isMood = selection is AutoPlaylistSelection.Mood
                  val colors = MaterialTheme.colorScheme
                  val cardColor =
                    if (isMood) moodCardVisuals(bucket.name).first
                    else colors.surfaceContainerHigh
                  Surface(
                    color = cardColor,
                    shape = RoundedCornerShape(14.dp),
                    modifier =
                      Modifier
                        .width(152.dp)
                        .clickable { onOpenAutoPlaylist(selection) }
                        .testTag("auto_playlist_${bucket.name}"),
                  ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                      Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                      ) {
                        Surface(
                          color = colors.surface.copy(alpha = 0.7f),
                          shape = RoundedCornerShape(6.dp),
                        ) {
                          Text(
                            text = if (isMood) "MOOD" else "GENRE",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                          )
                        }
                        ArtworkThumbnail(
                          artUri = bucket.coverArtUri,
                          contentDescription = bucket.name,
                          fallbackIcon = Icons.Rounded.MusicNote,
                          modifier = Modifier.size(32.dp),
                        )
                      }
                      Spacer(modifier = Modifier.height(10.dp))
                      Text(
                        text = if (isMood) "${bucket.name} Mix" else bucket.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                      Text(
                        text = formatTrackCount(bucket.songCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                      )
                    }
                  }
                }
              }
            }
          }
        }

        if (playlists.isNotEmpty()) {
          item(key = "user_playlists_header") {
            Text(
              text = "Your Playlists",
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
          }
        } else {
          item(key = "user_playlists_empty_hint") {
            Text(
              text = "Tap \"New playlist\" above to save custom track sets.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
          }
        }
        items(
          items = playlists,
          key = { it.playlistId },
          contentType = { "playlist_row" },
        ) { playlist ->
          var menuExpanded by remember { mutableStateOf(false) }

          Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(14.dp),
            modifier =
              Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp)
                .clickable { onPlaylistClick(playlist) }
                .testTag("playlist_row_${playlist.playlistId}"),
          ) {
            Row(
              modifier = Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              ArtworkThumbnail(
                artUri = playlist.coverArtUri,
                contentDescription = playlist.name,
                fallbackIcon = Icons.AutoMirrored.Rounded.QueueMusic,
                modifier = Modifier.size(52.dp),
              )
              Spacer(modifier = Modifier.width(14.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = playlist.name,
                  style = MaterialTheme.typography.titleMedium,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = formatTrackCount(playlist.songCount),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Box {
                IconButton(
                  onClick = { menuExpanded = true },
                  modifier = Modifier.size(48.dp),
                ) {
                  Icon(Icons.Rounded.MoreVert, contentDescription = "Options for ${playlist.name}")
                }
                DropdownMenu(
                  expanded = menuExpanded,
                  onDismissRequest = { menuExpanded = false },
                ) {
                  DropdownMenuItem(
                    text = { Text(stringResource(R.string.rename)) },
                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                    onClick = {
                      menuExpanded = false
                      playlistToRename = playlist
                    },
                  )
                  DropdownMenuItem(
                    text = { Text(stringResource(R.string.delete)) },
                    leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                    onClick = {
                      menuExpanded = false
                      onDeletePlaylist(playlist.playlistId)
                    },
                  )
                }
              }
            }
          }
        }
      }
    }
  }

  if (showCreateDialog) {
    PlaylistNameDialog(
      title = stringResource(R.string.create_playlist),
      confirmLabel = stringResource(R.string.create),
      initialValue = "",
      onDismiss = { showCreateDialog = false },
      onConfirm = { name ->
        onCreatePlaylist(name)
        showCreateDialog = false
      },
    )
  }

  playlistToRename?.let { target ->
    PlaylistNameDialog(
      title = "Rename playlist",
      confirmLabel = stringResource(R.string.save),
      initialValue = target.name,
      onDismiss = { playlistToRename = null },
      onConfirm = { newName ->
        onRenamePlaylist(target.playlistId, newName)
        playlistToRename = null
      },
    )
  }
}

@Composable
private fun PlaylistDetailContent(
  playlist: PlaylistSummary,
  songs: List<SongEntity>,
  songTagsById: Map<Long, SongTagEntity>,
  currentTrackId: Long?,
  isPlaying: Boolean,
  onBack: () -> Unit,
  onAddSongsClick: () -> Unit,
  onSongClick: (Int) -> Unit,
  onPlayAll: () -> Unit,
  onShuffleAll: () -> Unit,
  onPlayNext: (SongEntity) -> Unit,
  onAddToQueue: (SongEntity) -> Unit,
  onAddToOtherPlaylist: (SongEntity) -> Unit,
  onEditTags: (SongEntity) -> Unit,
  onRemoveFromPlaylist: (SongEntity) -> Unit,
  bottomContentPadding: Dp,
  modifier: Modifier = Modifier,
) {
  LazyColumn(
    modifier = modifier.fillMaxSize().testTag("playlist_detail_list"),
    contentPadding = PaddingValues(bottom = bottomContentPadding + 16.dp),
  ) {
    item(key = "playlist_header") {
      Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(
            onClick = onBack,
            modifier = Modifier.size(48.dp).testTag("playlist_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = "Back to playlists",
            )
          }
          Spacer(modifier = Modifier.width(8.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = playlist.name,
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
          OutlinedButton(
            onClick = onAddSongsClick,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.height(44.dp).testTag("playlist_add_songs_button"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null)
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.add_songs))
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

    if (songs.isEmpty()) {
      item(key = "playlist_empty") {
        Box(
          modifier = Modifier.fillMaxWidth().padding(32.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = "This playlist is empty. Tap \"Add songs\" above to pick tracks.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    } else {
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
          onAddToPlaylist = { onAddToOtherPlaylist(song) },
          songTag = songTagsById[song.id],
          onEditTags = { onEditTags(song) },
          onRemoveFromPlaylist = { onRemoveFromPlaylist(song) },
        )
      }
    }
  }
}

@Composable
fun PlaylistNameDialog(
  title: String,
  confirmLabel: String,
  initialValue: String,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var name by remember { mutableStateOf(initialValue) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
      OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        singleLine = true,
        label = { Text(stringResource(R.string.playlist_name_hint)) },
        modifier = Modifier.fillMaxWidth().testTag("playlist_name_input"),
      )
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(name) },
        enabled = name.trim().isNotEmpty(),
        modifier = Modifier.testTag("playlist_dialog_confirm"),
      ) {
        Text(confirmLabel)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
    },
  )
}

@Composable
fun AddSongsToPlaylistDialog(
  playlistName: String,
  allSongs: List<SongEntity>,
  alreadyInPlaylist: Set<Long>,
  onDismiss: () -> Unit,
  onConfirm: (List<Long>) -> Unit,
) {
  var filter by remember { mutableStateOf("") }
  val selectedIds = remember { mutableStateListOf<Long>() }
  val filtered =
    remember(allSongs, filter, alreadyInPlaylist) {
      val q = filter.trim()
      allSongs.filter { song ->
        !alreadyInPlaylist.contains(song.id) &&
          (q.isEmpty() ||
            song.title.contains(q, ignoreCase = true) ||
            song.artist.contains(q, ignoreCase = true))
      }
    }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Add to $playlistName") },
    text = {
      Column(modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
          value = filter,
          onValueChange = { filter = it },
          singleLine = true,
          placeholder = { Text("Filter tracks…") },
          modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(8.dp))
        LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
          items(filtered, key = { it.id }) { song ->
            val checked = selectedIds.contains(song.id)
            Row(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .clickable {
                    if (checked) selectedIds.remove(song.id) else selectedIds.add(song.id)
                  }
                  .padding(vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Checkbox(
                checked = checked,
                onCheckedChange = { isChecked ->
                  if (isChecked) {
                    if (!selectedIds.contains(song.id)) selectedIds.add(song.id)
                  } else {
                    selectedIds.remove(song.id)
                  }
                },
              )
              Spacer(modifier = Modifier.width(8.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = song.title,
                  style = MaterialTheme.typography.bodyLarge,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = song.artist,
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
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(selectedIds.toList()) },
        enabled = selectedIds.isNotEmpty(),
      ) {
        Text("Add (${selectedIds.size})")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
    },
  )
}
