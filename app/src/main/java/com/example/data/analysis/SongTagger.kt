package com.example.data.analysis

import com.example.data.db.SongAnalysisEntity
import com.example.data.db.SongEntity

data class SongTagResult(
  val genre: String,
  val mood: String,
  val isGenreFromMetadata: Boolean,
  val confidenceNote: String = "",
)

interface SongTagger {
  suspend fun tag(song: SongEntity, analysis: SongAnalysisEntity?, predictedGenre: String? = null): SongTagResult
}

object TagCatalog {
  val CANONICAL_MOODS =
    listOf(
      "Chill",
      "Energetic",
      "Late Night",
      "Workout",
      "Upbeat",
      "Focus",
      "Melancholic",
    )

  val CANONICAL_GENRES =
    listOf(
      "Electronic",
      "House",
      "Hip-Hop",
      "Pop",
      "R&B",
      "Rock",
      "Indie",
      "Ambient",
      "Acoustic",
      "Lo-Fi",
      "Jazz",
      "Classical",
    )

  val FEATURED_AUTO_PLAYLIST_MOODS =
    listOf("Chill", "Energetic", "Late Night", "Workout")
}
