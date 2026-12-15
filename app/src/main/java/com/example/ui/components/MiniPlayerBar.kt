package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.player.CrossfadeStatus
import com.example.player.PlaybackUiState

@Composable
fun MiniPlayerBar(
  state: PlaybackUiState,
  crossfadeStatus: CrossfadeStatus,
  onExpand: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onSkipNext: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val track = state.currentTrack ?: return
  val colors = MaterialTheme.colorScheme
  val progress =
    if (state.durationMs > 0L) {
      (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
      0f
    }

  Surface(
    color = colors.surfaceContainerLow,
    border = androidx.compose.foundation.BorderStroke(0.75.dp, colors.outlineVariant),
    shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
    modifier =
      modifier
        .fillMaxWidth()
        .clickable(onClick = onExpand)
        .testTag("mini_player_bar"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      LinearProgressIndicator(
        progress = { progress },
        modifier = Modifier.fillMaxWidth().height(2.5.dp),
        color = if (crossfadeStatus.isCrossfading) colors.secondary else colors.primary,
        trackColor = colors.outlineVariant,
      )

      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        ArtworkThumbnail(
          artUri = track.albumArtUri,
          contentDescription = track.album,
          modifier = Modifier.size(44.dp),
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = track.title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text =
              if (crossfadeStatus.isCrossfading && crossfadeStatus.incomingTitle.isNotEmpty()) {
                if (crossfadeStatus.isPhraseAligned) {
                  "Phrase mix → ${crossfadeStatus.incomingTitle}"
                } else {
                  "Mixing → ${crossfadeStatus.incomingTitle}"
                }
              } else {
                track.artist
              },
            style = MaterialTheme.typography.bodySmall,
            color =
              if (crossfadeStatus.isCrossfading) colors.secondary
              else colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        IconButton(
          onClick = onTogglePlayPause,
          modifier = Modifier.size(48.dp).testTag("mini_play_pause_button"),
        ) {
          Icon(
            imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            contentDescription = if (state.isPlaying) "Pause" else "Play",
            tint = colors.onSurface,
          )
        }

        IconButton(
          onClick = onSkipNext,
          modifier = Modifier.size(48.dp).testTag("mini_next_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.SkipNext,
            contentDescription = "Next track",
            tint = colors.onSurface,
          )
        }
      }
    }
  }
}
