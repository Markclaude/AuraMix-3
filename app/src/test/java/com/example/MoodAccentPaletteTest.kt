package com.example

import com.example.ui.theme.MoodAccentPalettes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class MoodAccentPaletteTest {

  @Test
  fun distinctMoodsProduceDistinctPrimaryAccents() {
    val workout = MoodAccentPalettes.resolve(mood = "Workout", genre = "Electronic")
    val chill = MoodAccentPalettes.resolve(mood = "Chill", genre = "Electronic")
    val lateNight = MoodAccentPalettes.resolve(mood = "Late Night", genre = "Hip-Hop")
    val euphoric = MoodAccentPalettes.resolve(mood = "Euphoric", genre = "House")

    assertEquals("Workout", workout.key)
    assertEquals("Chill", chill.key)
    assertEquals("Late Night", lateNight.key)
    assertEquals("Euphoric", euphoric.key)
    assertNotEquals(workout.primary, chill.primary)
    assertNotEquals(chill.primary, lateNight.primary)
    assertNotEquals(lateNight.primary, euphoric.primary)
  }

  @Test
  fun genreFallbackResolvesWhenMoodMissing() {
    val rock = MoodAccentPalettes.resolve(mood = "", genre = "Rock")
    val jazz = MoodAccentPalettes.resolve(mood = "", genre = "Jazz")
    val empty = MoodAccentPalettes.resolve(mood = "", genre = "")

    assertEquals("Workout", rock.key)
    assertEquals("Acoustic", jazz.key)
    assertEquals("AuraMix Default", empty.key)
  }
}
