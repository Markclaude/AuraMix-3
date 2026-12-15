package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R

@Composable
fun PermissionScreen(
  showSettingsFallback: Boolean,
  onRequestPermission: () -> Unit,
  onOpenSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(
          Brush.verticalGradient(
            listOf(colors.background, colors.surfaceContainerLow, colors.background)
          )
        )
        .padding(24.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      modifier = Modifier.widthIn(max = 420.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Box(
        modifier =
          Modifier
            .size(96.dp)
            .clip(CircleShape)
            .background(
              Brush.linearGradient(
                listOf(colors.primaryContainer, colors.secondaryContainer)
              )
            ),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Rounded.LibraryMusic,
          contentDescription = null,
          tint = colors.primary,
          modifier = Modifier.size(46.dp),
        )
      }

      Spacer(modifier = Modifier.height(24.dp))

      Text(
        text = stringResource(R.string.permission_title),
        style = MaterialTheme.typography.headlineMedium,
        color = colors.onBackground,
        textAlign = TextAlign.Center,
      )

      Spacer(modifier = Modifier.height(12.dp))

      Text(
        text = stringResource(R.string.permission_subtitle),
        style = MaterialTheme.typography.bodyLarge,
        color = colors.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )

      Spacer(modifier = Modifier.height(20.dp))

      Surface(
        color = colors.surfaceContainer,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
          Icon(
            imageVector = Icons.Rounded.NotificationsNone,
            contentDescription = null,
            tint = colors.secondary,
            modifier = Modifier.size(20.dp),
          )
          Spacer(modifier = Modifier.height(6.dp))
          Text(
            text = stringResource(R.string.permission_notification_note),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
          )
        }
      }

      Spacer(modifier = Modifier.height(28.dp))

      Button(
        onClick = onRequestPermission,
        modifier =
          Modifier
            .fillMaxWidth()
            .height(52.dp)
            .testTag("grant_audio_permission_button"),
        shape = RoundedCornerShape(14.dp),
      ) {
        Text(
          text = stringResource(R.string.permission_grant_button),
          style = MaterialTheme.typography.labelLarge,
        )
      }

      if (showSettingsFallback) {
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(
          onClick = onOpenSettings,
          modifier =
            Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("open_settings_button"),
          shape = RoundedCornerShape(14.dp),
        ) {
          Text(
            text = stringResource(R.string.permission_settings_button),
            style = MaterialTheme.typography.labelLarge,
          )
        }
      }
    }
  }
}
