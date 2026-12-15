package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.example.R
import com.example.data.settings.MixSettings
import com.example.player.CrossfadeStatus
import com.example.player.PlaybackUiState
import com.example.ui.components.AlbumFallbackThumbnail
import com.example.ui.components.formatDurationMs
import com.example.ui.theme.MonoDurationStyle

@Composable
fun NowPlayingScreen(
  state: PlaybackUiState,
  crossfadeStatus: CrossfadeStatus,
  mixSettings: MixSettings,
  activeGenre: String = "",
  activeMood: String = "",
  onCollapse: () -> Unit,
  onOpenQueue: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onSeekTo: (Long) -> Unit,
  onSkipPrevious: () -> Unit,
  onSkipNext: () -> Unit,
  onToggleShuffle: () -> Unit,
  onCycleRepeat: () -> Unit,
  onOpenTransitionDebug: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler { onCollapse() }

  val track = state.currentTrack
  val colors = MaterialTheme.colorScheme
  val durationMs = state.durationMs.coerceAtLeast(1L)

  var isDragging by remember { mutableStateOf(false) }
  var dragProgressMs by remember { mutableFloatStateOf(0f) }

  val sliderValue =
    if (isDragging) dragProgressMs
    else state.positionMs.coerceIn(0L, durationMs).toFloat()

  Surface(
    color = colors.background,
    modifier = modifier.fillMaxSize().testTag("now_playing_screen"),
  ) {
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .background(
            Brush.verticalGradient(
              colorStops =
                arrayOf(
                  0.0f to colors.primaryContainer.copy(alpha = 0.24f),
                  0.38f to colors.background,
                  1.0f to colors.background,
                )
            )
          )
          .safeDrawingPadding()
          .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
      Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
      ) {
        // Top header bar
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          IconButton(
            onClick = onCollapse,
            modifier = Modifier.size(48.dp).testTag("now_playing_collapse_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.KeyboardArrowDown,
              contentDescription = "Collapse player",
              modifier = Modifier.size(30.dp),
            )
          }

          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
              text = stringResource(R.string.now_playing_title).uppercase(),
              style = MaterialTheme.typography.labelMedium,
              color = colors.onSurfaceVariant,
            )
            if (state.queue.isNotEmpty() && state.currentIndex >= 0) {
              Text(
                text = "${state.currentIndex + 1} / ${state.queue.size}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant.copy(alpha = 0.75f),
              )
            }
          }

          Row {
            IconButton(
              onClick = onOpenTransitionDebug,
              modifier = Modifier.size(48.dp).testTag("now_playing_debug_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = "Transition debug log",
                tint = colors.onSurfaceVariant,
              )
            }
            IconButton(
              onClick = onOpenQueue,
              modifier = Modifier.size(48.dp).testTag("now_playing_queue_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                contentDescription = "Open playback queue",
              )
            }
          }
        }

        // Album artwork
        Box(
          modifier = Modifier.weight(1f).fillMaxWidth(),
          contentAlignment = Alignment.Center,
        ) {
          AlbumFallbackThumbnail(
            artUri = track?.albumArtUri,
            contentDescription = track?.album,
            shape = RoundedCornerShape(24.dp),
            decodeSizePx = 640,
            modifier =
              Modifier
                .widthIn(max = 330.dp)
                .fillMaxWidth(0.86f)
                .aspectRatio(1f)
                .shadow(16.dp, RoundedCornerShape(24.dp)),
          )
        }

        // Track title, artist, seekbar, transport controls
        Column(
          modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Text(
            text = track?.title ?: "Nothing playing",
            style = MaterialTheme.typography.headlineMedium,
            color = colors.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text =
              if (track != null) "${track.artist} • ${track.album}"
              else "Pick a track to start listening",
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )

          val auraLabel = listOf(activeMood, activeGenre).filter { it.isNotBlank() }.joinToString(" • ")
          if (auraLabel.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
              color = colors.primaryContainer.copy(alpha = 0.65f),
              border = androidx.compose.foundation.BorderStroke(0.75.dp, colors.primary.copy(alpha = 0.35f)),
              shape = RoundedCornerShape(999.dp),
              modifier = Modifier.testTag("now_playing_aura_badge"),
            ) {
              Text(
                text = "Aura: $auraLabel",
                style = MaterialTheme.typography.labelMedium,
                color = colors.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
              )
            }
          }

          Spacer(modifier = Modifier.height(12.dp))

          if (crossfadeStatus.isCrossfading && crossfadeStatus.incomingTitle.isNotEmpty()) {
            Surface(
              color = colors.secondaryContainer.copy(alpha = 0.6f),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth().testTag("crossfade_status_banner"),
            ) {
              Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(
                  text =
                    if (crossfadeStatus.isPhraseAligned) {
                      "Phrase mix → ${crossfadeStatus.incomingTitle}"
                    } else {
                      "Mixing → ${crossfadeStatus.incomingTitle}"
                    },
                  style = MaterialTheme.typography.labelLarge,
                  color = colors.onSecondaryContainer,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                if (crossfadeStatus.mixDetailLabel.isNotBlank()) {
                  Spacer(modifier = Modifier.height(2.dp))
                  val pointsSuffix =
                    if (crossfadeStatus.isPhraseAligned) {
                      " • Out ${formatDurationMs(crossfadeStatus.plannedOutPointMs)} → In ${formatDurationMs(crossfadeStatus.plannedInPointMs)}"
                    } else {
                      ""
                    }
                  Text(
                    text = "${crossfadeStatus.mixDetailLabel}$pointsSuffix",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSecondaryContainer.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(
                  progress = { crossfadeStatus.progress },
                  modifier = Modifier.fillMaxWidth().height(4.dp),
                  color = colors.secondary,
                  trackColor = colors.surfaceContainerHighest,
                )
              }
            }
          } else if (mixSettings.autoMixEnabled && !crossfadeStatus.preloadedNextTitle.isNullOrBlank()) {
            Surface(
              color = colors.surfaceContainerLow,
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier.testTag("preloaded_next_chip"),
            ) {
              val detailText =
                if (crossfadeStatus.isPhraseAligned) {
                  val scorePrefix =
                    if (crossfadeStatus.compatibilityScore > 0) "${crossfadeStatus.compatibilityScore}/100 • "
                    else ""
                  val stylePart = crossfadeStatus.transitionStyleLabel.ifBlank { crossfadeStatus.mixDetailLabel }
                  "$scorePrefix$stylePart • Out ${formatDurationMs(crossfadeStatus.plannedOutPointMs)} → In ${formatDurationMs(crossfadeStatus.plannedInPointMs)}"
                } else {
                  "${mixSettings.maxTransitionSeconds}s plain fade"
                }
              Text(
                text = "Up next: ${crossfadeStatus.preloadedNextTitle} • $detailText",
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
              )
            }
          }

          Spacer(modifier = Modifier.height(10.dp))

          Slider(
            value = sliderValue,
            onValueChange = { newValue ->
              isDragging = true
              dragProgressMs = newValue
            },
            onValueChangeFinished = {
              onSeekTo(dragProgressMs.toLong())
              isDragging = false
            },
            valueRange = 0f..durationMs.toFloat(),
            colors =
              SliderDefaults.colors(
                thumbColor = colors.primary,
                activeTrackColor = colors.primary,
                inactiveTrackColor = colors.surfaceContainerHighest,
              ),
            modifier = Modifier.fillMaxWidth().testTag("now_playing_seek_bar"),
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = formatDurationMs(sliderValue.toLong()),
              style = MonoDurationStyle,
              color = colors.onSurfaceVariant,
            )
            Text(
              text = formatDurationMs(state.durationMs),
              style = MonoDurationStyle,
              color = colors.onSurfaceVariant,
            )
          }

          Spacer(modifier = Modifier.height(16.dp))

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            IconButton(
              onClick = onToggleShuffle,
              modifier = Modifier.size(48.dp).testTag("shuffle_toggle_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Shuffle,
                contentDescription = "Shuffle",
                tint =
                  if (state.shuffleEnabled) colors.primary
                  else colors.onSurfaceVariant,
              )
            }

            IconButton(
              onClick = onSkipPrevious,
              modifier = Modifier.size(56.dp).testTag("previous_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.SkipPrevious,
                contentDescription = "Previous track",
                modifier = Modifier.size(34.dp),
              )
            }

            FilledIconButton(
              onClick = onTogglePlayPause,
              shape = CircleShape,
              colors =
                IconButtonDefaults.filledIconButtonColors(
                  containerColor = colors.primary,
                  contentColor = colors.onPrimary,
                ),
              modifier = Modifier.size(68.dp).testTag("now_playing_play_pause_button"),
            ) {
              Icon(
                imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (state.isPlaying) "Pause" else "Play",
                modifier = Modifier.size(36.dp),
              )
            }

            IconButton(
              onClick = onSkipNext,
              modifier = Modifier.size(56.dp).testTag("next_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.SkipNext,
                contentDescription = "Next track",
                modifier = Modifier.size(34.dp),
              )
            }

            IconButton(
              onClick = onCycleRepeat,
              modifier = Modifier.size(48.dp).testTag("repeat_toggle_button"),
            ) {
              val repeatIcon =
                if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne
                else Icons.Rounded.Repeat
              val repeatTint =
                if (state.repeatMode != Player.REPEAT_MODE_OFF) colors.primary
                else colors.onSurfaceVariant
              Icon(
                imageVector = repeatIcon,
                contentDescription = "Cycle repeat mode",
                tint = repeatTint,
              )
            }
          }

          Spacer(modifier = Modifier.height(14.dp))
        }
      }
    }
  }
}
