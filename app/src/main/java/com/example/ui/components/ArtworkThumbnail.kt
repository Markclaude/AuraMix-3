package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest

@Composable
fun ArtworkThumbnail(
  artUri: String?,
  contentDescription: String?,
  modifier: Modifier = Modifier,
  shape: Shape = RoundedCornerShape(10.dp),
  decodeSizePx: Int = 160,
  fallbackIcon: ImageVector = Icons.Rounded.MusicNote,
  iconSize: Dp = 22.dp,
  isPlayingOverlay: Boolean = false,
) {
  val context = LocalContext.current
  val colors = MaterialTheme.colorScheme

  Box(
    modifier =
      modifier
        .clip(shape)
        .background(
          Brush.linearGradient(
            listOf(colors.surfaceContainerHigh, colors.surfaceContainer)
          )
        ),
    contentAlignment = Alignment.Center,
  ) {
    if (!artUri.isNullOrBlank()) {
      SubcomposeAsyncImage(
        model =
          ImageRequest.Builder(context)
            .data(artUri)
            .size(decodeSizePx)
            .crossfade(true)
            .build(),
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
        error = {
          FallbackArtworkIcon(fallbackIcon = fallbackIcon, iconSize = iconSize)
        },
        loading = {
          FallbackArtworkIcon(fallbackIcon = fallbackIcon, iconSize = iconSize)
        },
      )
    } else {
      FallbackArtworkIcon(fallbackIcon = fallbackIcon, iconSize = iconSize)
    }

    if (isPlayingOverlay) {
      Box(
        modifier =
          Modifier
            .fillMaxSize()
            .background(colors.scrim.copy(alpha = 0.45f)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Rounded.Equalizer,
          contentDescription = null,
          tint = colors.primary,
          modifier = Modifier.size(22.dp),
        )
      }
    }
  }
}

@Composable
fun AlbumFallbackThumbnail(
  artUri: String?,
  contentDescription: String?,
  modifier: Modifier = Modifier,
  shape: Shape = RoundedCornerShape(14.dp),
  decodeSizePx: Int = 360,
) {
  ArtworkThumbnail(
    artUri = artUri,
    contentDescription = contentDescription,
    modifier = modifier,
    shape = shape,
    decodeSizePx = decodeSizePx,
    fallbackIcon = Icons.Rounded.Album,
    iconSize = 36.dp,
  )
}

@Composable
private fun FallbackArtworkIcon(
  fallbackIcon: ImageVector,
  iconSize: Dp,
) {
  Icon(
    imageVector = fallbackIcon,
    contentDescription = null,
    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
    modifier = Modifier.size(iconSize),
  )
}
