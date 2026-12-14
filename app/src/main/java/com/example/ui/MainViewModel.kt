package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.analysis.AnalysisPriorityStore
import com.example.data.analysis.AnalysisScheduler
import com.example.data.analysis.DeviceHealthMonitor
import com.example.data.db.AlbumSummary
import com.example.data.db.ArtistSummary
import com.example.data.db.PlaylistSummary
import com.example.data.db.SongEntity
import com.example.data.db.SongTagEntity
import com.example.data.db.TagBucketSummary
import com.example.data.db.TransitionHistoryEntity
import com.example.data.repository.MusicLibraryRepository
import com.example.data.scanner.AudioPermissions
import com.example.data.scanner.LibrarySyncWorker
import com.example.data.scanner.ScanResult
import com.example.data.settings.MixSettings
import com.example.data.settings.MixSettingsRepository
import com.example.data.settings.PlaybackSnapshotRepository
import com.example.player.CrossfadeStatus
import com.example.player.CrossfadeStatusStore
import com.example.player.PlaybackController
import com.example.player.PlaybackUiState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.launch

enum class LibraryTab {
  SONGS,
  ARTISTS,
  ALBUMS,
  EXPLORE,
  PLAYLISTS,
}

sealed interface AutoPlaylistSelection {
  data class Mood(val name: String) : AutoPlaylistSelection
  data class Genre(val name: String) : AutoPlaylistSelection
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {
  private val appContext = application.applicationContext
  private val repository = MusicLibraryRepository.getInstance(appContext)
  private val settingsRepository = MixSettingsRepository.getInstance(appContext)
  private val snapshotRepository = PlaybackSnapshotRepository.getInstance(appContext)
  private val playbackController = PlaybackController(appContext)

  val mixSettings: StateFlow<MixSettings> =
    settingsRepository.settingsFlow.stateIn(
      viewModelScope,
      SharingStarted.WhileSubscribed(5000L),
      MixSettings(),
    )

  val crossfadeStatus: StateFlow<CrossfadeStatus> = CrossfadeStatusStore.status

  private val _hasAudioPermission =
    MutableStateFlow(AudioPermissions.hasAudioPermission(appContext))
  val hasAudioPermission: StateFlow<Boolean> = _hasAudioPermission.asStateFlow()

  private val _selectedTab = MutableStateFlow(LibraryTab.SONGS)
  val selectedTab: StateFlow<LibraryTab> = _selectedTab.asStateFlow()

  private val _searchQuery = MutableStateFlow("")
  val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

  private val _isScanning = MutableStateFlow(false)
  val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

  private val _scanMessage = MutableStateFlow<String?>(null)
  val scanMessage: StateFlow<String?> = _scanMessage.asStateFlow()

  private val _selectedArtist = MutableStateFlow<ArtistSummary?>(null)
  val selectedArtist: StateFlow<ArtistSummary?> = _selectedArtist.asStateFlow()

  private val _selectedAlbum = MutableStateFlow<AlbumSummary?>(null)
  val selectedAlbum: StateFlow<AlbumSummary?> = _selectedAlbum.asStateFlow()

  private val _selectedPlaylist = MutableStateFlow<PlaylistSummary?>(null)
  val selectedPlaylist: StateFlow<PlaylistSummary?> = _selectedPlaylist.asStateFlow()

  private val _selectedAutoPlaylist = MutableStateFlow<AutoPlaylistSelection?>(null)
  val selectedAutoPlaylist: StateFlow<AutoPlaylistSelection?> = _selectedAutoPlaylist.asStateFlow()

  private val _selectedExploreBucket = MutableStateFlow<AutoPlaylistSelection?>(null)
  val selectedExploreBucket: StateFlow<AutoPlaylistSelection?> = _selectedExploreBucket.asStateFlow()

  private val _songPendingAddToPlaylist = MutableStateFlow<SongEntity?>(null)
  val songPendingAddToPlaylist: StateFlow<SongEntity?> = _songPendingAddToPlaylist.asStateFlow()

  private val _songPendingEditTags = MutableStateFlow<SongEntity?>(null)
  val songPendingEditTags: StateFlow<SongEntity?> = _songPendingEditTags.asStateFlow()

  private val _songs = MutableStateFlow<List<SongEntity>>(emptyList())
  val songs: StateFlow<List<SongEntity>> = _songs.asStateFlow()

  private val _hasMoreSongs = MutableStateFlow(false)
  val hasMoreSongs: StateFlow<Boolean> = _hasMoreSongs.asStateFlow()

  private val _isLoadingMoreSongs = MutableStateFlow(false)
  val isLoadingMoreSongs: StateFlow<Boolean> = _isLoadingMoreSongs.asStateFlow()

  private val _pickerSongs = MutableStateFlow<List<SongEntity>>(emptyList())
  val allSongsForPicker: StateFlow<List<SongEntity>> = _pickerSongs.asStateFlow()

  private var pageLoadJob: Job? = null
  private var lastLoadedQuery: String? = null
  private var didAttemptPlaybackRestore = false

  private val debouncedQuery = _searchQuery.debounce(150L).distinctUntilChanged()

  val totalSongCount: StateFlow<Int> =
    repository
      .observeSongCount()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0)

  val analyzedSongCount: StateFlow<Int> =
    repository
      .observeAnalyzedCount()
      .throttleLatest(600L)
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0)

  val instrumentTaggedCount: StateFlow<Int> =
    repository
      .observeInstrumentTaggedCount()
      .throttleLatest(600L)
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0)

  val avgAnalysisDurationMs: StateFlow<Long?> =
    repository
      .observeAverageAnalysisMs()
      .throttleLatest(1_000L)
      .transform { emit(it?.toLong()?.takeIf { ms -> ms > 0L }) }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

  val isAnalysisRunning: StateFlow<Boolean> = AnalysisPriorityStore.isWorkerRunning
  val currentAnalyzingTitle: StateFlow<String?> = AnalysisPriorityStore.currentAnalyzingTitle
  val isPlaybackActive: StateFlow<Boolean> = AnalysisPriorityStore.isPlaybackActive
  val analysisPausedReason: StateFlow<String?> = AnalysisPriorityStore.pausedReason

  val recentTransitions: StateFlow<List<TransitionHistoryEntity>> =
    repository
      .observeRecentTransitions(25)
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

  val songTagsById: StateFlow<Map<Long, SongTagEntity>> =
    repository
      .observeAllTagsMap()
      .throttleLatest(750L)
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyMap())

  val artists: StateFlow<List<ArtistSummary>> =
    debouncedQuery
      .flatMapLatest { q -> repository.observeArtists(q) }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

  val albums: StateFlow<List<AlbumSummary>> =
    debouncedQuery
      .flatMapLatest { q -> repository.observeAlbums(q) }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

  val playlists: StateFlow<List<PlaylistSummary>> =
    debouncedQuery
      .flatMapLatest { q -> repository.observePlaylists(q) }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

  val moodSummaries: StateFlow<List<TagBucketSummary>> =
    debouncedQuery
      .flatMapLatest { q -> repository.observeMoodSummaries(q) }
      .throttleLatest(700L)
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

  val genreSummaries: StateFlow<List<TagBucketSummary>> =
    debouncedQuery
      .flatMapLatest { q -> repository.observeGenreSummaries(q) }
      .throttleLatest(700L)
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

  val artistSongs: StateFlow<List<SongEntity>> =
    _selectedArtist
      .flatMapLatest { artist ->
        if (artist == null) flowOf(emptyList()) else repository.observeSongsByArtist(artist.artist)
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

  val albumSongs: StateFlow<List<SongEntity>> =
    _selectedAlbum
      .flatMapLatest { album ->
        if (album == null) flowOf(emptyList()) else repository.observeSongsByAlbum(album.albumId)
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

  val playlistSongs: StateFlow<List<SongEntity>> =
    _selectedPlaylist
      .flatMapLatest { pl ->
        if (pl == null) flowOf(emptyList()) else repository.observeSongsForPlaylist(pl.playlistId)
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

  val playlistSongIds: StateFlow<List<Long>> =
    _selectedPlaylist
      .flatMapLatest { pl ->
        if (pl == null) flowOf(emptyList()) else repository.observeSongIdsForPlaylist(pl.playlistId)
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

  val autoPlaylistSongs: StateFlow<List<SongEntity>> =
    _selectedAutoPlaylist
      .flatMapLatest { selection ->
        when (selection) {
          null -> flowOf(emptyList())
          is AutoPlaylistSelection.Mood -> repository.observeSongsByMood(selection.name)
          is AutoPlaylistSelection.Genre -> repository.observeSongsByGenre(selection.name)
        }
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

  val exploreBucketSongs: StateFlow<List<SongEntity>> =
    _selectedExploreBucket
      .flatMapLatest { selection ->
        when (selection) {
          null -> flowOf(emptyList())
          is AutoPlaylistSelection.Mood -> repository.observeSongsByMood(selection.name)
          is AutoPlaylistSelection.Genre -> repository.observeSongsByGenre(selection.name)
        }
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

  val playbackState: StateFlow<PlaybackUiState> = playbackController.uiState

  val activeAccentStyle: StateFlow<Pair<String, String>> =
    combine(playbackState, songTagsById) { state, tagsById ->
        val track = state.currentTrack
        if (track == null) {
          "" to ""
        } else {
          val tag = tagsById[track.songId]
          val genre = tag?.effectiveGenre?.ifBlank { track.genre } ?: track.genre
          val mood = tag?.effectiveMood.orEmpty()
          genre to mood
        }
      }
      .distinctUntilChanged()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), "" to "")

  init {
    playbackController.connect()
    observePagedSongs()
    if (_hasAudioPermission.value) {
      rescanLibrary(silentIfUnchanged = true)
      restorePlaybackSnapshotIfIdle()
    }
  }

  private fun observePagedSongs() {
    viewModelScope.launch {
      combine(debouncedQuery, repository.observeSongCount()) { q, count -> q to count }
        .collect { (query, _) ->
          reloadSongsFirstPage(query)
        }
    }
  }

  private suspend fun reloadSongsFirstPage(query: String) {
    pageLoadJob?.cancel()
    val queryChanged = lastLoadedQuery != query
    lastLoadedQuery = query
    val keepCount =
      if (queryChanged) SONGS_PAGE_SIZE
      else (_songs.value.size).coerceAtLeast(SONGS_PAGE_SIZE)
    val items = repository.getSongsPage(query, limit = keepCount, offset = 0)
    _songs.value = items
    _hasMoreSongs.value = items.size >= keepCount
    _isLoadingMoreSongs.value = false
  }

  fun loadMoreSongs() {
    if (_isLoadingMoreSongs.value || !_hasMoreSongs.value) return
    val currentSize = _songs.value.size
    val query = _searchQuery.value
    _isLoadingMoreSongs.value = true
    pageLoadJob =
      viewModelScope.launch {
        try {
          val nextBatch = repository.getSongsPage(query, limit = SONGS_PAGE_SIZE, offset = currentSize)
          if (nextBatch.isEmpty()) {
            _hasMoreSongs.value = false
          } else {
            val existingIds = _songs.value.mapTo(HashSet(currentSize)) { it.id }
            val uniqueNew = nextBatch.filter { existingIds.add(it.id) }
            _songs.value = _songs.value + uniqueNew
            _hasMoreSongs.value = nextBatch.size >= SONGS_PAGE_SIZE
          }
        } finally {
          _isLoadingMoreSongs.value = false
        }
      }
  }

  fun loadPickerSongs() {
    viewModelScope.launch {
      _pickerSongs.value = repository.getSongsSnapshot("")
    }
  }

  private fun restorePlaybackSnapshotIfIdle() {
    if (didAttemptPlaybackRestore) return
    didAttemptPlaybackRestore = true
    viewModelScope.launch {
      val snapshot = snapshotRepository.loadSnapshot() ?: return@launch
      val surviving = repository.getExistingSongsInOrder(snapshot.queueSongIds)
      if (surviving.isEmpty()) {
        snapshotRepository.clearSnapshot()
        return@launch
      }
      val targetId = snapshot.queueSongIds.getOrNull(snapshot.currentIndex)
      val targetWasDeleted = targetId != null && surviving.none { it.id == targetId }
      val resolvedIndex =
        if (targetId != null) {
          surviving.indexOfFirst { it.id == targetId }.takeIf { it >= 0 }
            ?: snapshot.currentIndex.coerceIn(0, surviving.lastIndex)
        } else {
          0
        }
      val resolvedPos = if (targetWasDeleted) 0L else snapshot.positionMs
      playbackController.restorePausedQueue(
        songs = surviving,
        startIndex = resolvedIndex,
        startPositionMs = resolvedPos,
        shuffle = snapshot.shuffleEnabled,
        repeatMode = snapshot.repeatMode,
      )
    }
  }

  fun refreshPermissionState() {
    val granted = AudioPermissions.hasAudioPermission(appContext)
    val wasGranted = _hasAudioPermission.value
    _hasAudioPermission.value = granted
    if (granted && !wasGranted) {
      LibrarySyncWorker.schedulePeriodic(appContext)
      rescanLibrary(silentIfUnchanged = false)
      restorePlaybackSnapshotIfIdle()
    } else if (!granted && wasGranted) {
      AnalysisScheduler.cancelRunning(appContext)
      _songs.value = emptyList()
    }
  }

  fun rescanLibrary(silentIfUnchanged: Boolean = false) {
    if (_isScanning.value || !AudioPermissions.hasAudioPermission(appContext)) return
    viewModelScope.launch {
      _isScanning.value = true
      when (val result = repository.syncLibrary()) {
        is ScanResult.Success -> {
          val hasChanges =
            result.addedCount > 0 || result.updatedCount > 0 || result.deletedCount > 0
          if (!silentIfUnchanged || hasChanges) {
            _scanMessage.value =
              if (hasChanges) {
                "Synced ${result.totalInMediaStore} tracks (+${result.addedCount}, ~${result.updatedCount}, -${result.deletedCount}) in ${result.durationMs}ms"
              } else {
                "Library up to date (${result.totalInMediaStore} tracks)"
              }
          }
          if (_pickerSongs.value.isNotEmpty() && hasChanges) {
            _pickerSongs.value = repository.getSongsSnapshot("")
          }
          scheduleAnalysisChecked()
        }
        ScanResult.PermissionDenied -> {
          _hasAudioPermission.value = false
        }
        is ScanResult.Error -> {
          _scanMessage.value = result.message
        }
      }
      _isScanning.value = false
    }
  }

  fun clearScanMessage() {
    _scanMessage.value = null
  }

  fun clearPlaybackError() {
    CrossfadeStatusStore.clearError()
  }

  fun selectTab(tab: LibraryTab) {
    _selectedTab.value = tab
    _selectedArtist.value = null
    _selectedAlbum.value = null
    _selectedPlaylist.value = null
    _selectedAutoPlaylist.value = null
    _selectedExploreBucket.value = null
  }

  fun updateSearchQuery(query: String) {
    _searchQuery.value = query
  }

  fun openArtist(artist: ArtistSummary) {
    _selectedArtist.value = artist
  }

  fun closeArtist() {
    _selectedArtist.value = null
  }

  fun openAlbum(album: AlbumSummary) {
    _selectedAlbum.value = album
  }

  fun closeAlbum() {
    _selectedAlbum.value = null
  }

  fun openPlaylist(playlist: PlaylistSummary) {
    _selectedPlaylist.value = playlist
  }

  fun closePlaylist() {
    _selectedPlaylist.value = null
  }

  fun openAutoPlaylist(selection: AutoPlaylistSelection) {
    _selectedAutoPlaylist.value = selection
  }

  fun closeAutoPlaylist() {
    _selectedAutoPlaylist.value = null
  }

  fun openExploreBucket(selection: AutoPlaylistSelection) {
    _selectedExploreBucket.value = selection
  }

  fun closeExploreBucket() {
    _selectedExploreBucket.value = null
  }

  fun requestEditTags(song: SongEntity) {
    _songPendingEditTags.value = song
  }

  fun dismissEditTags() {
    _songPendingEditTags.value = null
  }

  fun saveUserTags(songId: Long, userGenre: String?, userMood: String?) {
    viewModelScope.launch {
      repository.saveUserTagCorrection(songId = songId, userGenre = userGenre, userMood = userMood)
      _songPendingEditTags.value = null
    }
  }

  fun createPlaylist(name: String, initialSongId: Long? = null) {
    val clean = name.trim()
    if (clean.isEmpty()) return
    viewModelScope.launch {
      val id = repository.createPlaylist(clean)
      if (initialSongId != null) {
        repository.addSongsToPlaylist(id, listOf(initialSongId))
      }
      _songPendingAddToPlaylist.value = null
    }
  }

  fun renamePlaylist(playlistId: Long, newName: String) {
    viewModelScope.launch {
      repository.renamePlaylist(playlistId, newName)
      _selectedPlaylist.value =
        _selectedPlaylist.value?.let {
          if (it.playlistId == playlistId) it.copy(name = newName.trim()) else it
        }
    }
  }

  fun deletePlaylist(playlistId: Long) {
    viewModelScope.launch {
      repository.deletePlaylist(playlistId)
      if (_selectedPlaylist.value?.playlistId == playlistId) {
        _selectedPlaylist.value = null
      }
    }
  }

  fun requestAddToPlaylist(song: SongEntity) {
    _songPendingAddToPlaylist.value = song
  }

  fun dismissAddToPlaylist() {
    _songPendingAddToPlaylist.value = null
  }

  fun addSongToPlaylist(playlistId: Long, songId: Long) {
    viewModelScope.launch {
      repository.addSongsToPlaylist(playlistId, listOf(songId))
      _songPendingAddToPlaylist.value = null
    }
  }

  fun addSongsToPlaylist(playlistId: Long, songIds: List<Long>) {
    viewModelScope.launch { repository.addSongsToPlaylist(playlistId, songIds) }
  }

  fun removeSongFromPlaylist(playlistId: Long, songId: Long) {
    viewModelScope.launch { repository.removeSongFromPlaylist(playlistId, songId) }
  }

  fun playSongs(songs: List<SongEntity>, startIndex: Int, shuffle: Boolean = false) {
    playbackController.playSongs(songs, startIndex, shuffle)
  }

  fun playPagedSong(index: Int) {
    viewModelScope.launch {
      val query = _searchQuery.value
      val fullList = repository.getSongsSnapshot(query)
      if (fullList.isNotEmpty()) {
        val targetId = _songs.value.getOrNull(index)?.id
        val resolvedIdx =
          if (targetId != null) {
            fullList.indexOfFirst { it.id == targetId }.takeIf { it >= 0 }
              ?: index.coerceIn(0, fullList.lastIndex)
          } else {
            index.coerceIn(0, fullList.lastIndex)
          }
        playbackController.playSongs(fullList, resolvedIdx, shuffle = false)
      }
    }
  }

  fun shuffleAll(songs: List<SongEntity>) {
    if (songs.isEmpty()) return
    val randomStart = songs.indices.random()
    playbackController.playSongs(songs, randomStart, shuffle = true)
  }

  fun shuffleAllMatchingSongs() {
    viewModelScope.launch {
      val fullList = repository.getSongsSnapshot(_searchQuery.value)
      if (fullList.isNotEmpty()) {
        playbackController.playSongs(fullList, fullList.indices.random(), shuffle = true)
      }
    }
  }

  fun togglePlayPause() = playbackController.togglePlayPause()

  fun seekTo(positionMs: Long) = playbackController.seekTo(positionMs)

  fun skipToNext() = playbackController.skipToNext()

  fun skipToPrevious() = playbackController.skipToPrevious()

  fun skipToQueueIndex(index: Int) = playbackController.skipToQueueIndex(index)

  fun addToQueueNext(song: SongEntity) = playbackController.addToQueueNext(song)

  fun addToQueueEnd(song: SongEntity) = playbackController.addToQueueEnd(song)

  fun removeFromQueue(index: Int) = playbackController.removeFromQueue(index)

  fun moveQueueItem(fromIndex: Int, toIndex: Int) = playbackController.moveQueueItem(fromIndex, toIndex)

  fun toggleShuffle() = playbackController.toggleShuffle()

  fun cycleRepeatMode() = playbackController.cycleRepeatMode()

  fun setAutoMixEnabled(enabled: Boolean) {
    viewModelScope.launch { settingsRepository.setAutoMixEnabled(enabled) }
  }

  fun setMaxTransitionSeconds(seconds: Int) {
    viewModelScope.launch { settingsRepository.setMaxTransitionSeconds(seconds) }
  }

  fun setTempoMatchingEnabled(enabled: Boolean) {
    viewModelScope.launch { settingsRepository.setTempoMatchingEnabled(enabled) }
  }

  fun setAnalyzeOnlyWhileCharging(chargingOnly: Boolean) {
    viewModelScope.launch {
      settingsRepository.setAnalyzeOnlyWhileCharging(chargingOnly)
      scheduleAnalysisChecked(replaceExisting = true)
    }
  }

  fun setInstrumentTaggingEnabled(enabled: Boolean) {
    viewModelScope.launch {
      settingsRepository.setInstrumentTaggingEnabled(enabled)
      if (enabled) {
        scheduleAnalysisChecked(replaceExisting = true)
      }
    }
  }

  fun resumeBackgroundAnalysis() {
    scheduleAnalysisChecked(replaceExisting = true)
  }

  fun pauseBackgroundAnalysis() {
    AnalysisScheduler.cancelRunning(appContext)
  }

  fun reanalyzeLibrary() {
    viewModelScope.launch {
      AnalysisScheduler.cancelRunning(appContext)
      repository.resetForReanalysis()
      _scanMessage.value = "Queued full library re-analysis (manual tag edits kept)"
      scheduleAnalysisChecked(replaceExisting = true)
    }
  }

  private fun scheduleAnalysisChecked(replaceExisting: Boolean = false) {
    val reason = DeviceHealthMonitor.checkPauseReason(appContext)
    AnalysisPriorityStore.setPausedReason(reason)
    if (reason == null) {
      AnalysisScheduler.scheduleIfIdle(
        context = appContext,
        chargingOnly = mixSettings.value.analyzeOnlyWhileCharging,
        replaceExisting = replaceExisting,
      )
    }
  }

  fun clearTransitionHistory() {
    viewModelScope.launch { repository.clearTransitionHistory() }
  }

  override fun onCleared() {
    playbackController.disconnect()
    super.onCleared()
  }

  private fun <T> Flow<T>.throttleLatest(intervalMs: Long): Flow<T> =
    conflate().transform { value ->
      emit(value)
      delay(intervalMs)
    }

  companion object {
    private const val SONGS_PAGE_SIZE = 80
  }
}
