package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.analysis.TagCatalog
import com.example.data.db.SongEntity
import com.example.data.db.SongTagEntity

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditTagsDialog(
  song: SongEntity,
  currentTag: SongTagEntity?,
  onDismiss: () -> Unit,
  onSave: (userGenre: String?, userMood: String?) -> Unit,
) {
  val autoGenre = currentTag?.autoGenre.orEmpty().ifBlank { song.genre }
  val autoMood = currentTag?.autoMood.orEmpty()

  var genreInput by remember(song.id, currentTag) {
    mutableStateOf(currentTag?.effectiveGenre.orEmpty().ifBlank { song.genre })
  }
  var moodInput by remember(song.id, currentTag) {
    mutableStateOf(currentTag?.effectiveMood.orEmpty())
  }

  val colors = MaterialTheme.colorScheme

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Column {
        Text(
          text = "Edit Genre & Mood",
          style = MaterialTheme.typography.titleLarge,
        )
        Text(
          text = "${song.title} • ${song.artist}",
          style = MaterialTheme.typography.bodySmall,
          color = colors.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    },
    text = {
      Column(
        modifier =
          Modifier
            .fillMaxWidth()
            .heightIn(max = 420.dp)
            .verticalScroll(rememberScrollState()),
      ) {
        val autoSourceLabel =
          when {
            autoGenre.isNotBlank() && autoMood.isNotBlank() -> {
              val genreOrigin =
                if (currentTag?.isGenreFromMetadata == true) "file tag" else "audio features"
              "Auto-detected: $autoGenre ($genreOrigin) • $autoMood"
            }
            else -> "Waiting for background analysis — manual tags save immediately."
          }
        Text(
          text = autoSourceLabel,
          style = MaterialTheme.typography.bodySmall,
          color = colors.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
          text = "Genre",
          style = MaterialTheme.typography.labelLarge,
          color = colors.primary,
        )
        Spacer(modifier = Modifier.height(6.dp))
        OutlinedTextField(
          value = genreInput,
          onValueChange = { genreInput = it },
          singleLine = true,
          label = { Text("Genre tag") },
          modifier = Modifier.fillMaxWidth().testTag("edit_genre_input"),
        )
        Spacer(modifier = Modifier.height(6.dp))
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          TagCatalog.CANONICAL_GENRES.forEach { preset ->
            FilterChip(
              selected = genreInput.trim().equals(preset, ignoreCase = true),
              onClick = { genreInput = preset },
              label = { Text(preset) },
            )
          }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
          text = "Mood",
          style = MaterialTheme.typography.labelLarge,
          color = colors.secondary,
        )
        Spacer(modifier = Modifier.height(6.dp))
        OutlinedTextField(
          value = moodInput,
          onValueChange = { moodInput = it },
          singleLine = true,
          label = { Text("Mood tag") },
          modifier = Modifier.fillMaxWidth().testTag("edit_mood_input"),
        )
        Spacer(modifier = Modifier.height(6.dp))
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          TagCatalog.CANONICAL_MOODS.forEach { preset ->
            FilterChip(
              selected = moodInput.trim().equals(preset, ignoreCase = true),
              onClick = { moodInput = preset },
              label = { Text(preset) },
            )
          }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Text(
          text = "Manual edits are remembered permanently and will not be overwritten on re-scan.",
          style = MaterialTheme.typography.labelSmall,
          color = colors.onSurfaceVariant,
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val cleanGenre = genreInput.trim().takeIf { it.isNotEmpty() }
          val cleanMood = moodInput.trim().takeIf { it.isNotEmpty() }
          onSave(cleanGenre, cleanMood)
        },
        enabled = genreInput.trim().isNotEmpty() || moodInput.trim().isNotEmpty(),
        modifier = Modifier.testTag("save_tags_button"),
      ) {
        Text(stringResource(R.string.save))
      }
    },
    dismissButton = {
      if (currentTag?.isUserCorrected == true) {
        TextButton(
          onClick = { onSave(null, null) },
          modifier = Modifier.testTag("reset_tags_button"),
        ) {
          Text("Reset to Auto")
        }
      } else {
        TextButton(onClick = onDismiss) {
          Text(stringResource(R.string.cancel))
        }
      }
    },
  )
}
