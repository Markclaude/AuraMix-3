package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.PlaylistSummary
import com.example.data.db.SongEntity

@Composable
fun AddToPlaylistDialog(
  song: SongEntity,
  playlists: List<PlaylistSummary>,
  onDismiss: () -> Unit,
  onSelectPlaylist: (Long) -> Unit,
  onCreatePlaylistAndAdd: (String) -> Unit,
) {
  var creatingNew by remember { mutableStateOf(playlists.isEmpty()) }
  var newName by remember { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        text = "Add \"${song.title}\" to playlist",
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    },
    text = {
      Column(modifier = Modifier.fillMaxWidth()) {
        if (creatingNew) {
          OutlinedTextField(
            value = newName,
            onValueChange = { newName = it },
            singleLine = true,
            label = { Text(stringResource(R.string.playlist_name_hint)) },
            modifier = Modifier.fillMaxWidth(),
          )
        } else {
          Row(
            modifier =
              Modifier
                .fillMaxWidth()
                .clickable { creatingNew = true }
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.Add,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
              text = stringResource(R.string.new_playlist),
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }

          HorizontalDivider()
          Spacer(modifier = Modifier.height(6.dp))

          LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp)) {
            items(playlists, key = { it.playlistId }) { playlist ->
              Row(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .clickable { onSelectPlaylist(playlist.playlistId) }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = playlist.name,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = formatTrackCount(playlist.songCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      if (creatingNew) {
        TextButton(
          onClick = { onCreatePlaylistAndAdd(newName) },
          enabled = newName.trim().isNotEmpty(),
        ) {
          Text(stringResource(R.string.create))
        }
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
    },
  )
}
