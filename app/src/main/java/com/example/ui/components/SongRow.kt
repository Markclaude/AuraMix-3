package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.SongEntity
import com.example.data.db.SongTagEntity
import com.example.ui.theme.MonoDurationStyle

@Composable
fun SongRow(
  song: SongEntity,
  isCurrentTrack: Boolean,
  isPlaying: Boolean,
  onClick: () -> Unit,
  onPlayNext: () -> Unit,
  onAddToQueue: () -> Unit,
  onAddToPlaylist: () -> Unit,
  modifier: Modifier = Modifier,
  songTag: SongTagEntity? = null,
  onEditTags: (() -> Unit)? = null,
  onRemoveFromPlaylist: (() -> Unit)? = null,
) {
  var menuExpanded by remember { mutableStateOf(false) }
  val colors = MaterialTheme.colorScheme

  Surface(
    color = if (isCurrentTrack) colors.primaryContainer.copy(alpha = 0.25f) else Color.Transparent,
    shape = RoundedCornerShape(12.dp),
    modifier =
      modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 2.dp),
  ) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .clickable(onClick = onClick)
          .padding(horizontal = 8.dp, vertical = 8.dp)
          .testTag("song_row_${song.id}"),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      ArtworkThumbnail(
        artUri = song.albumArtUri,
        contentDescription = song.album,
        modifier = Modifier.size(48.dp),
        isPlayingOverlay = isCurrentTrack && isPlaying,
      )

      Spacer(modifier = Modifier.width(12.dp))

      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = song.title,
          style = MaterialTheme.typography.titleMedium,
          color = if (isCurrentTrack) colors.primary else colors.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "${song.artist} • ${song.album}",
          style = MaterialTheme.typography.bodySmall,
          color = colors.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (songTag != null) {
          val genre = songTag.effectiveGenre
          val mood = songTag.effectiveMood
          val tagLine = listOf(genre, mood).filter { it.isNotBlank() }.joinToString(" • ")
          if (tagLine.isNotEmpty()) {
            val editedSuffix = if (songTag.isUserCorrected) " • Edited" else ""
            Text(
              text = "$tagLine$editedSuffix",
              style = MaterialTheme.typography.labelSmall,
              color = if (songTag.isUserCorrected) colors.primary else colors.secondary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }

      Spacer(modifier = Modifier.width(8.dp))

      Text(
        text = formatDurationMs(song.durationMs),
        style = MonoDurationStyle,
        color = if (isCurrentTrack) colors.primary else colors.onSurfaceVariant,
      )

      Box {
        IconButton(
          onClick = { menuExpanded = true },
          modifier = Modifier.size(48.dp).testTag("song_menu_${song.id}"),
        ) {
          Icon(
            imageVector = Icons.Rounded.MoreVert,
            contentDescription = "Track options for ${song.title}",
            tint = colors.onSurfaceVariant,
          )
        }

        DropdownMenu(
          expanded = menuExpanded,
          onDismissRequest = { menuExpanded = false },
        ) {
          DropdownMenuItem(
            text = { Text("Play next") },
            leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null) },
            onClick = {
              menuExpanded = false
              onPlayNext()
            },
          )
          DropdownMenuItem(
            text = { Text("Add to queue") },
            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null) },
            onClick = {
              menuExpanded = false
              onAddToQueue()
            },
          )
          DropdownMenuItem(
            text = { Text("Add to playlist") },
            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null) },
            onClick = {
              menuExpanded = false
              onAddToPlaylist()
            },
          )
          if (onEditTags != null) {
            DropdownMenuItem(
              text = { Text(stringResource(R.string.edit_tags)) },
              leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
              onClick = {
                menuExpanded = false
                onEditTags()
              },
            )
          }
          if (onRemoveFromPlaylist != null) {
            DropdownMenuItem(
              text = { Text("Remove from playlist") },
              leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
              onClick = {
                menuExpanded = false
                onRemoveFromPlaylist()
              },
            )
          }
        }
      }
    }
  }
}
