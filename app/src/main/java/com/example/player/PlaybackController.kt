package com.example.player

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.data.db.SongEntity
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

data class PlaybackUiState(
  val isConnected: Boolean = false,
  val currentTrack: QueueTrack? = null,
  val queue: List<QueueTrack> = emptyList(),
  val currentIndex: Int = -1,
  val isPlaying: Boolean = false,
  val positionMs: Long = 0L,
  val durationMs: Long = 0L,
  val shuffleEnabled: Boolean = false,
  val repeatMode: Int = Player.REPEAT_MODE_OFF,
)

class PlaybackController(context: Context) {
  private val appContext = context.applicationContext
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  private val _uiState = MutableStateFlow(PlaybackUiState())
  val uiState: StateFlow<PlaybackUiState> = _uiState.asStateFlow()

  private var controllerFuture: ListenableFuture<MediaController>? = null
  private var controller: MediaController? = null
  private var positionTickerJob: Job? = null
  private var queueHydrationJob: Job? = null

  private val playerListener =
    object : Player.Listener {
      override fun onEvents(player: Player, events: Player.Events) {
        val timelineChanged =
          events.contains(Player.EVENT_TIMELINE_CHANGED) ||
            events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)
        syncFromPlayer(player, rebuildQueue = timelineChanged)
      }

      override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        controller?.let { syncFromPlayer(it, rebuildQueue = true) }
      }

      override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        controller?.let { syncFromPlayer(it, rebuildQueue = false) }
      }

      override fun onIsPlayingChanged(isPlaying: Boolean) {
        controller?.let { syncFromPlayer(it, rebuildQueue = false) }
        if (isPlaying) startPositionTicker() else stopPositionTicker()
      }

      override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
        controller?.let { syncFromPlayer(it, rebuildQueue = false) }
      }

      override fun onRepeatModeChanged(repeatMode: Int) {
        controller?.let { syncFromPlayer(it, rebuildQueue = false) }
      }
    }

  fun connect() {
    if (controller != null || controllerFuture != null) return
    val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
    val future = MediaController.Builder(appContext, token).buildAsync()
    controllerFuture = future
    future.addListener(
      {
        try {
          val mc = future.get()
          controller = mc
          mc.addListener(playerListener)
          syncFromPlayer(mc)
          if (mc.isPlaying) startPositionTicker()
        } catch (_: Exception) {
          controllerFuture = null
        }
      },
      ContextCompat.getMainExecutor(appContext),
    )
  }

  fun disconnect() {
    queueHydrationJob?.cancel()
    stopPositionTicker()
    controller?.removeListener(playerListener)
    controller = null
    controllerFuture?.let { MediaController.releaseFuture(it) }
    controllerFuture = null
  }

  fun playSongs(songs: List<SongEntity>, startIndex: Int, shuffle: Boolean = false) {
    if (songs.isEmpty()) return
    enqueuePagedQueue(
      songs = songs,
      startIndex = startIndex,
      startPositionMs = 0L,
      shuffle = shuffle,
      repeatMode = null,
      autoPlay = true,
      onlyIfQueueEmpty = false,
    )
  }

  fun restorePausedQueue(
    songs: List<SongEntity>,
    startIndex: Int,
    startPositionMs: Long,
    shuffle: Boolean,
    repeatMode: Int,
  ) {
    if (songs.isEmpty()) return
    enqueuePagedQueue(
      songs = songs,
      startIndex = startIndex,
      startPositionMs = startPositionMs,
      shuffle = shuffle,
      repeatMode = repeatMode,
      autoPlay = false,
      onlyIfQueueEmpty = true,
    )
  }

  private fun enqueuePagedQueue(
    songs: List<SongEntity>,
    startIndex: Int,
    startPositionMs: Long,
    shuffle: Boolean,
    repeatMode: Int?,
    autoPlay: Boolean,
    onlyIfQueueEmpty: Boolean,
  ) {
    queueHydrationJob?.cancel()
    val safeIndex = startIndex.coerceIn(0, songs.lastIndex)
    val initialStart = (safeIndex - 40).coerceAtLeast(0)
    val initialEnd = (initialStart + INITIAL_WINDOW_SIZE).coerceAtMost(songs.size)
    val initialChunk = songs.subList(initialStart, initialEnd).map { it.toMediaItem() }

    withController { player ->
      if (onlyIfQueueEmpty && player.mediaItemCount > 0) return@withController
      player.shuffleModeEnabled = shuffle
      if (repeatMode != null) {
        player.repeatMode = repeatMode
      }
      player.setMediaItems(
        initialChunk,
        safeIndex - initialStart,
        startPositionMs.coerceAtLeast(0L),
      )
      player.prepare()
      if (autoPlay) {
        player.play()
      } else {
        player.pause()
      }

      if (initialStart > 0 || initialEnd < songs.size) {
        queueHydrationJob =
          scope.launch {
            var insertOffset = 0
            var cursor = 0
            while (cursor < initialStart && isActive) {
              val end = (cursor + BINDER_CHUNK_SIZE).coerceAtMost(initialStart)
              val chunk = songs.subList(cursor, end).map { it.toMediaItem() }
              player.addMediaItems(insertOffset, chunk)
              insertOffset += chunk.size
              cursor = end
              yield()
            }

            var tail = initialEnd
            while (tail < songs.size && isActive) {
              val end = (tail + BINDER_CHUNK_SIZE).coerceAtMost(songs.size)
              val chunk = songs.subList(tail, end).map { it.toMediaItem() }
              player.addMediaItems(chunk)
              tail = end
              yield()
            }
          }
      }
    }
  }

  fun togglePlayPause() {
    withController { player ->
      if (player.isPlaying) {
        player.pause()
      } else {
        if (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) {
          player.prepare()
        }
        player.play()
      }
    }
  }

  fun seekTo(positionMs: Long) {
    withController { player ->
      val clamped = positionMs.coerceAtLeast(0L)
      player.seekTo(clamped)
      _uiState.update { it.copy(positionMs = clamped) }
    }
  }

  fun skipToNext() {
    withController { player ->
      if (player.hasNextMediaItem()) {
        player.seekToNextMediaItem()
      } else if (player.mediaItemCount > 0 && player.repeatMode == Player.REPEAT_MODE_ALL) {
        player.seekTo(0, 0L)
      }
    }
  }

  fun skipToPrevious() {
    withController { player ->
      if (player.currentPosition > 3_000L || !player.hasPreviousMediaItem()) {
        player.seekTo(0L)
      } else {
        player.seekToPreviousMediaItem()
      }
    }
  }

  fun skipToQueueIndex(index: Int) {
    withController { player ->
      if (index in 0 until player.mediaItemCount) {
        player.seekTo(index, 0L)
        if (!player.isPlaying) player.play()
      }
    }
  }

  fun addToQueueNext(song: SongEntity) {
    withController { player ->
      val item = song.toMediaItem()
      if (player.mediaItemCount == 0) {
        player.setMediaItem(item)
        player.prepare()
        player.play()
      } else {
        val insertIndex = (player.currentMediaItemIndex + 1).coerceAtMost(player.mediaItemCount)
        player.addMediaItem(insertIndex, item)
      }
    }
  }

  fun addToQueueEnd(song: SongEntity) {
    withController { player ->
      val item = song.toMediaItem()
      if (player.mediaItemCount == 0) {
        player.setMediaItem(item)
        player.prepare()
        player.play()
      } else {
        player.addMediaItem(item)
      }
    }
  }

  fun removeFromQueue(index: Int) {
    withController { player ->
      if (index in 0 until player.mediaItemCount) {
        player.removeMediaItem(index)
      }
    }
  }

  fun moveQueueItem(fromIndex: Int, toIndex: Int) {
    withController { player ->
      if (
        fromIndex in 0 until player.mediaItemCount &&
          toIndex in 0 until player.mediaItemCount &&
          fromIndex != toIndex
      ) {
        player.moveMediaItem(fromIndex, toIndex)
      }
    }
  }

  fun toggleShuffle() {
    withController { player -> player.shuffleModeEnabled = !player.shuffleModeEnabled }
  }

  fun cycleRepeatMode() {
    withController { player ->
      player.repeatMode =
        when (player.repeatMode) {
          Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
          Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
          else -> Player.REPEAT_MODE_OFF
        }
    }
  }

  private inline fun withController(crossinline action: (MediaController) -> Unit) {
    val existing = controller
    if (existing != null) {
      action(existing)
      return
    }
    connect()
    controllerFuture?.addListener(
      {
        controller?.let(action)
      },
      ContextCompat.getMainExecutor(appContext),
    )
  }

  private fun syncFromPlayer(player: Player, rebuildQueue: Boolean = true) {
    val count = player.mediaItemCount
    val currentIdx = player.currentMediaItemIndex.takeIf { it in 0 until count } ?: -1
    val existingQueue = _uiState.value.queue
    val queue =
      if (!rebuildQueue && existingQueue.size == count && count > 0) {
        val currentId = player.currentMediaItem?.mediaId
        val matchesAtIdx =
          currentIdx >= 0 && existingQueue.getOrNull(currentIdx)?.songId?.toString() == currentId
        if (matchesAtIdx) {
          existingQueue
        } else {
          List(count) { idx -> player.getMediaItemAt(idx).toQueueTrack(idx) }
        }
      } else {
        List(count) { idx -> player.getMediaItemAt(idx).toQueueTrack(idx) }
      }
    val currentTrack = queue.getOrNull(currentIdx)
    val rawDuration = player.duration
    val effectiveDuration =
      when {
        rawDuration != C.TIME_UNSET && rawDuration > 0L -> rawDuration
        currentTrack != null && currentTrack.durationMs > 0L -> currentTrack.durationMs
        else -> 0L
      }

    _uiState.update {
      it.copy(
        isConnected = true,
        currentTrack = currentTrack,
        queue = queue,
        currentIndex = currentIdx,
        isPlaying = player.isPlaying,
        positionMs = player.currentPosition.coerceAtLeast(0L),
        durationMs = effectiveDuration,
        shuffleEnabled = player.shuffleModeEnabled,
        repeatMode = player.repeatMode,
      )
    }
  }

  private fun startPositionTicker() {
    if (positionTickerJob?.isActive == true) return
    positionTickerJob =
      scope.launch {
        while (isActive) {
          val player = controller
          if (player != null && player.isPlaying) {
            val rawDuration = player.duration
            val effectiveDuration =
              if (rawDuration != C.TIME_UNSET && rawDuration > 0L) rawDuration
              else _uiState.value.durationMs
            _uiState.update {
              it.copy(
                positionMs = player.currentPosition.coerceAtLeast(0L),
                durationMs = effectiveDuration,
              )
            }
          }
          delay(250L)
        }
      }
  }

  private fun stopPositionTicker() {
    positionTickerJob?.cancel()
    positionTickerJob = null
  }

  companion object {
    private const val INITIAL_WINDOW_SIZE = 120
    private const val BINDER_CHUNK_SIZE = 120
  }
}
