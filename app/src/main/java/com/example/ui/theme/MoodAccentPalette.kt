package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import java.util.Locale

data class AuraAccentPalette(
  val key: String,
  val primary: Color,
  val onPrimary: Color,
  val primaryContainer: Color,
  val onPrimaryContainer: Color,
  val secondary: Color,
  val onSecondary: Color,
  val secondaryContainer: Color,
  val onSecondaryContainer: Color,
  val tertiary: Color,
  val onTertiary: Color,
  val tertiaryContainer: Color,
  val onTertiaryContainer: Color,
)

object MoodAccentPalettes {

  val Default =
    AuraAccentPalette(
      key = "AuraMix Default",
      primary = Color(0xFFFF5E4D),
      onPrimary = Color(0xFF1A0200),
      primaryContainer = Color(0xFF2E0B08),
      onPrimaryContainer = Color(0xFFFFDAD5),
      secondary = Color(0xFF22E6F2),
      onSecondary = Color(0xFF001F22),
      secondaryContainer = Color(0xFF072B30),
      onSecondaryContainer = Color(0xFFBDFBFF),
      tertiary = Color(0xFFFFB74D),
      onTertiary = Color(0xFF261500),
      tertiaryContainer = Color(0xFF331D02),
      onTertiaryContainer = Color(0xFFFFE2B8),
    )

  private val Workout =
    AuraAccentPalette(
      key = "Workout",
      primary = Color(0xFFFF3358),
      onPrimary = Color(0xFF1A0006),
      primaryContainer = Color(0xFF330610),
      onPrimaryContainer = Color(0xFFFFD6DE),
      secondary = Color(0xFFFFB800),
      onSecondary = Color(0xFF211600),
      secondaryContainer = Color(0xFF302200),
      onSecondaryContainer = Color(0xFFFFECBA),
      tertiary = Color(0xFFFF784F),
      onTertiary = Color(0xFF240900),
      tertiaryContainer = Color(0xFF300E04),
      onTertiaryContainer = Color(0xFFFFDBD0),
    )

  private val Energetic =
    AuraAccentPalette(
      key = "Energetic",
      primary = Color(0xFFFF5722),
      onPrimary = Color(0xFF1F0600),
      primaryContainer = Color(0xFF360E03),
      onPrimaryContainer = Color(0xFFFFD8CC),
      secondary = Color(0xFFFFD233),
      onSecondary = Color(0xFF221A00),
      secondaryContainer = Color(0xFF2E2300),
      onSecondaryContainer = Color(0xFFFFF0BD),
      tertiary = Color(0xFFFF8C66),
      onTertiary = Color(0xFF220900),
      tertiaryContainer = Color(0xFF301005),
      onTertiaryContainer = Color(0xFFFFE0D6),
    )

  private val Euphoric =
    AuraAccentPalette(
      key = "Euphoric",
      primary = Color(0xFFF23BFF),
      onPrimary = Color(0xFF1E0022),
      primaryContainer = Color(0xFF320638),
      onPrimaryContainer = Color(0xFFFCD6FF),
      secondary = Color(0xFF19F0FF),
      onSecondary = Color(0xFF002024),
      secondaryContainer = Color(0xFF042D33),
      onSecondaryContainer = Color(0xFFC2FBFF),
      tertiary = Color(0xFFFF7EB6),
      onTertiary = Color(0xFF260013),
      tertiaryContainer = Color(0xFF33051C),
      onTertiaryContainer = Color(0xFFFFD9EA),
    )

  private val Upbeat =
    AuraAccentPalette(
      key = "Upbeat",
      primary = Color(0xFFFFC107),
      onPrimary = Color(0xFF211700),
      primaryContainer = Color(0xFF302300),
      onPrimaryContainer = Color(0xFFFFECC2),
      secondary = Color(0xFFFF6D42),
      onSecondary = Color(0xFF240800),
      secondaryContainer = Color(0xFF330F04),
      onSecondaryContainer = Color(0xFFFFDAD0),
      tertiary = Color(0xFF4FFFA8),
      onTertiary = Color(0xFF002414),
      tertiaryContainer = Color(0xFF04301B),
      onTertiaryContainer = Color(0xFFC8FFE3),
    )

  private val Groovy =
    AuraAccentPalette(
      key = "Groovy",
      primary = Color(0xFFBA68FF),
      onPrimary = Color(0xFF19002B),
      primaryContainer = Color(0xFF2A0745),
      onPrimaryContainer = Color(0xFFEFD9FF),
      secondary = Color(0xFF26FFD4),
      onSecondary = Color(0xFF00211B),
      secondaryContainer = Color(0xFF043027),
      onSecondaryContainer = Color(0xFFC4FFF3),
      tertiary = Color(0xFFFF77CC),
      onTertiary = Color(0xFF240017),
      tertiaryContainer = Color(0xFF330622),
      onTertiaryContainer = Color(0xFFFFD9F0),
    )

  private val LateNight =
    AuraAccentPalette(
      key = "Late Night",
      primary = Color(0xFF6B7CFF),
      onPrimary = Color(0xFF050A2E),
      primaryContainer = Color(0xFF101645),
      onPrimaryContainer = Color(0xFFDCE0FF),
      secondary = Color(0xFF00E5FF),
      onSecondary = Color(0xFF001F24),
      secondaryContainer = Color(0xFF042B33),
      onSecondaryContainer = Color(0xFFBFF9FF),
      tertiary = Color(0xFFC68BFF),
      onTertiary = Color(0xFF1B0033),
      tertiaryContainer = Color(0xFF270745),
      onTertiaryContainer = Color(0xFFF0DBFF),
    )

  private val Focus =
    AuraAccentPalette(
      key = "Focus",
      primary = Color(0xFF00DCE8),
      onPrimary = Color(0xFF001E21),
      primaryContainer = Color(0xFF042D33),
      onPrimaryContainer = Color(0xFFBDF9FF),
      secondary = Color(0xFF52E0A8),
      onSecondary = Color(0xFF002114),
      secondaryContainer = Color(0xFF062E1F),
      onSecondaryContainer = Color(0xFFC4FFE7),
      tertiary = Color(0xFF7CB8FF),
      onTertiary = Color(0xFF001730),
      tertiaryContainer = Color(0xFF082242),
      onTertiaryContainer = Color(0xFFD4E8FF),
    )

  private val Chill =
    AuraAccentPalette(
      key = "Chill",
      primary = Color(0xFF2EE69C),
      onPrimary = Color(0xFF002113),
      primaryContainer = Color(0xFF052E1D),
      onPrimaryContainer = Color(0xFFC2FFE4),
      secondary = Color(0xFF42C6FF),
      onSecondary = Color(0xFF001D2B),
      secondaryContainer = Color(0xFF06293B),
      onSecondaryContainer = Color(0xFFC9EEFF),
      tertiary = Color(0xFFA0FFE0),
      onTertiary = Color(0xFF002118),
      tertiaryContainer = Color(0xFF052E22),
      onTertiaryContainer = Color(0xFFD9FFF3),
    )

  private val Melancholic =
    AuraAccentPalette(
      key = "Melancholic",
      primary = Color(0xFF4D8EFF),
      onPrimary = Color(0xFF001638),
      primaryContainer = Color(0xFF08204A),
      onPrimaryContainer = Color(0xFFD6E4FF),
      secondary = Color(0xFF9EA8FF),
      onSecondary = Color(0xFF0C1238),
      secondaryContainer = Color(0xFF151C4D),
      onSecondaryContainer = Color(0xFFE0E3FF),
      tertiary = Color(0xFF66D1FF),
      onTertiary = Color(0xFF001E2B),
      tertiaryContainer = Color(0xFF062A3B),
      onTertiaryContainer = Color(0xFFCFF2FF),
    )

  private val Moody =
    AuraAccentPalette(
      key = "Moody",
      primary = Color(0xFFA970FF),
      onPrimary = Color(0xFF180036),
      primaryContainer = Color(0xFF26074F),
      onPrimaryContainer = Color(0xFFEBDBFF),
      secondary = Color(0xFF64B5F6),
      onSecondary = Color(0xFF001D33),
      secondaryContainer = Color(0xFF072642),
      onSecondaryContainer = Color(0xFFD1EBFF),
      tertiary = Color(0xFFE08AFF),
      onTertiary = Color(0xFF23002E),
      tertiaryContainer = Color(0xFF320640),
      onTertiaryContainer = Color(0xFFF9D9FF),
    )

  private val AcousticJazz =
    AuraAccentPalette(
      key = "Acoustic",
      primary = Color(0xFFE8B968),
      onPrimary = Color(0xFF241700),
      primaryContainer = Color(0xFF332104),
      onPrimaryContainer = Color(0xFFFFE7BD),
      secondary = Color(0xFF4DD0A9),
      onSecondary = Color(0xFF002117),
      secondaryContainer = Color(0xFF052E22),
      onSecondaryContainer = Color(0xFFC4FFEB),
      tertiary = Color(0xFFFF9678),
      onTertiary = Color(0xFF260900),
      tertiaryContainer = Color(0xFF361005),
      onTertiaryContainer = Color(0xFFFFDFD6),
    )

  fun resolve(mood: String, genre: String): AuraAccentPalette {
    val normMood = mood.trim().lowercase(Locale.US)
    val normGenre = genre.trim().lowercase(Locale.US)

    if (normMood.isNotEmpty()) {
      when {
        "workout" in normMood || "gym" in normMood -> return Workout
        "energetic" in normMood -> return Energetic
        "euphoric" in normMood -> return Euphoric
        "upbeat" in normMood -> return Upbeat
        "groovy" in normMood -> return Groovy
        "late night" in normMood || "night" in normMood -> return LateNight
        "focus" in normMood -> return Focus
        "chill" in normMood -> return Chill
        "melanchol" in normMood -> return Melancholic
        "moody" in normMood -> return Moody
      }
    }

    if (normGenre.isNotEmpty()) {
      return when {
        "house" in normGenre || "techno" in normGenre || "trance" in normGenre ||
          "edm" in normGenre || "electro" in normGenre -> Euphoric
        "hip" in normGenre || "rap" in normGenre || "trap" in normGenre ||
          "r&b" in normGenre || "rnb" in normGenre -> Groovy
        "rock" in normGenre || "metal" in normGenre || "punk" in normGenre ||
          "indie" in normGenre -> Workout
        "jazz" in normGenre || "blues" in normGenre || "acoustic" in normGenre ||
          "folk" in normGenre || "classical" in normGenre -> AcousticJazz
        "lo-fi" in normGenre || "lofi" in normGenre || "ambient" in normGenre -> Chill
        "pop" in normGenre || "disco" in normGenre || "funk" in normGenre -> Upbeat
        else -> Default
      }
    }

    return Default
  }
}
