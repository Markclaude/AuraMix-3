package com.example

import com.example.data.analysis.RuleBasedSongTagger
import com.example.data.db.SongAnalysisEntity
import com.example.data.db.SongEntity
import com.example.data.db.SongTagEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleBasedSongTaggerTest {
  private val tagger = RuleBasedSongTagger()

  private fun dummySong(id: Long = 1L, genre: String = "", title: String = "Track"): SongEntity =
    SongEntity(
      id = id,
      contentUri = "content://media/external/audio/media/$id",
      title = title,
      artist = "Artist",
      albumId = 10L,
      album = "Album",
      durationMs = 200_000L,
      trackNumber = 1,
      year = 2024,
      mimeType = "audio/mpeg",
      path = "/music/$id.mp3",
      sizeBytes = 5_000_000L,
      dateModifiedSec = 1_700_000L,
      dateAddedSec = 1_700_000L,
      albumArtUri = "content://media/external/audio/albumart/10",
      genre = genre,
    )

  private fun analysisWith(
    songId: Long = 1L,
    bpm: Float,
    avgEnergy: Float,
    avgBass: Float,
    avgDrums: Float,
    key: String = "Am",
    vocalStartMs: Long = 18_000L,
    loudnessDb: Float = -10f,
  ): SongAnalysisEntity =
    SongAnalysisEntity(
      songId = songId,
      fileSizeBytes = 5_000_000L,
      dateModifiedSec = 1_700_000L,
      durationMs = 200_000L,
      bpm = bpm,
      bpmConfidence = 0.85f,
      firstBeatMs = 0L,
      downbeatPhase = 0,
      beatTimesMsCsv = "0,500",
      energyCurveCsv = "0.6,0.7",
      bassCurveCsv = "0.5,0.6",
      drumCurveCsv = "0.5,0.6",
      introEndMs = 15_000L,
      outroStartMs = 180_000L,
      vocalStartMs = vocalStartMs,
      vocalEndMs = 175_000L,
      musicalKey = key,
      keyConfidence = 0.8f,
      loudnessDb = loudnessDb,
      avgEnergy = avgEnergy,
      avgBass = avgBass,
      avgDrums = avgDrums,
      mixInPointMs = 0L,
      mixOutPointMs = 160_000L,
      analyzedAtMs = 100L,
    )

  @Test
  fun `file metadata genre is normalized and combined with workout audio mood`() = runBlocking {
    val song = dummySong(genre = "Deep House")
    val analysis =
      analysisWith(bpm = 126f, avgEnergy = 0.78f, avgBass = 0.72f, avgDrums = 0.65f, key = "Am")

    val tagged = tagger.tag(song, analysis)

    assertEquals("House", tagged.genre)
    assertEquals("Workout", tagged.mood)
    assertTrue(tagged.isGenreFromMetadata)
  }

  @Test
  fun `missing metadata genre uses lightweight acoustic fallback and detects late night mood`() =
    runBlocking {
      val song = dummySong(genre = "")
      val analysis =
        analysisWith(bpm = 98f, avgEnergy = 0.42f, avgBass = 0.62f, avgDrums = 0.40f, key = "Dm")

      val tagged = tagger.tag(song, analysis)

      assertEquals("Hip-Hop", tagged.genre)
      assertEquals("Late Night", tagged.mood)
      assertFalse(tagged.isGenreFromMetadata)
    }

  @Test
  fun `trained genre prediction is used when metadata is missing`() = runBlocking {
    val song = dummySong(genre = "")
    val analysis =
      analysisWith(bpm = 98f, avgEnergy = 0.42f, avgBass = 0.62f, avgDrums = 0.40f)

    val tagged = tagger.tag(song, analysis, predictedGenre = "Jazz")

    assertEquals("Jazz", tagged.genre)
    assertEquals("Late Night", tagged.mood)
    assertFalse(tagged.isGenreFromMetadata)
    assertTrue(tagged.confidenceNote.contains("ONNX"))
  }

  @Test
  fun `trained genre prediction takes priority over file metadata`() = runBlocking {
    val song = dummySong(genre = "Deep House")
    val analysis =
      analysisWith(bpm = 126f, avgEnergy = 0.78f, avgBass = 0.72f, avgDrums = 0.65f)

    val tagged = tagger.tag(song, analysis, predictedGenre = "Jazz")

    assertEquals("Jazz", tagged.genre)
    assertFalse(tagged.isGenreFromMetadata)
    assertTrue(tagged.confidenceNote.contains("ONNX"))
  }

  @Test
  fun `metadata remains fallback when trained prediction is unavailable`() = runBlocking {
    val song = dummySong(genre = "Deep House")
    val tagged = tagger.tag(song, analysis = null, predictedGenre = null)

    assertEquals("House", tagged.genre)
    assertTrue(tagged.isGenreFromMetadata)
  }

  @Test
  fun `soft ambient track without vocals classifies as chill or focus`() = runBlocking {
    val song = dummySong(genre = "Ambient")
    val analysis =
      analysisWith(
        bpm = 74f,
        avgEnergy = 0.20f,
        avgBass = 0.22f,
        avgDrums = 0.16f,
        key = "C",
        vocalStartMs = -1L,
      )

    val tagged = tagger.tag(song, analysis)

    assertEquals("Ambient", tagged.genre)
    assertEquals("Chill", tagged.mood)
  }

  @Test
  fun `user manual tag corrections override auto tags and survive auto updates`() {
    val row =
      SongTagEntity(
        songId = 42L,
        autoGenre = "Pop",
        autoMood = "Upbeat",
        userGenre = "Synthwave",
        userMood = "Late Night",
        isGenreFromMetadata = false,
        taggedAtMs = 1000L,
      )

    assertEquals("Synthwave", row.effectiveGenre)
    assertEquals("Late Night", row.effectiveMood)
    assertTrue(row.isUserCorrected)

    val resetRow = row.copy(userGenre = null, userMood = null)
    assertEquals("Pop", resetRow.effectiveGenre)
    assertEquals("Upbeat", resetRow.effectiveMood)
    assertFalse(resetRow.isUserCorrected)
  }
}
