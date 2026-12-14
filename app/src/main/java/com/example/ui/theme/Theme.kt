package com.example.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val AuraMixShapes =
  Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
  )

@Composable
fun AuraMixTheme(
  accentPalette: AuraAccentPalette = MoodAccentPalettes.Default,
  content: @Composable () -> Unit,
) {
  val animSpec = tween<Color>(durationMillis = 650)

  val primary by animateColorAsState(accentPalette.primary, animationSpec = animSpec, label = "primary")
  val onPrimary by animateColorAsState(accentPalette.onPrimary, animationSpec = animSpec, label = "onPrimary")
  val primaryContainer by animateColorAsState(accentPalette.primaryContainer, animationSpec = animSpec, label = "primaryContainer")
  val onPrimaryContainer by animateColorAsState(accentPalette.onPrimaryContainer, animationSpec = animSpec, label = "onPrimaryContainer")
  val secondary by animateColorAsState(accentPalette.secondary, animationSpec = animSpec, label = "secondary")
  val onSecondary by animateColorAsState(accentPalette.onSecondary, animationSpec = animSpec, label = "onSecondary")
  val secondaryContainer by animateColorAsState(accentPalette.secondaryContainer, animationSpec = animSpec, label = "secondaryContainer")
  val onSecondaryContainer by animateColorAsState(accentPalette.onSecondaryContainer, animationSpec = animSpec, label = "onSecondaryContainer")
  val tertiary by animateColorAsState(accentPalette.tertiary, animationSpec = animSpec, label = "tertiary")
  val onTertiary by animateColorAsState(accentPalette.onTertiary, animationSpec = animSpec, label = "onTertiary")
  val tertiaryContainer by animateColorAsState(accentPalette.tertiaryContainer, animationSpec = animSpec, label = "tertiaryContainer")
  val onTertiaryContainer by animateColorAsState(accentPalette.onTertiaryContainer, animationSpec = animSpec, label = "onTertiaryContainer")

  val colorScheme =
    darkColorScheme(
      primary = primary,
      onPrimary = onPrimary,
      primaryContainer = primaryContainer,
      onPrimaryContainer = onPrimaryContainer,
      secondary = secondary,
      onSecondary = onSecondary,
      secondaryContainer = secondaryContainer,
      onSecondaryContainer = onSecondaryContainer,
      tertiary = tertiary,
      onTertiary = onTertiary,
      tertiaryContainer = tertiaryContainer,
      onTertiaryContainer = onTertiaryContainer,
      background = OledBlack,
      onBackground = OledTextPrimary,
      surface = OledBlack,
      onSurface = OledTextPrimary,
      surfaceVariant = OledSurfaceHigh,
      onSurfaceVariant = OledTextSecondary,
      surfaceContainerLowest = OledBlack,
      surfaceContainerLow = OledSurfaceLow,
      surfaceContainer = OledSurface,
      surfaceContainerHigh = OledSurfaceHigh,
      surfaceContainerHighest = OledSurfaceHighest,
      outline = OledOutline,
      outlineVariant = OledOutlineVariant,
      error = OledError,
      onError = Color.Black,
      errorContainer = OledErrorContainer,
      onErrorContainer = OledOnErrorContainer,
    )

  MaterialTheme(
    colorScheme = colorScheme,
    typography = Typography,
    shapes = AuraMixShapes,
    content = content,
  )
}
