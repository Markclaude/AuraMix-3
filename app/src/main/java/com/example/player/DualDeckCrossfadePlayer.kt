package com.example.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.example.data.analysis.AnalysisPriorityStore
import com.example.data.analysis.AnalysisScheduler
import com.example.data.analysis.MixPointPlanner
import com.example.data.analysis.StyledTransitionPlan
import com.example.data.analysis.TransitionPlan
import com.example.data.analysis.TransitionStyle
import com.example.data.analysis.TransitionStylePlanner
import com.example.data.db.AppDatabase
import com.example.data.db.SongAnalysisEntity
import com.example.data.db.SongTagEntity
import com.example.data.db.TransitionHistoryEntity
import com.example.data.settings.MixSettings
import com.example.data.settings.PlaybackSnapshotRepository
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
class DualDeckCrossfadePlayer(
  context: Context,
) : SimpleBasePlayer(Looper.getMainLooper()) {

  private data class PlaylistEntry(
    val uid: Long,
    val item: MediaItem,
  )

  private val appContext = context.applicationContext
  private val handler = Handler(Looper.getMainLooper())

  private val processorA = DeckDspAudioProcessor()
  private val processorB = DeckDspAudioProcessor()

  private val deckA: ExoPlayer = createDeckPlayer(processorA)
  private val deckB: ExoPlayer = createDeckPlayer(processorB)

  private var activeDeckIsA = true
  private val activeDeck: ExoPlayer
    get() = if (activeDeckIsA) deckA else deckB
  private val standbyDeck: ExoPlayer
    get() = if (activeDeckIsA) deckB else deckA
  private val activeProcessor: DeckDspAudioProcessor
    get() = if (activeDeckIsA) processorA else processorB
  private val standbyProcessor: DeckDspAudioProcessor
    get() = if (activeDeckIsA) processorB else processorA

  private var nextUid = 1L
  private val playlist = ArrayList<PlaylistEntry>()
  private var cachedMediaItemData: List<MediaItemData>? = null

  private var currentIndex: Int = C.INDEX_UNSET
  private var shuffleEnabled: Boolean = false
  private var shuffleOrder: List<Int> = emptyList()
  private var repeatMode: Int = Player.REPEAT_MODE_OFF

  private var playWhenReady: Boolean = false
  private var playWhenReadyReason: Int = Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
  private var resumeOnFocusGain: Boolean = false
  private var duckMultiplier: Float = 1.0f

  private val playerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val database = AppDatabase.getInstance(appContext)
  private val analysisDao = database.songAnalysisDao()
  private val songTagDao = database.songTagDao()
  private val historyDao = database.transitionHistoryDao()
  private val snapshotRepository = PlaybackSnapshotRepository.getInstance(appContext)
  private var planLookupJob: Job? = null
  private var tempoEaseJob: Job? = null

  private var preloadedIndex: Int = C.INDEX_UNSET
  private var preloadedStartPositionMs: Long = 0L

  private var plannedTransition: TransitionPlan? = null
  private var plannedStyledTransition: StyledTransitionPlan? = null
  private var plannedForCurrentSongId: Long = -1L
  private var plannedForNextSongId: Long = -1L
  private var plannedForMaxFadeMs: Long = -1L
  private var plannedForTagRevision: Long = -1L
  private var plannedForTempoMatching: Boolean = true
  private var cachedCurrentAnalysis: SongAnalysisEntity? = null
  private var cachedNextAnalysis: SongAnalysisEntity? = null
  private var cachedCurrentTag: SongTagEntity? = null
  private var cachedNextTag: SongTagEntity? = null

  private var isCrossfading: Boolean = false
  private var crossfadeIncomingIndex: Int = C.INDEX_UNSET
  private var crossfadeElapsedMs: Long = 0L
  private var crossfadeTotalMs: Long = 0L
  private var lastTickRealtimeMs: Long = 0L
  private var lastSnapshotPersistRealtimeMs: Long = 0L
  private var activeCrossfadeStyle: TransitionStyle = TransitionStyle.PLAIN_FALLBACK
  private var activeIncomingTempoScale: Float = 1.0f
  private var activeApplyBassSwap: Boolean = false
  private var activeEchoDelayMs: Float = 360f

  private var autoMixEnabled: Boolean = true
  private var configuredMaxFadeMs: Long = MixSettings.DEFAULT_TRANSITION_SECONDS * 1000L
  private var tempoMatchingEnabled: Boolean = true
  private var analyzeOnlyWhileCharging: Boolean = false

  private var consecutivePlaybackErrors: Int = 0
  private val brokenMediaIds = HashSet<String>()

  private val audioFocusController =
    AudioFocusController(
      context = appContext,
      onFocusLostPermanent = {
        handler.post {
          resumeOnFocusGain = false
          applyPlayWhenReadyInternal(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS)
        }
      },
      onFocusLostTransient = {
        handler.post {
          resumeOnFocusGain = playWhenReady
          applyPlayWhenReadyInternal(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS)
        }
      },
      onFocusGained = {
        handler.post {
          if (resumeOnFocusGain) {
            resumeOnFocusGain = false
            applyPlayWhenReadyInternal(true, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS)
          }
        }
      },
      onDuckChanged = { multiplier ->
        handler.post {
          duckMultiplier = multiplier
          applyDeckVolumes()
        }
      },
    )

  private val monitorRunnable =
    object : Runnable {
      override fun run() {
        tickCrossfadeEngine()
        if (playWhenReady && playlist.isNotEmpty() && currentIndex in playlist.indices) {
          val intervalMs = if (isCrossfading) FADE_TICK_INTERVAL_MS else MONITOR_INTERVAL_MS
          handler.postDelayed(this, intervalMs)
        }
      }
    }

  private val deckListenerA = createDeckListener(isDeckA = true)
  private val deckListenerB = createDeckListener(isDeckA = false)

  init {
    deckA.addListener(deckListenerA)
    deckB.addListener(deckListenerB)
  }

  fun updateMixSettings(settings: MixSettings) {
    handler.post {
      val wasEnabled = autoMixEnabled
      val tempoChanged = tempoMatchingEnabled != settings.tempoMatchingEnabled
      autoMixEnabled = settings.autoMixEnabled
      configuredMaxFadeMs = settings.maxTransitionSeconds * 1000L
      tempoMatchingEnabled = settings.tempoMatchingEnabled
      analyzeOnlyWhileCharging = settings.analyzeOnlyWhileCharging

      if (!autoMixEnabled && isCrossfading) {
        // User turned off Auto-Mix mid-fade: cleanly finish into incoming track or restore active
        completeCrossfade()
      } else if (wasEnabled != autoMixEnabled) {
        if (autoMixEnabled) preloadNextTrack()
      } else if (autoMixEnabled && (!isCrossfading || tempoChanged)) {
        refreshTransitionPlan(forceReload = tempoChanged)
      }
    }
  }

  fun pauseFromBecomingNoisy() {
    handler.post {
      resumeOnFocusGain = false
      applyPlayWhenReadyInternal(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY)
    }
  }

  override fun getState(): State {
    val itemDataList =
      cachedMediaItemData
        ?: playlist.map { entry ->
          val durationMs = entry.item.mediaMetadata.extras?.getLong("d", 0L) ?: 0L
          val durationUs = if (durationMs > 0L) durationMs * 1000L else C.TIME_UNSET
          MediaItemData.Builder(entry.uid)
            .setMediaItem(entry.item)
            .setDurationUs(durationUs)
            .build()
        }.also { cachedMediaItemData = it }

    val safeIndex =
      if (playlist.isEmpty()) C.INDEX_UNSET
      else currentIndex.coerceIn(0, playlist.lastIndex)

    val effectivePlaybackState =
      if (playlist.isEmpty()) {
        Player.STATE_IDLE
      } else {
        when (activeDeck.playbackState) {
          Player.STATE_BUFFERING -> Player.STATE_BUFFERING
          Player.STATE_READY -> Player.STATE_READY
          Player.STATE_ENDED -> Player.STATE_ENDED
          else -> Player.STATE_IDLE
        }
      }

    return State.Builder()
      .setAvailableCommands(AVAILABLE_COMMANDS)
      .setPlayWhenReady(playWhenReady, playWhenReadyReason)
      .setPlaybackState(effectivePlaybackState)
      .setPlaylist(itemDataList)
      .setCurrentMediaItemIndex(safeIndex)
      .setContentPositionMs(
        PositionSupplier {
          if (playlist.isEmpty()) 0L else activeDeck.currentPosition.coerceAtLeast(0L)
        }
      )
      .setShuffleModeEnabled(shuffleEnabled)
      .setRepeatMode(repeatMode)
      .build()
  }

  override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
    resumeOnFocusGain = false
    applyPlayWhenReadyInternal(playWhenReady, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
    return Futures.immediateVoidFuture()
  }

  override fun handlePrepare(): ListenableFuture<*> {
    if (playlist.isNotEmpty() && currentIndex in playlist.indices) {
      if (activeDeck.mediaItemCount == 0) {
        activeDeck.setMediaItem(playlist[currentIndex].item)
      }
      activeDeck.prepare()
      preloadNextTrack()
      invalidateState()
    }
    return Futures.immediateVoidFuture()
  }

  override fun handleStop(): ListenableFuture<*> {
    persistPlaybackSnapshot()
    stopMonitor()
    planLookupJob?.cancel()
    tempoEaseJob?.cancel()
    abortCrossfadeStateOnly()
    resetAllEffectsAndTempo()
    playWhenReady = false
    deckA.stop()
    deckB.stop()
    audioFocusController.abandonFocus()
    CrossfadeStatusStore.resetAll()
    AnalysisPriorityStore.updatePlaybackActive(false)
    AnalysisScheduler.scheduleIfIdle(appContext, analyzeOnlyWhileCharging)
    invalidateState()
    return Futures.immediateVoidFuture()
  }

  override fun handleRelease(): ListenableFuture<*> {
    persistPlaybackSnapshot(useDetachedIo = true)
    stopMonitor()
    planLookupJob?.cancel()
    tempoEaseJob?.cancel()
    playerScope.cancel()
    resetAllEffectsAndTempo()
    deckA.removeListener(deckListenerA)
    deckB.removeListener(deckListenerB)
    deckA.release()
    deckB.release()
    audioFocusController.abandonFocus()
    CrossfadeStatusStore.resetAll()
    AnalysisPriorityStore.updatePlaybackActive(false)
    return Futures.immediateVoidFuture()
  }

  override fun handleSeek(
    mediaItemIndex: Int,
    positionMs: Long,
    seekCommand: Int,
  ): ListenableFuture<*> {
    if (playlist.isEmpty()) return Futures.immediateVoidFuture()

    when (seekCommand) {
      Player.COMMAND_SEEK_TO_NEXT,
      Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> {
        if (isCrossfading) {
          completeCrossfade()
        } else {
          val nextIdx =
            CrossfadeMath.resolveNextIndex(
              currentIndex = currentIndex,
              queueSize = playlist.size,
              shuffleEnabled = shuffleEnabled,
              shuffleOrder = shuffleOrder,
              repeatMode = repeatMode,
            )
          if (nextIdx != -1) {
            jumpToIndex(nextIdx, 0L)
          }
        }
      }
      Player.COMMAND_SEEK_TO_PREVIOUS,
      Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> {
        if (isCrossfading) {
          abortCrossfadeRestoreActive()
          activeDeck.seekTo(0L)
          preloadNextTrack()
          invalidateState()
        } else if (activeDeck.currentPosition > 3_000L) {
          activeDeck.seekTo(0L)
          invalidateState()
        } else {
          val prevIdx =
            CrossfadeMath.resolvePreviousIndex(
              currentIndex = currentIndex,
              queueSize = playlist.size,
              shuffleEnabled = shuffleEnabled,
              shuffleOrder = shuffleOrder,
              repeatMode = repeatMode,
            )
          if (prevIdx != -1) {
            jumpToIndex(prevIdx, 0L)
          } else {
            activeDeck.seekTo(0L)
            invalidateState()
          }
        }
      }
      Player.COMMAND_SEEK_TO_MEDIA_ITEM -> {
        if (mediaItemIndex in playlist.indices) {
          if (isCrossfading && mediaItemIndex == crossfadeIncomingIndex) {
            completeCrossfade()
          } else {
            jumpToIndex(mediaItemIndex, positionMs.coerceAtLeast(0L))
          }
        }
      }
      else -> {
        if (isCrossfading) {
          abortCrossfadeRestoreActive()
          preloadNextTrack()
        }
        activeDeck.seekTo(positionMs.coerceAtLeast(0L))
        invalidateState()
      }
    }
    return Futures.immediateVoidFuture()
  }

  override fun handleSetMediaItems(
    mediaItems: List<MediaItem>,
    startIndex: Int,
    startPositionMs: Long,
  ): ListenableFuture<*> {
    stopMonitor()
    planLookupJob?.cancel()
    abortCrossfadeStateOnly()
    preloadedIndex = C.INDEX_UNSET
    preloadedStartPositionMs = 0L
    brokenMediaIds.clear()
    consecutivePlaybackErrors = 0
    clearCachedPlanState()
    standbyDeck.stop()
    standbyDeck.clearMediaItems()
    standbyDeck.volume = 0f

    playlist.clear()
    mediaItems.forEach { item -> playlist.add(PlaylistEntry(uid = nextUid++, item = item)) }
    cachedMediaItemData = null

    if (playlist.isEmpty()) {
      currentIndex = C.INDEX_UNSET
      shuffleOrder = emptyList()
      activeDeck.stop()
      activeDeck.clearMediaItems()
      CrossfadeStatusStore.resetAll()
      persistPlaybackSnapshot()
      invalidateState()
      return Futures.immediateVoidFuture()
    }

    val safeStart =
      if (startIndex == C.INDEX_UNSET) 0 else startIndex.coerceIn(0, playlist.lastIndex)
    currentIndex = safeStart
    shuffleOrder =
      if (shuffleEnabled) CrossfadeMath.buildShuffleOrder(playlist.size, currentIndex)
      else emptyList()

    activeDeck.volume = 1.0f * duckMultiplier
    activeDeck.setMediaItem(playlist[currentIndex].item, startPositionMs.coerceAtLeast(0L))
    activeDeck.playWhenReady = playWhenReady
    activeDeck.prepare()

    preloadNextTrack()
    if (playWhenReady) {
      audioFocusController.requestFocus()
      startMonitor()
    }
    persistPlaybackSnapshot()
    invalidateState()
    return Futures.immediateVoidFuture()
  }

  override fun handleAddMediaItems(
    index: Int,
    mediaItems: List<MediaItem>,
  ): ListenableFuture<*> {
    if (mediaItems.isEmpty()) return Futures.immediateVoidFuture()
    val insertAt = index.coerceIn(0, playlist.size)
    val newEntries = mediaItems.map { PlaylistEntry(uid = nextUid++, item = it) }
    val wasEmpty = playlist.isEmpty()

    playlist.addAll(insertAt, newEntries)
    cachedMediaItemData = null

    if (wasEmpty) {
      currentIndex = 0
      activeDeck.volume = 1.0f * duckMultiplier
      activeDeck.setMediaItem(playlist[0].item, 0L)
      activeDeck.playWhenReady = playWhenReady
      activeDeck.prepare()
    } else {
      if (insertAt <= currentIndex) {
        currentIndex += newEntries.size
      }
      if (isCrossfading && insertAt <= crossfadeIncomingIndex) {
        crossfadeIncomingIndex += newEntries.size
      }
      if (preloadedIndex != C.INDEX_UNSET && insertAt <= preloadedIndex) {
        preloadedIndex += newEntries.size
      }
    }

    if (shuffleEnabled) {
      if (shuffleOrder.isEmpty() || wasEmpty) {
        shuffleOrder = CrossfadeMath.buildShuffleOrder(playlist.size, currentIndex.coerceAtLeast(0))
      } else {
        val updated =
          shuffleOrder
            .map { oldIdx -> if (oldIdx >= insertAt) oldIdx + newEntries.size else oldIdx }
            .toMutableList()
        val addedIndices = (insertAt until insertAt + newEntries.size).shuffled()
        val minInsertSlot = if (updated.size >= 2) 2 else updated.size
        for (newIdx in addedIndices) {
          val slot =
            if (updated.size <= minInsertSlot) updated.size
            else kotlin.random.Random.nextInt(minInsertSlot, updated.size + 1)
          updated.add(slot, newIdx)
        }
        shuffleOrder = updated
      }
    }
    if (!isCrossfading) {
      preloadNextTrack()
    }
    invalidateState()
    return Futures.immediateVoidFuture()
  }

  override fun handleRemoveMediaItems(fromIndex: Int, toIndex: Int): ListenableFuture<*> {
    val start = fromIndex.coerceIn(0, playlist.size)
    val end = toIndex.coerceIn(start, playlist.size)
    if (start >= end) return Futures.immediateVoidFuture()

    val countRemoved = end - start
    val removingCurrent = currentIndex in start until end

    playlist.subList(start, end).clear()
    cachedMediaItemData = null

    if (playlist.isEmpty()) {
      stopMonitor()
      abortCrossfadeStateOnly()
      currentIndex = C.INDEX_UNSET
      preloadedIndex = C.INDEX_UNSET
      shuffleOrder = emptyList()
      deckA.stop()
      deckA.clearMediaItems()
      deckB.stop()
      deckB.clearMediaItems()
      CrossfadeStatusStore.resetAll()
      invalidateState()
      return Futures.immediateVoidFuture()
    }

    if (isCrossfading) {
      if (crossfadeIncomingIndex in start until end || removingCurrent) {
        abortCrossfadeRestoreActive()
      } else if (crossfadeIncomingIndex >= end) {
        crossfadeIncomingIndex -= countRemoved
      }
    }

    when {
      removingCurrent -> {
        currentIndex = start.coerceAtMost(playlist.lastIndex)
        preloadedIndex = C.INDEX_UNSET
        activeDeck.volume = 1.0f * duckMultiplier
        activeDeck.setMediaItem(playlist[currentIndex].item, 0L)
        activeDeck.playWhenReady = playWhenReady
        activeDeck.prepare()
      }
      currentIndex >= end -> {
        currentIndex -= countRemoved
      }
    }

    preloadedIndex = C.INDEX_UNSET
    if (shuffleEnabled) {
      shuffleOrder = CrossfadeMath.buildShuffleOrder(playlist.size, currentIndex)
    }
    if (!isCrossfading) {
      preloadNextTrack()
    }
    invalidateState()
    return Futures.immediateVoidFuture()
  }

  override fun handleMoveMediaItems(
    fromIndex: Int,
    toIndex: Int,
    newIndex: Int,
  ): ListenableFuture<*> {
    if (
      fromIndex !in playlist.indices ||
        toIndex !in (fromIndex + 1)..playlist.size ||
        newIndex !in 0..(playlist.size - (toIndex - fromIndex))
    ) {
      return Futures.immediateVoidFuture()
    }

    val currentEntry = playlist.getOrNull(currentIndex)
    val incomingEntry =
      if (isCrossfading) playlist.getOrNull(crossfadeIncomingIndex) else null

    val moved = ArrayList(playlist.subList(fromIndex, toIndex))
    playlist.subList(fromIndex, toIndex).clear()
    playlist.addAll(newIndex, moved)
    cachedMediaItemData = null

    if (currentEntry != null) {
      currentIndex = playlist.indexOfFirst { it.uid == currentEntry.uid }
    }
    if (incomingEntry != null) {
      crossfadeIncomingIndex = playlist.indexOfFirst { it.uid == incomingEntry.uid }
    }

    preloadedIndex = C.INDEX_UNSET
    if (shuffleEnabled) {
      shuffleOrder = CrossfadeMath.buildShuffleOrder(playlist.size, currentIndex.coerceAtLeast(0))
    }
    if (!isCrossfading) {
      preloadNextTrack()
    }
    invalidateState()
    return Futures.immediateVoidFuture()
  }

  override fun handleSetShuffleModeEnabled(shuffleModeEnabled: Boolean): ListenableFuture<*> {
    if (shuffleEnabled == shuffleModeEnabled) return Futures.immediateVoidFuture()
    shuffleEnabled = shuffleModeEnabled
    shuffleOrder =
      if (shuffleEnabled && playlist.isNotEmpty() && currentIndex in playlist.indices) {
        CrossfadeMath.buildShuffleOrder(playlist.size, currentIndex)
      } else {
        emptyList()
      }
    if (!isCrossfading) {
      preloadedIndex = C.INDEX_UNSET
      preloadNextTrack()
    }
    invalidateState()
    return Futures.immediateVoidFuture()
  }

  override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> {
    if (this.repeatMode == repeatMode) return Futures.immediateVoidFuture()
    this.repeatMode = repeatMode
    if (!isCrossfading) {
      preloadedIndex = C.INDEX_UNSET
      preloadNextTrack()
    }
    invalidateState()
    return Futures.immediateVoidFuture()
  }

  private fun applyPlayWhenReadyInternal(targetPlayWhenReady: Boolean, reason: Int) {
    playWhenReadyReason = reason
    if (targetPlayWhenReady) {
      if (playlist.isEmpty()) {
        playWhenReady = false
        invalidateState()
        return
      }
      if (!audioFocusController.requestFocus()) {
        playWhenReady = false
        AnalysisPriorityStore.updatePlaybackActive(false)
        invalidateState()
        return
      }
      playWhenReady = true
      AnalysisPriorityStore.updatePlaybackActive(true)
      AnalysisScheduler.cancelRunning(appContext)
      syncAnalysisPriorityQueue()
      if (!isCrossfading) {
        refreshTransitionPlan(forceReload = true)
      }
      if (activeDeck.playbackState == Player.STATE_ENDED) {
        activeDeck.seekTo(0L)
      }
      if (activeDeck.playbackState == Player.STATE_IDLE && currentIndex in playlist.indices) {
        activeDeck.setMediaItem(playlist[currentIndex].item, 0L)
        activeDeck.prepare()
      }
      activeDeck.playWhenReady = true
      if (isCrossfading) {
        lastTickRealtimeMs = SystemClock.elapsedRealtime()
        standbyDeck.playWhenReady = true
      }
      startMonitor()
    } else {
      playWhenReady = false
      stopMonitor()
      activeDeck.playWhenReady = false
      if (isCrossfading) {
        standbyDeck.playWhenReady = false
      }
      if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST ||
        reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY
      ) {
        audioFocusController.abandonFocus()
      }
      persistPlaybackSnapshot()
      AnalysisPriorityStore.updatePlaybackActive(false)
      syncAnalysisPriorityQueue()
      AnalysisScheduler.scheduleIfIdle(appContext, analyzeOnlyWhileCharging)
    }
    invalidateState()
  }

  private fun jumpToIndex(targetIndex: Int, positionMs: Long) {
    if (targetIndex !in playlist.indices) return
    planLookupJob?.cancel()
    tempoEaseJob?.cancel()
    abortCrossfadeStateOnly()
    resetAllEffectsAndTempo()
    val wasPreloadedAtNonZero = preloadedStartPositionMs != 0L
    preloadedIndex = C.INDEX_UNSET
    preloadedStartPositionMs = 0L

    // If standby deck already preloaded this exact track, swap and ensure position matches manual jump
    val canSwapStandby =
      positionMs == 0L &&
        standbyDeck.mediaItemCount > 0 &&
        standbyDeck.currentMediaItem?.mediaId == playlist[targetIndex].item.mediaId

    if (canSwapStandby) {
      val oldActive = activeDeck
      oldActive.pause()
      oldActive.stop()
      oldActive.clearMediaItems()
      oldActive.volume = 0f

      activeDeckIsA = !activeDeckIsA
      currentIndex = targetIndex
      cachedCurrentAnalysis = cachedNextAnalysis
      cachedNextAnalysis = null
      cachedCurrentTag = cachedNextTag
      cachedNextTag = null
      plannedTransition = null
      plannedStyledTransition = null
      activeDeck.volume = 1.0f * duckMultiplier
      if (wasPreloadedAtNonZero) {
        activeDeck.seekTo(0L)
      }
      activeDeck.playWhenReady = playWhenReady
      if (activeDeck.playbackState == Player.STATE_IDLE) activeDeck.prepare()
    } else {
      standbyDeck.stop()
      standbyDeck.clearMediaItems()
      standbyDeck.volume = 0f

      currentIndex = targetIndex
      clearCachedPlanState()
      activeDeck.volume = 1.0f * duckMultiplier
      activeDeck.setMediaItem(playlist[targetIndex].item, positionMs)
      activeDeck.playWhenReady = playWhenReady
      activeDeck.prepare()
    }

    if (shuffleEnabled && !shuffleOrder.contains(currentIndex)) {
      shuffleOrder = CrossfadeMath.buildShuffleOrder(playlist.size, currentIndex)
    }

    preloadNextTrack()
    persistPlaybackSnapshot()
    if (playWhenReady) startMonitor()
    invalidateState()
  }

  private fun preloadNextTrack() {
    if (isCrossfading || playlist.isEmpty() || currentIndex !in playlist.indices) return
    val nextIdx =
      CrossfadeMath.resolveNextIndex(
        currentIndex = currentIndex,
        queueSize = playlist.size,
        shuffleEnabled = shuffleEnabled,
        shuffleOrder = shuffleOrder,
        repeatMode = repeatMode,
      )

    if (nextIdx == -1) {
      preloadedIndex = C.INDEX_UNSET
      preloadedStartPositionMs = 0L
      plannedTransition = null
      cachedNextAnalysis = null
      standbyDeck.stop()
      standbyDeck.clearMediaItems()
      standbyDeck.volume = 0f
      CrossfadeStatusStore.update {
        it.copy(
          preloadedNextTitle = null,
          isPhraseAligned = false,
          plannedOutPointMs = 0L,
          plannedInPointMs = 0L,
          mixDetailLabel = "",
        )
      }
      return
    }

    val nextItem = playlist[nextIdx].item
    if (nextItem.mediaId in brokenMediaIds) {
      preloadedIndex = C.INDEX_UNSET
      preloadedStartPositionMs = 0L
      standbyDeck.stop()
      standbyDeck.clearMediaItems()
      standbyDeck.volume = 0f
      CrossfadeStatusStore.update { it.copy(preloadedNextTitle = null) }
      return
    }
    val nextTitle = nextItem.mediaMetadata.title?.toString()
    if (preloadedIndex == nextIdx &&
      standbyDeck.mediaItemCount > 0 &&
      standbyDeck.currentMediaItem?.mediaId == nextItem.mediaId
    ) {
      CrossfadeStatusStore.update { it.copy(preloadedNextTitle = nextTitle) }
      refreshTransitionPlan(forceReload = false)
      return
    }

    preloadedIndex = nextIdx
    preloadedStartPositionMs = 0L
    standbyDeck.playWhenReady = false
    standbyDeck.volume = 0f
    standbyDeck.setMediaItem(nextItem, 0L)
    standbyDeck.prepare()
    CrossfadeStatusStore.update {
      it.copy(
        preloadedNextTitle = nextTitle,
        isPhraseAligned = false,
        plannedOutPointMs = 0L,
        plannedInPointMs = 0L,
        mixDetailLabel = "",
      )
    }
    syncAnalysisPriorityQueue()
    refreshTransitionPlan(forceReload = false)
  }

  private fun syncAnalysisPriorityQueue() {
    if (playlist.isEmpty() || currentIndex !in playlist.indices) {
      AnalysisPriorityStore.updatePriorityQueue(emptyList())
      return
    }
    val priorityIds = ArrayList<Long>(16)
    val visited = HashSet<Int>(16)
    var idx = currentIndex
    repeat(15) {
      if (idx !in playlist.indices || !visited.add(idx)) return@repeat
      playlist[idx].item.mediaId.toLongOrNull()?.let(priorityIds::add)
      val next =
        CrossfadeMath.resolveNextIndex(
          currentIndex = idx,
          queueSize = playlist.size,
          shuffleEnabled = shuffleEnabled,
          shuffleOrder = shuffleOrder,
          repeatMode = repeatMode,
        )
      if (next == -1) return@repeat
      idx = next
    }
    AnalysisPriorityStore.updatePriorityQueue(priorityIds)
  }

  private fun tickCrossfadeEngine() {
    if (!playWhenReady || playlist.isEmpty() || currentIndex !in playlist.indices) return

    if (isCrossfading) {
      val now = SystemClock.elapsedRealtime()
      val delta = (now - lastTickRealtimeMs).coerceIn(0L, 250L)
      lastTickRealtimeMs = now
      crossfadeElapsedMs += delta

      val progress =
        if (crossfadeTotalMs > 0L) (crossfadeElapsedMs.toFloat() / crossfadeTotalMs.toFloat()).coerceIn(0f, 1f)
        else 1f
      val gains = CrossfadeMath.equalPowerGains(progress)
      activeDeck.volume = gains.outgoingGain * duckMultiplier
      standbyDeck.volume = gains.incomingGain * duckMultiplier
      applyRealTimeTransitionEffects(progress)

      val outgoingTitle = playlist.getOrNull(currentIndex)?.item?.mediaMetadata?.title?.toString().orEmpty()
      val incomingTitle = playlist.getOrNull(crossfadeIncomingIndex)?.item?.mediaMetadata?.title?.toString().orEmpty()
      CrossfadeStatusStore.update {
        it.copy(
          isCrossfading = true,
          outgoingTitle = outgoingTitle,
          incomingTitle = incomingTitle,
          progress = progress,
          effectiveFadeMs = crossfadeTotalMs,
        )
      }

      if (progress >= 1f || activeDeck.playbackState == Player.STATE_ENDED) {
        completeCrossfade()
      }
      return
    }

    val nowRealtime = SystemClock.elapsedRealtime()
    if (nowRealtime - lastSnapshotPersistRealtimeMs >= SNAPSHOT_PERSIST_INTERVAL_MS) {
      persistPlaybackSnapshot()
    }

    if (!autoMixEnabled) return

    val nextIdx =
      CrossfadeMath.resolveNextIndex(
        currentIndex = currentIndex,
        queueSize = playlist.size,
        shuffleEnabled = shuffleEnabled,
        shuffleOrder = shuffleOrder,
        repeatMode = repeatMode,
      )
    if (nextIdx == -1) return
    val nextMediaId = playlist.getOrNull(nextIdx)?.item?.mediaId
    if (nextMediaId != null && nextMediaId in brokenMediaIds) return

    if (preloadedIndex != nextIdx || standbyDeck.mediaItemCount == 0) {
      preloadNextTrack()
    }

    if (activeDeck.playbackState != Player.STATE_READY || !activeDeck.isPlaying) return

    val durationA = getEffectiveDurationMs(activeDeck, currentIndex)
    val posA = activeDeck.currentPosition.coerceAtLeast(0L)
    val remainingA = durationA - posA
    if (durationA <= 0L || remainingA <= 0L) return

    val durationB = getEffectiveDurationMs(standbyDeck, nextIdx)
    val songIdA = playlist.getOrNull(currentIndex)?.item?.mediaId?.toLongOrNull() ?: -1L
    val songIdB = playlist.getOrNull(nextIdx)?.item?.mediaId?.toLongOrNull() ?: -1L
    val currentTagRev = AnalysisPriorityStore.tagRevision
    val styledPlan =
      if (plannedForCurrentSongId == songIdA &&
        plannedForNextSongId == songIdB &&
        plannedForMaxFadeMs == configuredMaxFadeMs &&
        plannedForTagRevision == currentTagRev &&
        plannedForTempoMatching == tempoMatchingEnabled
      ) {
        plannedStyledTransition
      } else {
        refreshTransitionPlan(
          forceReload =
            plannedForTagRevision != currentTagRev ||
              plannedForTempoMatching != tempoMatchingEnabled,
        )
        null
      }

    if (styledPlan != null && styledPlan.basePlan.isPhraseAligned) {
      val base = styledPlan.basePlan
      if (posA >= base.outPointMs && remainingA >= MIN_TRIGGER_REMAINING_MS) {
        val fadeDuration = min(base.fadeDurationMs, (remainingA - 120L).coerceAtLeast(250L))
        beginCrossfade(
          nextIdx = nextIdx,
          fadeDurationMs = fadeDuration,
          incomingStartMs = base.inPointMs,
          styledPlan = styledPlan,
          outPointMs = base.outPointMs,
        )
      }
      return
    }

    // Fallback to Step 2 plain equal-power crossfade when either song lacks usable analysis
    val effectiveFade =
      CrossfadeMath.computeEffectiveFadeDurationMs(
        outgoingDurationMs = durationA,
        incomingDurationMs = durationB,
        configuredMaxFadeMs = configuredMaxFadeMs,
      )
    if (effectiveFade <= 0L) return

    if (remainingA <= effectiveFade && remainingA >= MIN_TRIGGER_REMAINING_MS) {
      val fadeDuration = min(effectiveFade, (remainingA - 120L).coerceAtLeast(800L))
      val fallbackStyled =
        styledPlan
          ?: TransitionStylePlanner.planStyledTransition(
            analysisA = null,
            durationAMs = durationA,
            genreA = "",
            analysisB = null,
            durationBMs = durationB,
            genreB = "",
            configuredMaxFadeMs = configuredMaxFadeMs,
            tempoMatchingEnabled = tempoMatchingEnabled,
          )
      beginCrossfade(
        nextIdx = nextIdx,
        fadeDurationMs = fadeDuration,
        incomingStartMs = 0L,
        styledPlan = fallbackStyled,
        outPointMs = (durationA - fadeDuration).coerceAtLeast(0L),
      )
    }
  }

  private fun refreshTransitionPlan(forceReload: Boolean) {
    val curIdx = currentIndex
    if (playlist.isEmpty() || curIdx !in playlist.indices) return
    val nextIdx =
      CrossfadeMath.resolveNextIndex(
        currentIndex = curIdx,
        queueSize = playlist.size,
        shuffleEnabled = shuffleEnabled,
        shuffleOrder = shuffleOrder,
        repeatMode = repeatMode,
      )
    if (nextIdx == -1) return

    val itemA = playlist[curIdx].item
    val itemB = playlist[nextIdx].item
    val songIdA = itemA.mediaId.toLongOrNull() ?: -1L
    val songIdB = itemB.mediaId.toLongOrNull() ?: -1L
    if (songIdA <= 0L || songIdB <= 0L) return

    val currentTagRev = AnalysisPriorityStore.tagRevision
    val tempoMatchSnap = tempoMatchingEnabled
    if (!forceReload &&
      plannedForCurrentSongId == songIdA &&
      plannedForNextSongId == songIdB &&
      plannedForMaxFadeMs == configuredMaxFadeMs &&
      plannedForTagRevision == currentTagRev &&
      plannedForTempoMatching == tempoMatchSnap &&
      plannedStyledTransition != null
    ) {
      return
    }

    val durationA = getEffectiveDurationMs(activeDeck, curIdx)
    val durationB = getEffectiveDurationMs(standbyDeck, nextIdx)
    val maxFadeSnap = configuredMaxFadeMs
    val metaGenreA = itemA.mediaMetadata.extras?.getString("g").orEmpty()
    val metaGenreB = itemB.mediaMetadata.extras?.getString("g").orEmpty()

    val cachedA = if (!forceReload && cachedCurrentAnalysis?.songId == songIdA) cachedCurrentAnalysis else null
    val cachedB = if (!forceReload && cachedNextAnalysis?.songId == songIdB) cachedNextAnalysis else null

    planLookupJob?.cancel()
    planLookupJob =
      playerScope.launch {
        val loaded =
          withContext(Dispatchers.IO) {
            val a = cachedA ?: analysisDao.getAnalysisForSong(songIdA)
            val b = cachedB ?: analysisDao.getAnalysisForSong(songIdB)
            val tA = songTagDao.getTagForSong(songIdA)
            val tB = songTagDao.getTagForSong(songIdB)
            listOf(a, b, tA, tB)
          }
        val loadedA = loaded[0] as? SongAnalysisEntity
        val loadedB = loaded[1] as? SongAnalysisEntity
        val loadedTagA = loaded[2] as? SongTagEntity
        val loadedTagB = loaded[3] as? SongTagEntity

        if (currentIndex != curIdx) return@launch
        val activeSongIdNow = playlist.getOrNull(currentIndex)?.item?.mediaId?.toLongOrNull() ?: -1L
        val nextItemNow = playlist.getOrNull(nextIdx)?.item
        if (activeSongIdNow != songIdA || nextItemNow?.mediaId?.toLongOrNull() != songIdB) return@launch

        cachedCurrentAnalysis = loadedA
        cachedNextAnalysis = loadedB
        cachedCurrentTag = loadedTagA
        cachedNextTag = loadedTagB

        val effGenreA = loadedTagA?.effectiveGenre?.ifBlank { metaGenreA } ?: metaGenreA
        val effGenreB = loadedTagB?.effectiveGenre?.ifBlank { metaGenreB } ?: metaGenreB
        val effMoodA = loadedTagA?.effectiveMood.orEmpty()
        val effMoodB = loadedTagB?.effectiveMood.orEmpty()

        val latestDurA = getEffectiveDurationMs(activeDeck, currentIndex).takeIf { it > 0L } ?: durationA
        val latestDurB = getEffectiveDurationMs(standbyDeck, nextIdx).takeIf { it > 0L } ?: durationB

        val styledPlan =
          TransitionStylePlanner.planStyledTransition(
            analysisA = loadedA,
            durationAMs = latestDurA,
            genreA = effGenreA,
            analysisB = loadedB,
            durationBMs = latestDurB,
            genreB = effGenreB,
            configuredMaxFadeMs = maxFadeSnap,
            moodA = effMoodA,
            moodB = effMoodB,
            tempoMatchingEnabled = tempoMatchSnap,
          )
        val plan = styledPlan.basePlan

        plannedStyledTransition = styledPlan
        plannedTransition = plan
        plannedForCurrentSongId = songIdA
        plannedForNextSongId = songIdB
        plannedForMaxFadeMs = maxFadeSnap
        plannedForTagRevision = currentTagRev
        plannedForTempoMatching = tempoMatchSnap

        val preview =
          UpcomingTransitionPreview(
            outgoingTitle = itemA.mediaMetadata.title?.toString().orEmpty(),
            outgoingMeta = formatTrackAnalysisMeta(loadedA, styledPlan.compatibility.styleA),
            incomingTitle = nextItemNow.mediaMetadata.title?.toString().orEmpty(),
            incomingMeta = formatTrackAnalysisMeta(loadedB, styledPlan.compatibility.styleB),
            totalScore = styledPlan.compatibility.totalScore,
            bpmScore = styledPlan.compatibility.bpmScore,
            keyScore = styledPlan.compatibility.keyScore,
            energyScore = styledPlan.compatibility.energyScore,
            genreScore = styledPlan.compatibility.genreScore,
            moodScore = styledPlan.compatibility.moodScore,
            styleLabel = styledPlan.styleLabel,
            appliedStretchPct = (styledPlan.incomingTempoScale - 1f) * 100f,
            fadeDurationMs = plan.fadeDurationMs,
            outPointMs = plan.outPointMs,
            inPointMs = plan.inPointMs,
            notes = styledPlan.notes,
            outgoingGenre = effGenreA.ifBlank { styledPlan.compatibility.styleA },
            outgoingMood = styledPlan.compatibility.moodA,
            incomingGenre = effGenreB.ifBlank { styledPlan.compatibility.styleB },
            incomingMood = styledPlan.compatibility.moodB,
            instrumentSummary = styledPlan.compatibility.instrumentSummary,
          )

        if (!isCrossfading && preloadedIndex == nextIdx && standbyDeck.mediaItemCount > 0) {
          if (preloadedStartPositionMs != plan.inPointMs) {
            preloadedStartPositionMs = plan.inPointMs
            standbyDeck.seekTo(plan.inPointMs)
          }
          CrossfadeStatusStore.update {
            it.copy(
              preloadedNextTitle = nextItemNow.mediaMetadata.title?.toString(),
              isPhraseAligned = plan.isPhraseAligned,
              plannedOutPointMs = plan.outPointMs,
              plannedInPointMs = plan.inPointMs,
              mixDetailLabel = plan.reason,
              compatibilityScore = styledPlan.compatibility.totalScore,
              transitionStyleLabel = styledPlan.styleLabel,
              upcomingPreview = preview,
            )
          }
        }
      }
  }

  private fun clearCachedPlanState() {
    plannedTransition = null
    plannedStyledTransition = null
    plannedForCurrentSongId = -1L
    plannedForNextSongId = -1L
    plannedForMaxFadeMs = -1L
    plannedForTagRevision = -1L
    cachedCurrentAnalysis = null
    cachedNextAnalysis = null
    cachedCurrentTag = null
    cachedNextTag = null
  }

  private fun beginCrossfade(
    nextIdx: Int,
    fadeDurationMs: Long,
    incomingStartMs: Long,
    styledPlan: StyledTransitionPlan,
    outPointMs: Long,
  ) {
    if (isCrossfading || nextIdx !in playlist.indices) return
    isCrossfading = true
    crossfadeIncomingIndex = nextIdx
    crossfadeElapsedMs = 0L
    crossfadeTotalMs = fadeDurationMs
    lastTickRealtimeMs = SystemClock.elapsedRealtime()

    activeCrossfadeStyle = styledPlan.style
    activeIncomingTempoScale = styledPlan.incomingTempoScale
    activeApplyBassSwap = styledPlan.applyBassSwap
    val bpmA = cachedCurrentAnalysis?.bpm?.takeIf { it > 0f } ?: 120f
    activeEchoDelayMs = (45_000f / bpmA).coerceIn(200f, 460f)

    tempoEaseJob?.cancel()
    standbyDeck.playbackParameters =
      if (abs(activeIncomingTempoScale - 1.0f) > 0.002f) {
        PlaybackParameters(activeIncomingTempoScale, 1.0f)
      } else {
        PlaybackParameters.DEFAULT
      }

    val nextItem = playlist[nextIdx].item
    if (standbyDeck.mediaItemCount == 0 ||
      standbyDeck.currentMediaItem?.mediaId != nextItem.mediaId
    ) {
      standbyDeck.setMediaItem(nextItem, incomingStartMs)
      standbyDeck.prepare()
    } else if (preloadedStartPositionMs != incomingStartMs ||
      abs(standbyDeck.currentPosition - incomingStartMs) > 250L
    ) {
      standbyDeck.seekTo(incomingStartMs)
    }
    preloadedStartPositionMs = incomingStartMs
    standbyDeck.volume = 0f
    applyRealTimeTransitionEffects(0f)
    standbyDeck.playWhenReady = true
    if (standbyDeck.playbackState == Player.STATE_IDLE) {
      standbyDeck.prepare()
    }

    val outgoingTitle = playlist.getOrNull(currentIndex)?.item?.mediaMetadata?.title?.toString().orEmpty()
    val incomingTitle = nextItem.mediaMetadata.title?.toString().orEmpty()
    val base = styledPlan.basePlan
    CrossfadeStatusStore.update {
      it.copy(
        isCrossfading = true,
        outgoingTitle = outgoingTitle,
        incomingTitle = incomingTitle,
        progress = 0f,
        effectiveFadeMs = fadeDurationMs,
        preloadedNextTitle = incomingTitle,
        isPhraseAligned = base.isPhraseAligned,
        plannedOutPointMs = outPointMs,
        plannedInPointMs = incomingStartMs,
        mixDetailLabel = base.reason,
        compatibilityScore = styledPlan.compatibility.totalScore,
        transitionStyleLabel = styledPlan.styleLabel,
      )
    }

    logTransitionHistory(
      outgoingTitle = outgoingTitle,
      incomingTitle = incomingTitle,
      styledPlan = styledPlan,
      actualFadeMs = fadeDurationMs,
      actualOutMs = outPointMs,
      actualInMs = incomingStartMs,
    )

    // Switch immediately to tighter fade tick loop
    handler.removeCallbacks(monitorRunnable)
    handler.postDelayed(monitorRunnable, FADE_TICK_INTERVAL_MS)
  }

  private fun applyRealTimeTransitionEffects(progress: Float) {
    when (activeCrossfadeStyle) {
      TransitionStyle.BEATMATCH_BLEND_WITH_BASS_SWAP -> {
        if (activeApplyBassSwap) {
          val outCut = ((progress - 0.25f) / 0.43f).coerceIn(0f, 1f)
          if (outCut > 0.01f) {
            activeProcessor.setEffect(DeckEffectMode.LOW_SHELF_CUT, outCut)
          } else {
            activeProcessor.clearEffect()
          }
          val inCut = (1f - (progress - 0.32f) / 0.40f).coerceIn(0f, 1f)
          if (inCut > 0.01f) {
            standbyProcessor.setEffect(DeckEffectMode.LOW_SHELF_CUT, inCut)
          } else {
            standbyProcessor.clearEffect()
          }
        } else {
          activeProcessor.clearEffect()
          standbyProcessor.clearEffect()
        }
      }

      TransitionStyle.DOWNBEAT_FILTER_SWEEP -> {
        activeProcessor.setEffect(DeckEffectMode.HIGH_PASS_SWEEP, progress)
        standbyProcessor.clearEffect()
      }

      TransitionStyle.DOWNBEAT_ECHO_OUT -> {
        activeProcessor.setEffect(DeckEffectMode.ECHO_OUT, progress, activeEchoDelayMs)
        standbyProcessor.clearEffect()
      }

      TransitionStyle.BEAT_CUT,
      TransitionStyle.SHORT_FADE,
      TransitionStyle.PLAIN_FALLBACK -> {
        activeProcessor.clearEffect()
        standbyProcessor.clearEffect()
      }
    }
  }

  private fun completeCrossfade() {
    val targetIndex = crossfadeIncomingIndex
    val outgoing = activeDeck
    val incoming = standbyDeck
    val appliedScale = activeIncomingTempoScale

    processorA.clearEffect()
    processorB.clearEffect()

    outgoing.playWhenReady = false
    outgoing.playbackParameters = PlaybackParameters.DEFAULT
    outgoing.stop()
    outgoing.clearMediaItems()
    outgoing.volume = 0f

    activeDeckIsA = !activeDeckIsA
    incoming.volume = 1.0f * duckMultiplier

    if (targetIndex in playlist.indices) {
      currentIndex = targetIndex
    }
    cachedCurrentAnalysis = cachedNextAnalysis
    cachedNextAnalysis = null
    cachedCurrentTag = cachedNextTag
    cachedNextTag = null
    plannedTransition = null
    plannedStyledTransition = null
    plannedForCurrentSongId = -1L
    plannedForNextSongId = -1L
    plannedForTagRevision = -1L
    preloadedIndex = C.INDEX_UNSET
    preloadedStartPositionMs = 0L
    abortCrossfadeStateOnly()
    startTempoEaseBackIfNeeded(incoming, appliedScale)
    preloadNextTrack()
    persistPlaybackSnapshot()
    invalidateState()
  }

  private fun startTempoEaseBackIfNeeded(deck: ExoPlayer, startScale: Float) {
    tempoEaseJob?.cancel()
    if (abs(startScale - 1.0f) <= 0.002f) {
      deck.playbackParameters = PlaybackParameters.DEFAULT
      return
    }
    tempoEaseJob =
      playerScope.launch {
        val steps = 16
        for (i in 1..steps) {
          delay(500L)
          if (activeDeck != deck || isCrossfading) return@launch
          val t = i.toFloat() / steps.toFloat()
          val speed = startScale + (1.0f - startScale) * t
          deck.playbackParameters = PlaybackParameters(speed, 1.0f)
        }
        if (activeDeck == deck) {
          deck.playbackParameters = PlaybackParameters.DEFAULT
        }
      }
  }

  private fun abortCrossfadeRestoreActive() {
    processorA.clearEffect()
    processorB.clearEffect()
    standbyDeck.playWhenReady = false
    standbyDeck.playbackParameters = PlaybackParameters.DEFAULT
    standbyDeck.seekTo(preloadedStartPositionMs)
    standbyDeck.volume = 0f
    activeDeck.volume = 1.0f * duckMultiplier
    abortCrossfadeStateOnly()
  }

  private fun resetAllEffectsAndTempo() {
    processorA.clearEffect()
    processorB.clearEffect()
    deckA.playbackParameters = PlaybackParameters.DEFAULT
    deckB.playbackParameters = PlaybackParameters.DEFAULT
  }

  private fun abortCrossfadeStateOnly() {
    isCrossfading = false
    crossfadeIncomingIndex = C.INDEX_UNSET
    crossfadeElapsedMs = 0L
    crossfadeTotalMs = 0L
    activeCrossfadeStyle = TransitionStyle.PLAIN_FALLBACK
    activeIncomingTempoScale = 1.0f
    activeApplyBassSwap = false
    CrossfadeStatusStore.clearCrossfade()
  }

  private fun logTransitionHistory(
    outgoingTitle: String,
    incomingTitle: String,
    styledPlan: StyledTransitionPlan,
    actualFadeMs: Long,
    actualOutMs: Long,
    actualInMs: Long,
  ) {
    val compat = styledPlan.compatibility
    val outGenre = cachedCurrentTag?.effectiveGenre?.ifBlank { compat.styleA } ?: compat.styleA
    val outMood = cachedCurrentTag?.effectiveMood?.ifBlank { compat.moodA } ?: compat.moodA
    val inGenre = cachedNextTag?.effectiveGenre?.ifBlank { compat.styleB } ?: compat.styleB
    val inMood = cachedNextTag?.effectiveMood?.ifBlank { compat.moodB } ?: compat.moodB

    val outMeta = formatTrackAnalysisMeta(cachedCurrentAnalysis, outGenre)
    val inMeta = formatTrackAnalysisMeta(cachedNextAnalysis, inGenre)
    val stretchPct = (styledPlan.incomingTempoScale - 1f) * 100f

    playerScope.launch(Dispatchers.IO) {
      historyDao.insert(
        TransitionHistoryEntity(
          timestampMs = System.currentTimeMillis(),
          outgoingTitle = outgoingTitle,
          outgoingMeta = outMeta,
          incomingTitle = incomingTitle,
          incomingMeta = inMeta,
          totalScore = compat.totalScore,
          bpmScore = compat.bpmScore,
          keyScore = compat.keyScore,
          energyScore = compat.energyScore,
          genreScore = compat.genreScore,
          moodScore = compat.moodScore,
          chosenStyle = styledPlan.style.name,
          styleLabel = styledPlan.styleLabel,
          appliedStretchPct = stretchPct,
          fadeDurationMs = actualFadeMs,
          outPointMs = actualOutMs,
          inPointMs = actualInMs,
          notes = styledPlan.notes,
          outgoingGenre = outGenre,
          outgoingMood = outMood,
          incomingGenre = inGenre,
          incomingMood = inMood,
          instrumentSummary = compat.instrumentSummary,
        )
      )
      historyDao.trimOldEntries()
    }
  }

  private fun formatTrackAnalysisMeta(
    analysis: SongAnalysisEntity?,
    styleOrGenre: String,
  ): String {
    if (analysis == null || analysis.bpm <= 0f) {
      return if (styleOrGenre.isNotBlank()) "Unanalyzed • $styleOrGenre" else "Unanalyzed"
    }
    val bpmLabel = "${analysis.bpm.roundToInt()} BPM"
    val keyLabel = analysis.musicalKey.ifBlank { "?" }
    return listOf(bpmLabel, keyLabel, styleOrGenre).filter { it.isNotBlank() }.joinToString(" • ")
  }

  private fun applyDeckVolumes() {
    if (isCrossfading) {
      val progress =
        if (crossfadeTotalMs > 0L) (crossfadeElapsedMs.toFloat() / crossfadeTotalMs.toFloat()).coerceIn(0f, 1f)
        else 0f
      val gains = CrossfadeMath.equalPowerGains(progress)
      activeDeck.volume = gains.outgoingGain * duckMultiplier
      standbyDeck.volume = gains.incomingGain * duckMultiplier
    } else {
      activeDeck.volume = 1.0f * duckMultiplier
      standbyDeck.volume = 0f
    }
  }

  private fun onActiveDeckEnded() {
    if (isCrossfading) {
      completeCrossfade()
      return
    }
    val nextIdx =
      CrossfadeMath.resolveNextIndex(
        currentIndex = currentIndex,
        queueSize = playlist.size,
        shuffleEnabled = shuffleEnabled,
        shuffleOrder = shuffleOrder,
        repeatMode = repeatMode,
      )
    if (nextIdx == -1) {
      playWhenReady = false
      stopMonitor()
      audioFocusController.abandonFocus()
      CrossfadeStatusStore.clearCrossfade()
      AnalysisPriorityStore.updatePlaybackActive(false)
      AnalysisScheduler.scheduleIfIdle(appContext, analyzeOnlyWhileCharging)
      invalidateState()
    } else {
      jumpToIndex(nextIdx, 0L)
    }
  }

  private fun getEffectiveDurationMs(deck: ExoPlayer, index: Int): Long {
    val playerDur = deck.duration
    if (playerDur != C.TIME_UNSET && playerDur > 0L) return playerDur
    return playlist.getOrNull(index)?.item?.mediaMetadata?.extras?.getLong("d", 0L) ?: 0L
  }

  private fun startMonitor() {
    handler.removeCallbacks(monitorRunnable)
    handler.post(monitorRunnable)
  }

  private fun stopMonitor() {
    handler.removeCallbacks(monitorRunnable)
  }

  private fun createDeckPlayer(processor: DeckDspAudioProcessor): ExoPlayer {
    val renderersFactory =
      object : DefaultRenderersFactory(appContext) {
        override fun buildAudioSink(
          context: Context,
          enableFloatOutput: Boolean,
          enableAudioTrackPlaybackParams: Boolean,
        ): AudioSink {
          return DefaultAudioSink.Builder(context)
            .setAudioProcessors(arrayOf(processor))
            .build()
        }
      }

    val loadControl =
      DefaultLoadControl.Builder()
        .setBufferDurationsMs(5_000, 15_000, 1_000, 2_000)
        .setTargetBufferBytes(8 * 1024 * 1024)
        .build()

    val attrs =
      AudioAttributes.Builder()
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .setUsage(C.USAGE_MEDIA)
        .build()

    return ExoPlayer.Builder(appContext, renderersFactory)
      .setLoadControl(loadControl)
      .setAudioAttributes(attrs, false)
      .setHandleAudioBecomingNoisy(false)
      .setWakeMode(C.WAKE_MODE_LOCAL)
      .build()
  }

  private fun createDeckListener(isDeckA: Boolean): Player.Listener =
    object : Player.Listener {
      override fun onPlaybackStateChanged(playbackState: Int) {
        val isActive = (isDeckA == activeDeckIsA)
        if (!isActive) return

        if (playbackState == Player.STATE_READY) {
          consecutivePlaybackErrors = 0
        }
        if (playbackState == Player.STATE_ENDED) {
          onActiveDeckEnded()
        } else {
          invalidateState()
        }
      }

      override fun onIsPlayingChanged(isPlaying: Boolean) {
        val isActive = (isDeckA == activeDeckIsA)
        if (isActive) {
          invalidateState()
        }
      }

      override fun onPlayerError(error: PlaybackException) {
        handleDeckPlaybackError(isDeckA = isDeckA)
      }
    }

  private fun handleDeckPlaybackError(isDeckA: Boolean) {
    val isActive = (isDeckA == activeDeckIsA)
    if (!isActive) {
      val failedItem = playlist.getOrNull(preloadedIndex)?.item
      val failedId = failedItem?.mediaId
      if (!failedId.isNullOrBlank()) {
        brokenMediaIds.add(failedId)
      }
      val failedTitle = failedItem?.mediaMetadata?.title?.toString() ?: "next track"
      if (isCrossfading) {
        abortCrossfadeRestoreActive()
      }
      preloadedIndex = C.INDEX_UNSET
      preloadedStartPositionMs = 0L
      standbyDeck.stop()
      standbyDeck.clearMediaItems()
      standbyDeck.volume = 0f
      CrossfadeStatusStore.update {
        it.copy(
          preloadedNextTitle = null,
          lastErrorMessage = "Skipped \"$failedTitle\": file missing or unreadable",
        )
      }
      return
    }

    val failedEntry = playlist.getOrNull(currentIndex)
    val failedTitle = failedEntry?.item?.mediaMetadata?.title?.toString() ?: "Track"
    failedEntry?.item?.mediaId?.let { brokenMediaIds.add(it) }

    consecutivePlaybackErrors++
    planLookupJob?.cancel()
    tempoEaseJob?.cancel()
    abortCrossfadeStateOnly()
    resetAllEffectsAndTempo()

    val nextIdx =
      if (repeatMode == Player.REPEAT_MODE_ONE) {
        if (playlist.size > 1) (currentIndex + 1) % playlist.size else -1
      } else {
        CrossfadeMath.resolveNextIndex(
          currentIndex = currentIndex,
          queueSize = playlist.size,
          shuffleEnabled = shuffleEnabled,
          shuffleOrder = shuffleOrder,
          repeatMode = repeatMode,
        )
      }

    val canAdvance =
      consecutivePlaybackErrors < MAX_CONSECUTIVE_ERRORS &&
        nextIdx != -1 &&
        nextIdx != currentIndex &&
        playlist.getOrNull(nextIdx)?.item?.mediaId !in brokenMediaIds

    if (canAdvance) {
      CrossfadeStatusStore.update {
        it.copy(lastErrorMessage = "Skipped \"$failedTitle\": file missing or unreadable")
      }
      jumpToIndex(nextIdx, 0L)
    } else {
      playWhenReady = false
      stopMonitor()
      activeDeck.stop()
      standbyDeck.stop()
      audioFocusController.abandonFocus()
      AnalysisPriorityStore.updatePlaybackActive(false)
      AnalysisScheduler.scheduleIfIdle(appContext, analyzeOnlyWhileCharging)
      val msg =
        if (consecutivePlaybackErrors >= MAX_CONSECUTIVE_ERRORS) {
          "Playback paused: multiple audio files missing or corrupted"
        } else {
          "Cannot play \"$failedTitle\": file missing or unreadable"
        }
      CrossfadeStatusStore.update { it.copy(lastErrorMessage = msg) }
      invalidateState()
    }
  }

  private fun persistPlaybackSnapshot(useDetachedIo: Boolean = false) {
    lastSnapshotPersistRealtimeMs = SystemClock.elapsedRealtime()
    val songIds = playlist.mapNotNull { it.item.mediaId.toLongOrNull() }
    val idx = currentIndex
    val pos =
      if (playlist.isEmpty() || idx !in playlist.indices) 0L
      else activeDeck.currentPosition.coerceAtLeast(0L)
    val shuffle = shuffleEnabled
    val repeat = repeatMode

    val targetScope =
      if (useDetachedIo) CoroutineScope(SupervisorJob() + Dispatchers.IO) else playerScope
    targetScope.launch(Dispatchers.IO) {
      try {
        snapshotRepository.saveSnapshot(
          queueSongIds = songIds,
          currentIndex = idx,
          positionMs = pos,
          shuffleEnabled = shuffle,
          repeatMode = repeat,
        )
      } catch (_: Throwable) {}
    }
  }

  companion object {
    private const val MONITOR_INTERVAL_MS = 150L
    private const val FADE_TICK_INTERVAL_MS = 50L
    private const val MIN_TRIGGER_REMAINING_MS = 950L
    private const val SNAPSHOT_PERSIST_INTERVAL_MS = 8_000L
    private const val MAX_CONSECUTIVE_ERRORS = 5

    private val AVAILABLE_COMMANDS =
      Player.Commands.Builder()
        .addAll(
          Player.COMMAND_PLAY_PAUSE,
          Player.COMMAND_PREPARE,
          Player.COMMAND_STOP,
          Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
          Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
          Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
          Player.COMMAND_SEEK_TO_PREVIOUS,
          Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
          Player.COMMAND_SEEK_TO_NEXT,
          Player.COMMAND_SEEK_TO_MEDIA_ITEM,
          Player.COMMAND_SET_SHUFFLE_MODE,
          Player.COMMAND_SET_REPEAT_MODE,
          Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
          Player.COMMAND_GET_TIMELINE,
          Player.COMMAND_GET_METADATA,
          Player.COMMAND_SET_MEDIA_ITEM,
          Player.COMMAND_CHANGE_MEDIA_ITEMS,
          Player.COMMAND_RELEASE,
        )
        .build()
  }
}
