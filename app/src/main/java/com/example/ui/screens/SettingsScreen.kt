package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.settings.MixSettings
import com.example.player.CrossfadeMath
import com.example.ui.components.formatCount
import com.example.ui.theme.MonoDurationStyle
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
  settings: MixSettings,
  analyzedCount: Int,
  instrumentTaggedCount: Int,
  avgAnalysisDurationMs: Long?,
  totalCount: Int,
  isAnalysisRunning: Boolean,
  isPlaybackActive: Boolean,
  currentAnalyzingTitle: String?,
  pausedReason: String?,
  onBack: () -> Unit,
  onToggleAutoMix: (Boolean) -> Unit,
  onChangeMaxTransitionSeconds: (Int) -> Unit,
  onToggleTempoMatching: (Boolean) -> Unit,
  onToggleAnalyzeWhileCharging: (Boolean) -> Unit,
  onToggleInstrumentTagging: (Boolean) -> Unit,
  onResumeAnalysis: () -> Unit,
  onPauseAnalysis: () -> Unit,
  onReanalyzeLibrary: () -> Unit,
  onOpenTransitionDebug: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler { onBack() }
  val colors = MaterialTheme.colorScheme
  var showReanalyzeConfirm by remember { mutableStateOf(false) }

  Surface(
    color = colors.background,
    modifier = modifier.fillMaxSize().testTag("settings_screen"),
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxSize()
          .safeDrawingPadding()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onBack,
          modifier = Modifier.size(48.dp).testTag("settings_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "Back",
          )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = stringResource(R.string.settings_title),
          style = MaterialTheme.typography.headlineMedium,
        )
      }

      Spacer(modifier = Modifier.height(16.dp))

      // Auto-Mix toggle card
      Surface(
        color = colors.surfaceContainerLow,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(18.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = if (settings.autoMixEnabled) colors.primary else colors.onSurfaceVariant,
            modifier = Modifier.size(28.dp),
          )
          Spacer(modifier = Modifier.width(14.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(R.string.settings_automix_title),
              style = MaterialTheme.typography.titleMedium,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = stringResource(R.string.settings_automix_subtitle),
              style = MaterialTheme.typography.bodySmall,
              color = colors.onSurfaceVariant,
            )
          }
          Spacer(modifier = Modifier.width(12.dp))
          Switch(
            checked = settings.autoMixEnabled,
            onCheckedChange = onToggleAutoMix,
            modifier = Modifier.testTag("automix_switch"),
          )
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      // Max transition length slider card
      Surface(
        color = colors.surfaceContainerLow,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = stringResource(R.string.settings_transition_length),
              style = MaterialTheme.typography.titleMedium,
            )
            Surface(
              color =
                if (settings.autoMixEnabled) colors.primaryContainer
                else colors.surfaceContainerHighest,
              shape = RoundedCornerShape(8.dp),
            ) {
              Text(
                text = "${settings.maxTransitionSeconds}s",
                style = MonoDurationStyle,
                color =
                  if (settings.autoMixEnabled) colors.onPrimaryContainer
                  else colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              )
            }
          }

          Spacer(modifier = Modifier.height(8.dp))

          Slider(
            value = settings.maxTransitionSeconds.toFloat(),
            onValueChange = { onChangeMaxTransitionSeconds(it.roundToInt()) },
            valueRange =
              MixSettings.MIN_TRANSITION_SECONDS.toFloat()..
                MixSettings.MAX_TRANSITION_SECONDS.toFloat(),
            steps = MixSettings.MAX_TRANSITION_SECONDS - MixSettings.MIN_TRANSITION_SECONDS - 1,
            enabled = settings.autoMixEnabled,
            colors =
              SliderDefaults.colors(
                thumbColor = colors.primary,
                activeTrackColor = colors.primary,
              ),
            modifier = Modifier.fillMaxWidth().testTag("transition_length_slider"),
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            listOf(4, 8, 16, 24).forEach { preset ->
              FilterChip(
                selected = settings.maxTransitionSeconds == preset,
                onClick = { onChangeMaxTransitionSeconds(preset) },
                enabled = settings.autoMixEnabled,
                label = { Text("${preset}s") },
              )
            }
          }

          Spacer(modifier = Modifier.height(6.dp))

          Text(
            text = stringResource(R.string.settings_transition_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
          )
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      // Tempo Matching toggle card
      Surface(
        color = colors.surfaceContainerLow,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(18.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Rounded.Speed,
            contentDescription = null,
            tint =
              if (settings.autoMixEnabled && settings.tempoMatchingEnabled) colors.primary
              else colors.onSurfaceVariant,
            modifier = Modifier.size(26.dp),
          )
          Spacer(modifier = Modifier.width(14.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(R.string.settings_tempo_matching_title),
              style = MaterialTheme.typography.titleMedium,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = stringResource(R.string.settings_tempo_matching_subtitle),
              style = MaterialTheme.typography.bodySmall,
              color = colors.onSurfaceVariant,
            )
          }
          Spacer(modifier = Modifier.width(12.dp))
          Switch(
            checked = settings.tempoMatchingEnabled,
            onCheckedChange = onToggleTempoMatching,
            enabled = settings.autoMixEnabled,
            modifier = Modifier.testTag("tempo_matching_switch"),
          )
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      // Background Audio Analysis card
      Surface(
        color = colors.surfaceContainerLow,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Rounded.QueryStats,
                contentDescription = null,
                tint = colors.secondary,
                modifier = Modifier.size(22.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = "Background Audio Analysis",
                style = MaterialTheme.typography.titleMedium,
              )
            }
            Text(
              text = "Analyzed ${formatCount(analyzedCount)} / ${formatCount(totalCount)}",
              style = MonoDurationStyle,
              color = colors.secondary,
              modifier = Modifier.testTag("settings_analysis_progress_text"),
            )
          }

          Spacer(modifier = Modifier.height(10.dp))

          val ratio =
            if (totalCount > 0) (analyzedCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
            else 0f
          LinearProgressIndicator(
            progress = { ratio },
            modifier = Modifier.fillMaxWidth().height(5.dp),
            color = colors.secondary,
            trackColor = colors.surfaceContainerHighest,
          )

          Spacer(modifier = Modifier.height(8.dp))

          val statusLine =
            when {
              totalCount > 0 && analyzedCount >= totalCount ->
                "All tracks analyzed and cached locally."
              isPlaybackActive ->
                "Paused automatically during playback to keep audio glitch-free."
              !pausedReason.isNullOrBlank() ->
                "Paused automatically ($pausedReason) — will resume when safe."
              isAnalysisRunning && !currentAnalyzingTitle.isNullOrBlank() ->
                "Analyzing: $currentAnalyzingTitle"
              isAnalysisRunning ->
                "Analyzing library in background…"
              settings.analyzeOnlyWhileCharging ->
                "Waiting for device charging to analyze remaining tracks."
              else ->
                "Queued for idle background processing (up to 2 parallel jobs)."
            }

          Text(
            text = statusLine,
            style = MaterialTheme.typography.bodySmall,
            color =
              if (!pausedReason.isNullOrBlank()) colors.error else colors.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )

          if (totalCount > 0) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              if (analyzedCount < totalCount && !isPlaybackActive) {
                FilledTonalButton(
                  onClick = if (isAnalysisRunning) onPauseAnalysis else onResumeAnalysis,
                  shape = RoundedCornerShape(10.dp),
                  modifier = Modifier.testTag("analysis_toggle_work_button"),
                ) {
                  Icon(
                    imageVector = if (isAnalysisRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(if (isAnalysisRunning) "Pause queue" else "Run queue now")
                }
              }

              OutlinedButton(
                onClick = { showReanalyzeConfirm = true },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("reanalyze_library_button"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Refresh,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.settings_reanalyze_library))
              }
            }
          }

          Spacer(modifier = Modifier.height(12.dp))

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.BatteryChargingFull,
              contentDescription = null,
              tint = colors.onSurfaceVariant,
              modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Analyze only while charging",
                style = MaterialTheme.typography.titleSmall,
              )
              Text(
                text = "Saves battery on long libraries by deferring WorkManager analysis until plugged in.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
              )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Switch(
              checked = settings.analyzeOnlyWhileCharging,
              onCheckedChange = onToggleAnalyzeWhileCharging,
              modifier = Modifier.testTag("charging_only_switch"),
            )
          }

          Spacer(modifier = Modifier.height(14.dp))

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.AutoAwesome,
              contentDescription = null,
              tint =
                if (settings.instrumentTaggingEnabled) colors.primary
                else colors.onSurfaceVariant,
              modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = stringResource(R.string.settings_instrument_tagging_title),
                style = MaterialTheme.typography.titleSmall,
              )
              Text(
                text = stringResource(R.string.settings_instrument_tagging_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
              )
              val metricsLine =
                buildString {
                  if (settings.instrumentTaggingEnabled && totalCount > 0) {
                    append("Mix zones tagged: ${formatCount(instrumentTaggedCount)} / ${formatCount(totalCount)}")
                  }
                  if (avgAnalysisDurationMs != null) {
                    if (isNotEmpty()) append(" • ")
                    append("Measured speed: ${avgAnalysisDurationMs} ms/track")
                  }
                }
              if (metricsLine.isNotBlank()) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                  text = metricsLine,
                  style = MonoDurationStyle,
                  color = colors.secondary,
                  modifier = Modifier.testTag("instrument_metrics_text"),
                )
              }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Switch(
              checked = settings.instrumentTaggingEnabled,
              onCheckedChange = onToggleInstrumentTagging,
              modifier = Modifier.testTag("instrument_tagging_switch"),
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      // Equal-power curve visualization card
      Surface(
        color = colors.surfaceContainerLow,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Rounded.GraphicEq,
              contentDescription = null,
              tint = colors.secondary,
              modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = stringResource(R.string.settings_curve_title),
              style = MaterialTheme.typography.titleMedium,
            )
          }

          Spacer(modifier = Modifier.height(8.dp))

          Text(
            text = stringResource(R.string.settings_curve_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
          )

          Spacer(modifier = Modifier.height(14.dp))

          EqualPowerCurvePreview(
            outgoingColor = colors.primary,
            incomingColor = colors.secondary,
            gridColor = colors.outlineVariant,
            modifier = Modifier.fillMaxWidth().height(84.dp),
          )
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      // Transition Debug Log entry card
      Surface(
        color = colors.surfaceContainerLow,
        shape = RoundedCornerShape(18.dp),
        onClick = onOpenTransitionDebug,
        modifier = Modifier.fillMaxWidth().testTag("open_transition_debug_button"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(18.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Rounded.QueryStats,
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.size(26.dp),
          )
          Spacer(modifier = Modifier.width(14.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Transition Debug Log",
              style = MaterialTheme.typography.titleMedium,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = "Inspect compatibility scores, BPM/key gaps, and chosen mix styles for recent transitions.",
              style = MaterialTheme.typography.bodySmall,
              color = colors.onSurfaceVariant,
            )
          }
        }
      }
    }

    if (showReanalyzeConfirm) {
      AlertDialog(
        onDismissRequest = { showReanalyzeConfirm = false },
        title = { Text(stringResource(R.string.settings_reanalyze_dialog_title)) },
        text = { Text(stringResource(R.string.settings_reanalyze_dialog_body)) },
        confirmButton = {
          Button(
            onClick = {
              showReanalyzeConfirm = false
              onReanalyzeLibrary()
            },
            modifier = Modifier.testTag("confirm_reanalyze_button"),
          ) {
            Text(stringResource(R.string.settings_reanalyze_library))
          }
        },
        dismissButton = {
          TextButton(onClick = { showReanalyzeConfirm = false }) {
            Text(stringResource(R.string.cancel))
          }
        },
      )
    }
  }
}

@Composable
private fun EqualPowerCurvePreview(
  outgoingColor: androidx.compose.ui.graphics.Color,
  incomingColor: androidx.compose.ui.graphics.Color,
  gridColor: androidx.compose.ui.graphics.Color,
  modifier: Modifier = Modifier,
) {
  Canvas(modifier = modifier) {
    val w = size.width
    val h = size.height
    val padY = 6.dp.toPx()
    val usableH = (h - padY * 2f).coerceAtLeast(1f)

    drawLine(
      color = gridColor,
      start = Offset(0f, h / 2f),
      end = Offset(w, h / 2f),
      strokeWidth = 1.dp.toPx(),
    )

    val outPath = Path()
    val inPath = Path()
    val steps = 40
    for (i in 0..steps) {
      val t = i.toFloat() / steps.toFloat()
      val gains = CrossfadeMath.equalPowerGains(t)
      val x = t * w
      val yOut = padY + (1f - gains.outgoingGain) * usableH
      val yIn = padY + (1f - gains.incomingGain) * usableH
      if (i == 0) {
        outPath.moveTo(x, yOut)
        inPath.moveTo(x, yIn)
      } else {
        outPath.lineTo(x, yOut)
        inPath.lineTo(x, yIn)
      }
    }

    drawPath(outPath, color = outgoingColor, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
    drawPath(inPath, color = incomingColor, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
  }
}
