package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.TransitionHistoryEntity
import com.example.player.UpcomingTransitionPreview
import com.example.ui.components.formatDurationMs
import com.example.ui.theme.MonoDurationStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@Composable
fun TransitionDebugScreen(
  upcomingPreview: UpcomingTransitionPreview?,
  recentTransitions: List<TransitionHistoryEntity>,
  onBack: () -> Unit,
  onClearHistory: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler { onBack() }
  val colors = MaterialTheme.colorScheme

  Surface(
    color = colors.background,
    modifier = modifier.fillMaxSize().testTag("transition_debug_screen"),
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxSize()
          .safeDrawingPadding()
          .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onBack,
          modifier = Modifier.size(48.dp).testTag("debug_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "Back",
          )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "Transition Debug",
          style = MaterialTheme.typography.headlineMedium,
          modifier = Modifier.weight(1f),
        )
        if (recentTransitions.isNotEmpty()) {
          IconButton(
            onClick = onClearHistory,
            modifier = Modifier.size(48.dp).testTag("debug_clear_history_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.DeleteOutline,
              contentDescription = "Clear transition history",
              tint = colors.onSurfaceVariant,
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(8.dp))

      LazyColumn(
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
      ) {
        if (upcomingPreview != null) {
          item(key = "upcoming_preview") {
            TransitionDetailCard(
              badge = "UPCOMING NEXT MIX",
              timestampLabel = null,
              outgoingTitle = upcomingPreview.outgoingTitle,
              outgoingMeta = upcomingPreview.outgoingMeta,
              incomingTitle = upcomingPreview.incomingTitle,
              incomingMeta = upcomingPreview.incomingMeta,
              totalScore = upcomingPreview.totalScore,
              bpmScore = upcomingPreview.bpmScore,
              keyScore = upcomingPreview.keyScore,
              energyScore = upcomingPreview.energyScore,
              genreScore = upcomingPreview.genreScore,
              moodScore = upcomingPreview.moodScore,
              styleLabel = upcomingPreview.styleLabel,
              appliedStretchPct = upcomingPreview.appliedStretchPct,
              fadeDurationMs = upcomingPreview.fadeDurationMs,
              outPointMs = upcomingPreview.outPointMs,
              inPointMs = upcomingPreview.inPointMs,
              notes = upcomingPreview.notes,
              outgoingGenre = upcomingPreview.outgoingGenre,
              outgoingMood = upcomingPreview.outgoingMood,
              incomingGenre = upcomingPreview.incomingGenre,
              incomingMood = upcomingPreview.incomingMood,
              instrumentSummary = upcomingPreview.instrumentSummary,
              highlighted = true,
            )
          }
        }

        if (recentTransitions.isEmpty()) {
          item(key = "empty_history") {
            Box(
              modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp),
              contentAlignment = Alignment.Center,
            ) {
              Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                  imageVector = Icons.Rounded.GraphicEq,
                  contentDescription = null,
                  tint = colors.onSurfaceVariant,
                  modifier = Modifier.size(40.dp),
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                  text = "No automatic transitions recorded yet",
                  style = MaterialTheme.typography.titleMedium,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                  text = "Play songs with Auto-Mix enabled to inspect compatibility scores and chosen styles here.",
                  style = MaterialTheme.typography.bodySmall,
                  color = colors.onSurfaceVariant,
                )
              }
            }
          }
        } else {
          item(key = "history_header") {
            Text(
              text = "Recent Transitions (${recentTransitions.size})",
              style = MaterialTheme.typography.titleSmall,
              color = colors.onSurfaceVariant,
              modifier = Modifier.padding(top = 4.dp),
            )
          }
          items(recentTransitions, key = { it.id }) { item ->
            TransitionDetailCard(
              badge = null,
              timestampLabel = formatTimeOnly(item.timestampMs),
              outgoingTitle = item.outgoingTitle,
              outgoingMeta = item.outgoingMeta,
              incomingTitle = item.incomingTitle,
              incomingMeta = item.incomingMeta,
              totalScore = item.totalScore,
              bpmScore = item.bpmScore,
              keyScore = item.keyScore,
              energyScore = item.energyScore,
              genreScore = item.genreScore,
              moodScore = item.moodScore,
              styleLabel = item.styleLabel,
              appliedStretchPct = item.appliedStretchPct,
              fadeDurationMs = item.fadeDurationMs,
              outPointMs = item.outPointMs,
              inPointMs = item.inPointMs,
              notes = item.notes,
              outgoingGenre = item.outgoingGenre,
              outgoingMood = item.outgoingMood,
              incomingGenre = item.incomingGenre,
              incomingMood = item.incomingMood,
              instrumentSummary = item.instrumentSummary,
              highlighted = false,
            )
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TransitionDetailCard(
  badge: String?,
  timestampLabel: String?,
  outgoingTitle: String,
  outgoingMeta: String,
  incomingTitle: String,
  incomingMeta: String,
  totalScore: Int,
  bpmScore: Int,
  keyScore: Int,
  energyScore: Int,
  genreScore: Int,
  moodScore: Int,
  styleLabel: String,
  appliedStretchPct: Float,
  fadeDurationMs: Long,
  outPointMs: Long,
  inPointMs: Long,
  notes: String,
  outgoingGenre: String,
  outgoingMood: String,
  incomingGenre: String,
  incomingMood: String,
  instrumentSummary: String,
  highlighted: Boolean,
) {
  val colors = MaterialTheme.colorScheme
  val scoreContainer =
    when {
      totalScore >= 68 -> colors.secondaryContainer
      totalScore >= 40 -> colors.primaryContainer
      totalScore > 0 -> colors.errorContainer
      else -> colors.surfaceContainerHighest
    }
  val scoreContent =
    when {
      totalScore >= 68 -> colors.onSecondaryContainer
      totalScore >= 40 -> colors.onPrimaryContainer
      totalScore > 0 -> colors.onErrorContainer
      else -> colors.onSurfaceVariant
    }

  Surface(
    color = if (highlighted) colors.surfaceContainer else colors.surfaceContainerLow,
    shape = RoundedCornerShape(16.dp),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (badge != null) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Rounded.AutoAwesome,
              contentDescription = null,
              tint = colors.secondary,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = badge,
              style = MaterialTheme.typography.labelMedium,
              color = colors.secondary,
            )
          }
        } else {
          Text(
            text = timestampLabel.orEmpty(),
            style = MonoDurationStyle,
            color = colors.onSurfaceVariant,
          )
        }

        Surface(
          color = scoreContainer,
          shape = RoundedCornerShape(8.dp),
        ) {
          Text(
            text = if (totalScore > 0) "Score $totalScore / 100" else "Fallback",
            style = MaterialTheme.typography.labelMedium,
            color = scoreContent,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          )
        }
      }

      Spacer(modifier = Modifier.height(8.dp))

      Text(
        text = outgoingTitle.ifBlank { "Track A" },
        style = MaterialTheme.typography.titleSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = outgoingMeta,
        style = MaterialTheme.typography.bodySmall,
        color = colors.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      TagPairRow(genre = outgoingGenre, mood = outgoingMood)

      Spacer(modifier = Modifier.height(6.dp))

      Text(
        text = "→ ${incomingTitle.ifBlank { "Track B" }}",
        style = MaterialTheme.typography.titleSmall,
        color = colors.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = incomingMeta,
        style = MaterialTheme.typography.bodySmall,
        color = colors.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      TagPairRow(genre = incomingGenre, mood = incomingMood)

      Spacer(modifier = Modifier.height(10.dp))

      Surface(
        color = colors.surfaceContainerHigh,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
          Text(
            text = styleLabel,
            style = MaterialTheme.typography.labelLarge,
            color = colors.onSurface,
          )
          Spacer(modifier = Modifier.height(4.dp))
          val stretchLabel =
            if (abs(appliedStretchPct) >= 0.25f) {
              String.format(Locale.US, " • %+.1f%% tempo", appliedStretchPct)
            } else ""
          Text(
            text =
              "Out ${formatDurationMs(outPointMs)} → In ${formatDurationMs(inPointMs)} • %.1fs%s"
                .format(Locale.US, fadeDurationMs / 1000f, stretchLabel),
            style = MonoDurationStyle,
            color = colors.onSurfaceVariant,
          )
        }
      }

      if (totalScore > 0) {
        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          ScoreChip("BPM $bpmScore")
          ScoreChip("Key $keyScore")
          ScoreChip("Energy $energyScore")
          ScoreChip("Genre $genreScore")
          ScoreChip("Mood $moodScore")
        }
      }

      if (instrumentSummary.isNotBlank()) {
        Spacer(modifier = Modifier.height(8.dp))
        Text(
          text = "Mix-zone instruments • $instrumentSummary",
          style = MaterialTheme.typography.labelSmall,
          color = colors.tertiary,
        )
      }

      if (notes.isNotBlank()) {
        Spacer(modifier = Modifier.height(8.dp))
        Text(
          text = notes,
          style = MaterialTheme.typography.bodySmall,
          color = colors.onSurfaceVariant,
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagPairRow(genre: String, mood: String) {
  if (genre.isBlank() && mood.isBlank()) return
  val colors = MaterialTheme.colorScheme
  Spacer(modifier = Modifier.height(4.dp))
  FlowRow(
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    if (genre.isNotBlank()) {
      Surface(
        color = colors.primaryContainer.copy(alpha = 0.55f),
        shape = RoundedCornerShape(6.dp),
      ) {
        Text(
          text = "Genre: $genre",
          style = MaterialTheme.typography.labelSmall,
          color = colors.onPrimaryContainer,
          modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
        )
      }
    }
    if (mood.isNotBlank()) {
      Surface(
        color = colors.secondaryContainer.copy(alpha = 0.55f),
        shape = RoundedCornerShape(6.dp),
      ) {
        Text(
          text = "Mood: $mood",
          style = MaterialTheme.typography.labelSmall,
          color = colors.onSecondaryContainer,
          modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
        )
      }
    }
  }
}

@Composable
private fun ScoreChip(label: String) {
  val colors = MaterialTheme.colorScheme
  Surface(
    color = colors.surfaceContainerHighest,
    shape = RoundedCornerShape(6.dp),
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = colors.onSurfaceVariant,
      modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
    )
  }
}

private fun formatTimeOnly(timestampMs: Long): String {
  val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
  return fmt.format(Date(timestampMs))
}
