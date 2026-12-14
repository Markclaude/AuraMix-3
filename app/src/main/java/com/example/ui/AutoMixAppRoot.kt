package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.components.AddToPlaylistDialog
import com.example.ui.components.EditTagsDialog
import com.example.ui.components.MiniPlayerBar
import com.example.ui.components.QueueBottomSheet
import com.example.ui.components.formatCount
import com.example.ui.screens.AlbumsScreen
import com.example.ui.screens.ArtistsScreen
import com.example.ui.screens.ExploreGenresMoodsScreen
import com.example.ui.screens.NowPlayingScreen
import com.example.ui.screens.PermissionScreen
import com.example.ui.screens.PlaylistsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SongsScreen
import com.example.ui.screens.TransitionDebugScreen

private data class NavDestination(
  val tab: LibraryTab,
  val labelRes: Int,
  val icon: ImageVector,
  val testTag: String,
)

private val Destinations =
  listOf(
    NavDestination(LibraryTab.SONGS, R.string.tab_songs, Icons.Rounded.MusicNote, "nav_songs"),
    NavDestination(LibraryTab.ARTISTS, R.string.tab_artists, Icons.Rounded.Person, "nav_artists"),
    NavDestination(LibraryTab.ALBUMS, R.string.tab_albums, Icons.Rounded.Album, "nav_albums"),
    NavDestination(LibraryTab.EXPLORE, R.string.tab_vibes, Icons.Rounded.Category, "nav_vibes"),
    NavDestination(
      LibraryTab.PLAYLISTS,
      R.string.tab_playlists,
      Icons.AutoMirrored.Rounded.QueueMusic,
      "nav_playlists",
    ),
  )

@Composable
fun AutoMixAppRoot(
  viewModel: MainViewModel,
  showSettingsFallback: Boolean,
  onRequestAudioPermission: () -> Unit,
  onOpenAppSettings: () -> Unit,
) {
  val hasPermission by viewModel.hasAudioPermission.collectAsStateWithLifecycle()

  if (!hasPermission) {
    Scaffold(contentWindowInsets = WindowInsets.safeDrawing) { innerPadding ->
      PermissionScreen(
        showSettingsFallback = showSettingsFallback,
        onRequestPermission = onRequestAudioPermission,
        onOpenSettings = onOpenAppSettings,
        modifier = Modifier.padding(innerPadding),
      )
    }
    return
  }

  val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
  val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
  val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
  val scanMessage by viewModel.scanMessage.collectAsStateWithLifecycle()
  val totalSongCount by viewModel.totalSongCount.collectAsStateWithLifecycle()

  val songs by viewModel.songs.collectAsStateWithLifecycle()
  val hasMoreSongs by viewModel.hasMoreSongs.collectAsStateWithLifecycle()
  val isLoadingMoreSongs by viewModel.isLoadingMoreSongs.collectAsStateWithLifecycle()
  val allSongsForPicker by viewModel.allSongsForPicker.collectAsStateWithLifecycle()
  val artists by viewModel.artists.collectAsStateWithLifecycle()
  val albums by viewModel.albums.collectAsStateWithLifecycle()
  val playlists by viewModel.playlists.collectAsStateWithLifecycle()

  val selectedArtist by viewModel.selectedArtist.collectAsStateWithLifecycle()
  val artistSongs by viewModel.artistSongs.collectAsStateWithLifecycle()

  val selectedAlbum by viewModel.selectedAlbum.collectAsStateWithLifecycle()
  val albumSongs by viewModel.albumSongs.collectAsStateWithLifecycle()

  val selectedPlaylist by viewModel.selectedPlaylist.collectAsStateWithLifecycle()
  val playlistSongs by viewModel.playlistSongs.collectAsStateWithLifecycle()
  val playlistSongIds by viewModel.playlistSongIds.collectAsStateWithLifecycle()
  val songTagsById by viewModel.songTagsById.collectAsStateWithLifecycle()
  val moodSummaries by viewModel.moodSummaries.collectAsStateWithLifecycle()
  val genreSummaries by viewModel.genreSummaries.collectAsStateWithLifecycle()
  val selectedAutoPlaylist by viewModel.selectedAutoPlaylist.collectAsStateWithLifecycle()
  val autoPlaylistSongs by viewModel.autoPlaylistSongs.collectAsStateWithLifecycle()
  val selectedExploreBucket by viewModel.selectedExploreBucket.collectAsStateWithLifecycle()
  val exploreBucketSongs by viewModel.exploreBucketSongs.collectAsStateWithLifecycle()

  val pendingAddSong by viewModel.songPendingAddToPlaylist.collectAsStateWithLifecycle()
  val pendingEditTagsSong by viewModel.songPendingEditTags.collectAsStateWithLifecycle()
  val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
  val mixSettings by viewModel.mixSettings.collectAsStateWithLifecycle()
  val crossfadeStatus by viewModel.crossfadeStatus.collectAsStateWithLifecycle()
  val analyzedSongCount by viewModel.analyzedSongCount.collectAsStateWithLifecycle()
  val instrumentTaggedCount by viewModel.instrumentTaggedCount.collectAsStateWithLifecycle()
  val avgAnalysisDurationMs by viewModel.avgAnalysisDurationMs.collectAsStateWithLifecycle()
  val activeAccentStyle by viewModel.activeAccentStyle.collectAsStateWithLifecycle()
  val isAnalysisRunning by viewModel.isAnalysisRunning.collectAsStateWithLifecycle()
  val currentAnalyzingTitle by viewModel.currentAnalyzingTitle.collectAsStateWithLifecycle()
  val isPlaybackActive by viewModel.isPlaybackActive.collectAsStateWithLifecycle()
  val analysisPausedReason by viewModel.analysisPausedReason.collectAsStateWithLifecycle()
  val recentTransitions by viewModel.recentTransitions.collectAsStateWithLifecycle()

  var isPlayerExpanded by remember { mutableStateOf(false) }
  var isQueueVisible by remember { mutableStateOf(false) }
  var isSettingsVisible by remember { mutableStateOf(false) }
  var isDebugVisible by remember { mutableStateOf(false) }
  val snackbarHostState = remember { SnackbarHostState() }

  LaunchedEffect(scanMessage) {
    val msg = scanMessage
    if (msg != null) {
      snackbarHostState.showSnackbar(msg)
      viewModel.clearScanMessage()
    }
  }

  LaunchedEffect(crossfadeStatus.lastErrorMessage) {
    val err = crossfadeStatus.lastErrorMessage
    if (err != null) {
      snackbarHostState.showSnackbar(err)
      viewModel.clearPlaybackError()
    }
  }

  val currentTrackId = playbackState.currentTrack?.songId
  val hasMiniPlayer = playbackState.currentTrack != null
  val miniPlayerReservedPadding = if (hasMiniPlayer) 76.dp else 0.dp

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useNavigationRail = maxWidth >= 600.dp

    Scaffold(
      snackbarHost = { SnackbarHost(snackbarHostState) },
      containerColor = MaterialTheme.colorScheme.background,
      contentWindowInsets = WindowInsets(0, 0, 0, 0),
      bottomBar = {
        if (!useNavigationRail) {
          Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
            if (hasMiniPlayer) {
              MiniPlayerBar(
                state = playbackState,
                crossfadeStatus = crossfadeStatus,
                onExpand = { isPlayerExpanded = true },
                onTogglePlayPause = viewModel::togglePlayPause,
                onSkipNext = viewModel::skipToNext,
              )
            }
            androidx.compose.material3.HorizontalDivider(
              thickness = 0.75.dp,
              color = MaterialTheme.colorScheme.outlineVariant,
            )
            NavigationBar(
              containerColor = MaterialTheme.colorScheme.background,
              windowInsets = WindowInsets(0, 0, 0, 0),
            ) {
              Destinations.forEach { dest ->
                NavigationBarItem(
                  selected = selectedTab == dest.tab,
                  onClick = { viewModel.selectTab(dest.tab) },
                  icon = {
                    Icon(
                      imageVector = dest.icon,
                      contentDescription = stringResource(dest.labelRes),
                    )
                  },
                  label = { Text(stringResource(dest.labelRes)) },
                  modifier = Modifier.testTag(dest.testTag),
                )
              }
            }
          }
        }
      },
    ) { innerPadding ->
      Row(
        modifier =
          Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .statusBarsPadding(),
      ) {
        if (useNavigationRail) {
          NavigationRail(
            modifier = Modifier.fillMaxHeight().navigationBarsPadding(),
            containerColor = MaterialTheme.colorScheme.background,
          ) {
            Spacer(modifier = Modifier.height(12.dp))
            Destinations.forEach { dest ->
              NavigationRailItem(
                selected = selectedTab == dest.tab,
                onClick = { viewModel.selectTab(dest.tab) },
                icon = {
                  Icon(
                    imageVector = dest.icon,
                    contentDescription = stringResource(dest.labelRes),
                  )
                },
                label = { Text(stringResource(dest.labelRes)) },
                modifier = Modifier.testTag(dest.testTag),
              )
            }
          }
        }

        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
          Column(modifier = Modifier.fillMaxSize()) {
            LibraryTopBar(
              totalSongCount = totalSongCount,
              analyzedSongCount = analyzedSongCount,
              isAnalysisRunning = isAnalysisRunning,
              isPlaybackActive = isPlaybackActive,
              pausedReason = analysisPausedReason,
              analyzeOnlyWhileCharging = mixSettings.analyzeOnlyWhileCharging,
              searchQuery = searchQuery,
              isScanning = isScanning,
              onSearchChange = viewModel::updateSearchQuery,
              onRescan = { viewModel.rescanLibrary(silentIfUnchanged = false) },
              onOpenSettings = { isSettingsVisible = true },
            )

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
              val isSearchActive = searchQuery.isNotBlank()
              when (selectedTab) {
                LibraryTab.SONGS ->
                  SongsScreen(
                    songs = songs,
                    totalSongCount = totalSongCount,
                    hasMoreSongs = hasMoreSongs,
                    isLoadingMore = isLoadingMoreSongs,
                    songTagsById = songTagsById,
                    currentTrackId = currentTrackId,
                    isPlaying = playbackState.isPlaying,
                    isSearchActive = isSearchActive,
                    onLoadMore = viewModel::loadMoreSongs,
                    onSongClick = viewModel::playPagedSong,
                    onShuffleAll = viewModel::shuffleAllMatchingSongs,
                    onRescan = { viewModel.rescanLibrary(silentIfUnchanged = false) },
                    onPlayNext = viewModel::addToQueueNext,
                    onAddToQueue = viewModel::addToQueueEnd,
                    onAddToPlaylist = viewModel::requestAddToPlaylist,
                    onEditTags = viewModel::requestEditTags,
                    bottomContentPadding = miniPlayerReservedPadding,
                  )
                LibraryTab.ARTISTS ->
                  ArtistsScreen(
                    artists = artists,
                    selectedArtist = selectedArtist,
                    artistSongs = artistSongs,
                    songTagsById = songTagsById,
                    currentTrackId = currentTrackId,
                    isPlaying = playbackState.isPlaying,
                    isSearchActive = isSearchActive,
                    onArtistClick = viewModel::openArtist,
                    onCloseArtist = viewModel::closeArtist,
                    onPlayArtistSongs = viewModel::playSongs,
                    onPlayNext = viewModel::addToQueueNext,
                    onAddToQueue = viewModel::addToQueueEnd,
                    onAddToPlaylist = viewModel::requestAddToPlaylist,
                    onEditTags = viewModel::requestEditTags,
                    bottomContentPadding = miniPlayerReservedPadding,
                  )
                LibraryTab.ALBUMS ->
                  AlbumsScreen(
                    albums = albums,
                    selectedAlbum = selectedAlbum,
                    albumSongs = albumSongs,
                    songTagsById = songTagsById,
                    currentTrackId = currentTrackId,
                    isPlaying = playbackState.isPlaying,
                    isSearchActive = isSearchActive,
                    onAlbumClick = viewModel::openAlbum,
                    onCloseAlbum = viewModel::closeAlbum,
                    onPlayAlbumSongs = viewModel::playSongs,
                    onPlayNext = viewModel::addToQueueNext,
                    onAddToQueue = viewModel::addToQueueEnd,
                    onAddToPlaylist = viewModel::requestAddToPlaylist,
                    onEditTags = viewModel::requestEditTags,
                    bottomContentPadding = miniPlayerReservedPadding,
                  )
                LibraryTab.EXPLORE ->
                  ExploreGenresMoodsScreen(
                    moodSummaries = moodSummaries,
                    genreSummaries = genreSummaries,
                    selectedBucket = selectedExploreBucket,
                    bucketSongs = exploreBucketSongs,
                    songTagsById = songTagsById,
                    currentTrackId = currentTrackId,
                    isPlaying = playbackState.isPlaying,
                    isSearchActive = isSearchActive,
                    onSelectBucket = viewModel::openExploreBucket,
                    onCloseBucket = viewModel::closeExploreBucket,
                    onPlayBucketSongs = viewModel::playSongs,
                    onPlayNext = viewModel::addToQueueNext,
                    onAddToQueue = viewModel::addToQueueEnd,
                    onAddToPlaylist = viewModel::requestAddToPlaylist,
                    onEditTags = viewModel::requestEditTags,
                    bottomContentPadding = miniPlayerReservedPadding,
                  )
                LibraryTab.PLAYLISTS ->
                  PlaylistsScreen(
                    playlists = playlists,
                    selectedPlaylist = selectedPlaylist,
                    playlistSongs = playlistSongs,
                    existingPlaylistSongIds = playlistSongIds,
                    moodSummaries = moodSummaries,
                    genreSummaries = genreSummaries,
                    selectedAutoPlaylist = selectedAutoPlaylist,
                    autoPlaylistSongs = autoPlaylistSongs,
                    songTagsById = songTagsById,
                    allSongs = allSongsForPicker,
                    currentTrackId = currentTrackId,
                    isPlaying = playbackState.isPlaying,
                    isSearchActive = isSearchActive,
                    onPlaylistClick = viewModel::openPlaylist,
                    onClosePlaylist = viewModel::closePlaylist,
                    onOpenAutoPlaylist = viewModel::openAutoPlaylist,
                    onCloseAutoPlaylist = viewModel::closeAutoPlaylist,
                    onCreatePlaylist = { name -> viewModel.createPlaylist(name) },
                    onRenamePlaylist = viewModel::renamePlaylist,
                    onDeletePlaylist = viewModel::deletePlaylist,
                    onAddSongsToPlaylist = viewModel::addSongsToPlaylist,
                    onRemoveSongFromPlaylist = viewModel::removeSongFromPlaylist,
                    onPlayPlaylistSongs = viewModel::playSongs,
                    onPlayNext = viewModel::addToQueueNext,
                    onAddToQueue = viewModel::addToQueueEnd,
                    onAddToOtherPlaylist = viewModel::requestAddToPlaylist,
                    onEditTags = viewModel::requestEditTags,
                    onOpenAddSongsPicker = viewModel::loadPickerSongs,
                    bottomContentPadding = miniPlayerReservedPadding,
                  )
              }
            }
          }

          if (useNavigationRail && hasMiniPlayer) {
            MiniPlayerBar(
              state = playbackState,
              crossfadeStatus = crossfadeStatus,
              onExpand = { isPlayerExpanded = true },
              onTogglePlayPause = viewModel::togglePlayPause,
              onSkipNext = viewModel::skipToNext,
              modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding(),
            )
          }
        }
      }
    }

    AnimatedVisibility(
      visible = isSettingsVisible,
      enter = slideInVertically(initialOffsetY = { it }),
      exit = slideOutVertically(targetOffsetY = { it }),
    ) {
      SettingsScreen(
        settings = mixSettings,
        analyzedCount = analyzedSongCount,
        instrumentTaggedCount = instrumentTaggedCount,
        avgAnalysisDurationMs = avgAnalysisDurationMs,
        totalCount = totalSongCount,
        isAnalysisRunning = isAnalysisRunning,
        isPlaybackActive = isPlaybackActive,
        currentAnalyzingTitle = currentAnalyzingTitle,
        pausedReason = analysisPausedReason,
        onBack = { isSettingsVisible = false },
        onToggleAutoMix = viewModel::setAutoMixEnabled,
        onChangeMaxTransitionSeconds = viewModel::setMaxTransitionSeconds,
        onToggleTempoMatching = viewModel::setTempoMatchingEnabled,
        onToggleAnalyzeWhileCharging = viewModel::setAnalyzeOnlyWhileCharging,
        onToggleInstrumentTagging = viewModel::setInstrumentTaggingEnabled,
        onResumeAnalysis = viewModel::resumeBackgroundAnalysis,
        onPauseAnalysis = viewModel::pauseBackgroundAnalysis,
        onReanalyzeLibrary = viewModel::reanalyzeLibrary,
        onOpenTransitionDebug = { isDebugVisible = true },
      )
    }

    AnimatedVisibility(
      visible = isPlayerExpanded,
      enter = slideInVertically(initialOffsetY = { it }),
      exit = slideOutVertically(targetOffsetY = { it }),
    ) {
      NowPlayingScreen(
        state = playbackState,
        crossfadeStatus = crossfadeStatus,
        mixSettings = mixSettings,
        activeGenre = activeAccentStyle.first,
        activeMood = activeAccentStyle.second,
        onCollapse = { isPlayerExpanded = false },
        onOpenQueue = { isQueueVisible = true },
        onTogglePlayPause = viewModel::togglePlayPause,
        onSeekTo = viewModel::seekTo,
        onSkipPrevious = viewModel::skipToPrevious,
        onSkipNext = viewModel::skipToNext,
        onToggleShuffle = viewModel::toggleShuffle,
        onCycleRepeat = viewModel::cycleRepeatMode,
        onOpenTransitionDebug = { isDebugVisible = true },
      )
    }

    AnimatedVisibility(
      visible = isDebugVisible,
      enter = slideInVertically(initialOffsetY = { it }),
      exit = slideOutVertically(targetOffsetY = { it }),
    ) {
      TransitionDebugScreen(
        upcomingPreview = crossfadeStatus.upcomingPreview,
        recentTransitions = recentTransitions,
        onBack = { isDebugVisible = false },
        onClearHistory = viewModel::clearTransitionHistory,
      )
    }

    if (isQueueVisible) {
      QueueBottomSheet(
        queue = playbackState.queue,
        currentIndex = playbackState.currentIndex,
        isPlaying = playbackState.isPlaying,
        onDismiss = { isQueueVisible = false },
        onSelectTrack = { idx -> viewModel.skipToQueueIndex(idx) },
        onMoveTrack = { from, to -> viewModel.moveQueueItem(from, to) },
        onRemoveTrack = { idx -> viewModel.removeFromQueue(idx) },
      )
    }

    pendingAddSong?.let { song ->
      AddToPlaylistDialog(
        song = song,
        playlists = playlists,
        onDismiss = viewModel::dismissAddToPlaylist,
        onSelectPlaylist = { playlistId -> viewModel.addSongToPlaylist(playlistId, song.id) },
        onCreatePlaylistAndAdd = { name -> viewModel.createPlaylist(name, song.id) },
      )
    }

    pendingEditTagsSong?.let { song ->
      EditTagsDialog(
        song = song,
        currentTag = songTagsById[song.id],
        onDismiss = viewModel::dismissEditTags,
        onSave = { userGenre, userMood ->
          viewModel.saveUserTags(song.id, userGenre = userGenre, userMood = userMood)
        },
      )
    }
  }
}

@Composable
private fun LibraryTopBar(
  totalSongCount: Int,
  analyzedSongCount: Int,
  isAnalysisRunning: Boolean,
  isPlaybackActive: Boolean,
  pausedReason: String?,
  analyzeOnlyWhileCharging: Boolean,
  searchQuery: String,
  isScanning: Boolean,
  onSearchChange: (String) -> Unit,
  onRescan: () -> Unit,
  onOpenSettings: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme

  Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = stringResource(R.string.app_name),
        style = MaterialTheme.typography.headlineLarge,
        color = colors.onBackground,
        modifier = Modifier.weight(1f),
      )

      if (totalSongCount > 0) {
        Text(
          text = formatCount(totalSongCount),
          style = MaterialTheme.typography.labelLarge,
          color = colors.primary,
          modifier = Modifier.padding(end = 4.dp),
        )
      }

      if (isScanning) {
        CircularProgressIndicator(
          modifier = Modifier.size(22.dp).padding(2.dp),
          strokeWidth = 2.5.dp,
          color = colors.primary,
        )
        Spacer(modifier = Modifier.width(12.dp))
      } else {
        IconButton(
          onClick = onRescan,
          modifier = Modifier.size(48.dp).testTag("rescan_library_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Refresh,
            contentDescription = stringResource(R.string.rescan_library),
            tint = colors.onSurfaceVariant,
          )
        }
      }

      IconButton(
        onClick = onOpenSettings,
        modifier = Modifier.size(48.dp).testTag("open_settings_screen_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Tune,
          contentDescription = stringResource(R.string.settings_title),
          tint = colors.onSurfaceVariant,
        )
      }
    }

    Spacer(modifier = Modifier.height(6.dp))

    OutlinedTextField(
      value = searchQuery,
      onValueChange = onSearchChange,
      singleLine = true,
      placeholder = {
        Text(
          text = stringResource(R.string.search_placeholder),
          style = MaterialTheme.typography.bodyMedium,
        )
      },
      leadingIcon = {
        Icon(
          imageVector = Icons.Rounded.Search,
          contentDescription = null,
          tint = colors.onSurfaceVariant,
        )
      },
      trailingIcon = {
        if (searchQuery.isNotEmpty()) {
          IconButton(
            onClick = { onSearchChange("") },
            modifier = Modifier.size(40.dp).testTag("clear_search_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = "Clear search",
            )
          }
        }
      },
      shape = RoundedCornerShape(14.dp),
      colors =
        OutlinedTextFieldDefaults.colors(
          focusedContainerColor = colors.surfaceContainer,
          unfocusedContainerColor = colors.surfaceContainerLow,
          focusedBorderColor = colors.primary,
          unfocusedBorderColor = colors.outlineVariant,
        ),
      modifier = Modifier.fillMaxWidth().testTag("library_search_input"),
    )

    if (totalSongCount > 0 && (analyzedSongCount < totalSongCount || isAnalysisRunning)) {
      Spacer(modifier = Modifier.height(8.dp))
      Surface(
        color = colors.surfaceContainerLow,
        shape = RoundedCornerShape(10.dp),
        modifier =
          Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenSettings)
            .testTag("analysis_progress_banner"),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "Analyzed ${formatCount(analyzedSongCount)} / ${formatCount(totalSongCount)}",
              style = MaterialTheme.typography.labelMedium,
              color = colors.onSurface,
            )
            val stateHint =
              when {
                isPlaybackActive -> "Paused during playback"
                !pausedReason.isNullOrBlank() -> "Paused: $pausedReason"
                isAnalysisRunning -> "Analyzing…"
                analyzeOnlyWhileCharging -> "Waiting for charger"
                else -> "Queued"
              }
            Text(
              text = stateHint,
              style = MaterialTheme.typography.labelSmall,
              color =
                when {
                  !pausedReason.isNullOrBlank() -> colors.error
                  isAnalysisRunning -> colors.secondary
                  else -> colors.onSurfaceVariant
                },
            )
          }
          Spacer(modifier = Modifier.height(5.dp))
          LinearProgressIndicator(
            progress = {
              (analyzedSongCount.toFloat() / totalSongCount.toFloat()).coerceIn(0f, 1f)
            },
            modifier = Modifier.fillMaxWidth().height(3.dp),
            color = colors.secondary,
            trackColor = colors.surfaceContainerHighest,
          )
        }
      }
    }
  }
}
