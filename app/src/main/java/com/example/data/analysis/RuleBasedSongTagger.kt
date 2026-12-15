package com.example.data.analysis

import com.example.data.db.SongAnalysisEntity
import com.example.data.db.SongEntity
import java.util.Locale

class RuleBasedSongTagger : SongTagger {

  override suspend fun tag(song: SongEntity, analysis: SongAnalysisEntity?, predictedGenre: String?): SongTagResult {
    return classifySync(song, analysis, predictedGenre)
  }

  fun classifySync(song: SongEntity, analysis: SongAnalysisEntity?, predictedGenre: String? = null): SongTagResult {
    val metadataGenre = normalizeMetadataGenre(song.genre)
    val hasValidAnalysis = analysis != null && analysis.bpm > 0f

    val mood =
      if (hasValidAnalysis) {
        classifyMood(analysis!!)
      } else {
        classifyMoodFromMetadataFallback(song)
      }

    val genre: String
    val isFromMetadata: Boolean
    val note: String
    if (predictedGenre in TagCatalog.CANONICAL_GENRES) {
      genre = predictedGenre!!
      isFromMetadata = false
      note = "Trained AuraMix ONNX genre model; file metadata retained as fallback"
    } else if (metadataGenre != null) {
      genre = metadataGenre
      isFromMetadata = true
      note = "Genre from file metadata; AI prediction unavailable or below confidence threshold"
    } else if (hasValidAnalysis) {
      genre = classifyGenreFromAudio(analysis!!)
      isFromMetadata = false
      note = "Coarse acoustic heuristic (no ID3 genre tag)"
    } else {
      genre = "Pop"
      isFromMetadata = false
      note = "Fallback tag (no metadata or audio features)"
    }

    return SongTagResult(
      genre = genre,
      mood = mood,
      isGenreFromMetadata = isFromMetadata,
      confidenceNote = note,
    )
  }

  internal fun classifyMood(a: SongAnalysisEntity): String {
    val isMinor = a.musicalKey.endsWith("m")
    val isInstrumental = a.vocalStartMs < 0L
    val bpm = a.bpm
    val energy = a.avgEnergy
    val bass = a.avgBass
    val drums = a.avgDrums

    return when {
      (bpm >= 122f && energy >= 0.64f && drums >= 0.46f) ||
        (bpm >= 128f && energy >= 0.58f && a.loudnessDb >= -11f) -> "Workout"

      energy >= 0.56f && bpm >= 106f -> "Energetic"

      (isMinor && bpm in 76f..120f && energy in 0.24f..0.58f) ||
        (bass >= 0.55f && energy < 0.56f && bpm in 80f..118f) -> "Late Night"

      isInstrumental && energy in 0.22f..0.60f && drums < 0.52f -> "Focus"

      !isMinor && energy >= 0.44f && bpm >= 92f -> "Upbeat"

      isMinor && energy < 0.40f && bpm < 96f -> "Melancholic"

      else -> "Chill"
    }
  }

  private fun classifyMoodFromMetadataFallback(song: SongEntity): String {
    val text = "${song.genre} ${song.album} ${song.title}".lowercase(Locale.US)
    return when {
      "workout" in text || "gym" in text || "cardio" in text -> "Workout"
      "night" in text || "midnight" in text || "dark" in text -> "Late Night"
      "chill" in text || "lofi" in text || "lo-fi" in text || "ambient" in text -> "Chill"
      "focus" in text || "study" in text || "instrumental" in text -> "Focus"
      else -> "Chill"
    }
  }

  internal fun classifyGenreFromAudio(a: SongAnalysisEntity): String {
    val bpm = a.bpm
    val energy = a.avgEnergy
    val bass = a.avgBass
    val drums = a.avgDrums
    val isInstrumental = a.vocalStartMs < 0L

    return when {
      bpm in 118f..134f && bass >= 0.50f && drums >= 0.46f -> "House"
      bpm >= 115f && drums >= 0.45f && bass >= 0.40f -> "Electronic"
      bpm in 66f..105f && bass >= 0.50f && drums >= 0.35f -> "Hip-Hop"
      energy < 0.34f && drums < 0.34f -> "Ambient"
      energy < 0.45f && drums < 0.40f -> if (isInstrumental) "Lo-Fi" else "Acoustic"
      bpm >= 102f && drums >= 0.46f && bass < 0.46f -> "Rock"
      else -> "Pop"
    }
  }

  internal fun normalizeMetadataGenre(raw: String): String? {
    val clean = raw.trim()
    if (clean.isEmpty()) return null
    val lower = clean.lowercase(Locale.US)
    if (lower == "<unknown>" || lower == "unknown" || lower == "other" || lower == "genre") {
      return null
    }
    // Skip raw numeric ID3v1 genre codes like "(17)" or "17"
    val strippedParens = lower.removePrefix("(").removeSuffix(")")
    if (strippedParens.all { it.isDigit() }) return null

    return when {
      "house" in lower -> "House"
      "techno" in lower || "trance" in lower || "edm" in lower || "dubstep" in lower ||
        "electro" in lower || "dance" in lower || "synthwave" in lower -> "Electronic"
      "drum & bass" in lower || "drum and bass" in lower || "dnb" in lower || "jungle" in lower ->
        "Electronic"
      "hip" in lower || "rap" in lower || "trap" in lower -> "Hip-Hop"
      "r&b" in lower || "rnb" in lower || "soul" in lower || "funk" in lower -> "R&B"
      "lo-fi" in lower || "lofi" in lower -> "Lo-Fi"
      "indie" in lower -> "Indie"
      "rock" in lower || "metal" in lower || "punk" in lower || "alt" in lower || "grunge" in lower ->
        "Rock"
      "ambient" in lower || "downtempo" in lower || "chill" in lower || "new age" in lower ->
        "Ambient"
      "acoustic" in lower || "folk" in lower || "country" in lower || "singer" in lower ->
        "Acoustic"
      "jazz" in lower || "blues" in lower || "swing" in lower || "bossa" in lower -> "Jazz"
      "classical" in lower || "orchestra" in lower || "symphon" in lower || "soundtrack" in lower ->
        "Classical"
      "pop" in lower || "disco" in lower -> "Pop"
      else ->
        clean
          .split(Regex("\\s+"))
          .filter { it.isNotBlank() }
          .joinToString(" ") { word ->
            word.replaceFirstChar { ch ->
              if (ch.isLowerCase()) ch.titlecase(Locale.US) else ch.toString()
            }
          }
    }
  }
}
