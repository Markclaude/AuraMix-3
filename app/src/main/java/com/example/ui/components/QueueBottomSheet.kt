package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.player.QueueTrack
import com.example.ui.theme.MonoDurationStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueBottomSheet(
  queue: List<QueueTrack>,
  currentIndex: Int,
  isPlaying: Boolean,
  onDismiss: () -> Unit,
  onSelectTrack: (Int) -> Unit,
  onMoveTrack: (Int, Int) -> Unit,
  onRemoveTrack: (Int) -> Unit,
) {
  val listState = rememberLazyListState()

  LaunchedEffect(currentIndex) {
    if (currentIndex in queue.indices) {
      listState.scrollToItem((currentIndex - 1).coerceAtLeast(0))
    }
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surface,
  ) {
    Column(modifier = Modifier.fillMaxWidth().testTag("queue_bottom_sheet")) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.queue_title),
          style = MaterialTheme.typography.titleLarge,
        )
        Text(
          text = formatTrackCount(queue.size),
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp),
        contentPadding = PaddingValues(bottom = 28.dp),
      ) {
        items(
          items = queue,
          key = { "${it.queueIndex}_${it.songId}" },
          contentType = { "queue_row" },
        ) { item ->
          val isCurrent = item.queueIndex == currentIndex
          val colors = MaterialTheme.colorScheme

          Surface(
            color = if (isCurrent) colors.primaryContainer.copy(alpha = 0.28f) else Color.Transparent,
            shape = RoundedCornerShape(12.dp),
            modifier =
              Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 2.dp),
          ) {
            Row(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .clickable { onSelectTrack(item.queueIndex) }
                  .padding(start = 8.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              ArtworkThumbnail(
                artUri = item.albumArtUri,
                contentDescription = item.album,
                modifier = Modifier.size(42.dp),
                isPlayingOverlay = isCurrent && isPlaying,
              )

              Spacer(modifier = Modifier.width(10.dp))

              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = item.title,
                  style = MaterialTheme.typography.titleSmall,
                  color = if (isCurrent) colors.primary else colors.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = item.artist,
                  style = MaterialTheme.typography.bodySmall,
                  color = colors.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }

              Text(
                text = formatDurationMs(item.durationMs),
                style = MonoDurationStyle,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(end = 4.dp),
              )

              IconButton(
                onClick = { onMoveTrack(item.queueIndex, item.queueIndex - 1) },
                enabled = item.queueIndex > 0,
                modifier = Modifier.size(40.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.ArrowUpward,
                  contentDescription = "Move up",
                  modifier = Modifier.size(18.dp),
                )
              }

              IconButton(
                onClick = { onMoveTrack(item.queueIndex, item.queueIndex + 1) },
                enabled = item.queueIndex < queue.lastIndex,
                modifier = Modifier.size(40.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.ArrowDownward,
                  contentDescription = "Move down",
                  modifier = Modifier.size(18.dp),
                )
              }

              IconButton(
                onClick = { onRemoveTrack(item.queueIndex) },
                modifier = Modifier.size(40.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Close,
                  contentDescription = "Remove from queue",
                  modifier = Modifier.size(18.dp),
                )
              }
            }
          }
        }
      }
    }
  }
}
