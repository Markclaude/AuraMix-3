package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
  entities = [
    SongEntity::class,
    PlaylistEntity::class,
    PlaylistSongCrossRef::class,
    SongAnalysisEntity::class,
    TransitionHistoryEntity::class,
    SongTagEntity::class,
  ],
  version = 7,
  exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
  abstract fun songDao(): SongDao
  abstract fun playlistDao(): PlaylistDao
  abstract fun songAnalysisDao(): SongAnalysisDao
  abstract fun transitionHistoryDao(): TransitionHistoryDao
  abstract fun songTagDao(): SongTagDao

  companion object {
    @Volatile private var instance: AppDatabase? = null

    val MIGRATION_1_2 =
      object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `song_analysis` (
              `songId` INTEGER NOT NULL,
              `fileSizeBytes` INTEGER NOT NULL,
              `dateModifiedSec` INTEGER NOT NULL,
              `durationMs` INTEGER NOT NULL,
              `bpm` REAL NOT NULL,
              `bpmConfidence` REAL NOT NULL,
              `firstBeatMs` INTEGER NOT NULL,
              `downbeatPhase` INTEGER NOT NULL,
              `beatTimesMsCsv` TEXT NOT NULL,
              `energyCurveCsv` TEXT NOT NULL,
              `bassCurveCsv` TEXT NOT NULL,
              `drumCurveCsv` TEXT NOT NULL,
              `introEndMs` INTEGER NOT NULL,
              `outroStartMs` INTEGER NOT NULL,
              `vocalStartMs` INTEGER NOT NULL,
              `vocalEndMs` INTEGER NOT NULL,
              `musicalKey` TEXT NOT NULL,
              `keyConfidence` REAL NOT NULL,
              `loudnessDb` REAL NOT NULL,
              `avgEnergy` REAL NOT NULL,
              `avgBass` REAL NOT NULL,
              `avgDrums` REAL NOT NULL,
              `analyzedAtMs` INTEGER NOT NULL,
              PRIMARY KEY(`songId`),
              FOREIGN KEY(`songId`) REFERENCES `songs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
          )
          db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_song_analysis_songId` ON `song_analysis` (`songId`)"
          )
        }
      }

    val MIGRATION_2_3 =
      object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            "ALTER TABLE `song_analysis` ADD COLUMN `mixInPointMs` INTEGER NOT NULL DEFAULT 0"
          )
          db.execSQL(
            "ALTER TABLE `song_analysis` ADD COLUMN `mixOutPointMs` INTEGER NOT NULL DEFAULT 0"
          )
        }
      }

    val MIGRATION_3_4 =
      object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE `songs` ADD COLUMN `genre` TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE `song_analysis` ADD COLUMN `mood` TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE `song_analysis` ADD COLUMN `acousticStyle` TEXT NOT NULL DEFAULT ''")
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `transition_history` (
              `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              `timestampMs` INTEGER NOT NULL,
              `outgoingTitle` TEXT NOT NULL,
              `outgoingMeta` TEXT NOT NULL,
              `incomingTitle` TEXT NOT NULL,
              `incomingMeta` TEXT NOT NULL,
              `totalScore` INTEGER NOT NULL,
              `bpmScore` INTEGER NOT NULL,
              `keyScore` INTEGER NOT NULL,
              `energyScore` INTEGER NOT NULL,
              `genreScore` INTEGER NOT NULL,
              `moodScore` INTEGER NOT NULL,
              `chosenStyle` TEXT NOT NULL,
              `styleLabel` TEXT NOT NULL,
              `appliedStretchPct` REAL NOT NULL,
              `fadeDurationMs` INTEGER NOT NULL,
              `outPointMs` INTEGER NOT NULL,
              `inPointMs` INTEGER NOT NULL,
              `notes` TEXT NOT NULL
            )
            """.trimIndent()
          )
        }
      }

    val MIGRATION_4_5 =
      object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `song_tags` (
              `songId` INTEGER NOT NULL,
              `autoGenre` TEXT NOT NULL,
              `autoMood` TEXT NOT NULL,
              `userGenre` TEXT,
              `userMood` TEXT,
              `isGenreFromMetadata` INTEGER NOT NULL DEFAULT 0,
              `taggedAtMs` INTEGER NOT NULL DEFAULT 0,
              PRIMARY KEY(`songId`),
              FOREIGN KEY(`songId`) REFERENCES `songs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
          )
          db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_song_tags_songId` ON `song_tags` (`songId`)")
          db.execSQL("CREATE INDEX IF NOT EXISTS `index_song_tags_autoGenre` ON `song_tags` (`autoGenre`)")
          db.execSQL("CREATE INDEX IF NOT EXISTS `index_song_tags_autoMood` ON `song_tags` (`autoMood`)")
          db.execSQL("CREATE INDEX IF NOT EXISTS `index_song_tags_userGenre` ON `song_tags` (`userGenre`)")
          db.execSQL("CREATE INDEX IF NOT EXISTS `index_song_tags_userMood` ON `song_tags` (`userMood`)")
          db.execSQL("ALTER TABLE `transition_history` ADD COLUMN `outgoingGenre` TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE `transition_history` ADD COLUMN `outgoingMood` TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE `transition_history` ADD COLUMN `incomingGenre` TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE `transition_history` ADD COLUMN `incomingMood` TEXT NOT NULL DEFAULT ''")
        }
      }

    val MIGRATION_5_6 =
      object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_album` ON `songs` (`album`)")
          db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_genre` ON `songs` (`genre`)")
          db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_dateAddedSec` ON `songs` (`dateAddedSec`)")
          db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_song_analysis_fileSizeBytes_dateModifiedSec` ON `song_analysis` (`fileSizeBytes`, `dateModifiedSec`)"
          )
        }
      }

    val MIGRATION_6_7 =
      object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            "ALTER TABLE `song_analysis` ADD COLUMN `introInstrumentsCsv` TEXT NOT NULL DEFAULT ''"
          )
          db.execSQL(
            "ALTER TABLE `song_analysis` ADD COLUMN `outroInstrumentsCsv` TEXT NOT NULL DEFAULT ''"
          )
          db.execSQL(
            "ALTER TABLE `song_analysis` ADD COLUMN `instrumentSource` TEXT NOT NULL DEFAULT ''"
          )
          db.execSQL(
            "ALTER TABLE `song_analysis` ADD COLUMN `analysisDurationMs` INTEGER NOT NULL DEFAULT 0"
          )
          db.execSQL(
            "ALTER TABLE `transition_history` ADD COLUMN `instrumentSummary` TEXT NOT NULL DEFAULT ''"
          )
        }
      }

    fun getInstance(context: Context): AppDatabase =
      instance
        ?: synchronized(this) {
          instance
            ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "automix_library.db",
              )
              .addMigrations(
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
                MIGRATION_5_6,
                MIGRATION_6_7,
              )
              .build()
              .also { instance = it }
        }
  }
}
