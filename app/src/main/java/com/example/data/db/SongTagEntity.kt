package com.example.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "song_tags",
  foreignKeys = [
    ForeignKey(
      entity = SongEntity::class,
      parentColumns = ["id"],
      childColumns = ["songId"],
      onDelete = ForeignKey.CASCADE,
    )
  ],
  indices = [
    Index(value = ["songId"], unique = true),
    Index(value = ["autoGenre"]),
    Index(value = ["autoMood"]),
    Index(value = ["userGenre"]),
    Index(value = ["userMood"]),
  ],
)
data class SongTagEntity(
  @PrimaryKey val songId: Long,
  val autoGenre: String,
  val autoMood: String,
  val userGenre: String? = null,
  val userMood: String? = null,
  val isGenreFromMetadata: Boolean = false,
  val taggedAtMs: Long = 0L,
) {
  val effectiveGenre: String
    get() = userGenre?.takeIf { it.isNotBlank() } ?: autoGenre

  val effectiveMood: String
    get() = userMood?.takeIf { it.isNotBlank() } ?: autoMood

  val isUserGenreLocked: Boolean
    get() = !userGenre.isNullOrBlank()

  val isUserMoodLocked: Boolean
    get() = !userMood.isNullOrBlank()

  val isUserCorrected: Boolean
    get() = isUserGenreLocked || isUserMoodLocked
}

data class TagBucketSummary(
  val name: String,
  val songCount: Int,
  val coverArtUri: String,
)
