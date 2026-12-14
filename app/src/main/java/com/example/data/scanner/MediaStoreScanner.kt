package com.example.data.scanner

import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.room.withTransaction
import com.example.data.db.AppDatabase
import com.example.data.db.SongEntity
import com.example.data.db.SongSyncSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface ScanResult {
  data class Success(
    val totalInMediaStore: Int,
    val addedCount: Int,
    val updatedCount: Int,
    val deletedCount: Int,
    val durationMs: Long,
  ) : ScanResult

  data object PermissionDenied : ScanResult

  data class Error(val message: String) : ScanResult
}

internal data class MediaStoreRowMetadata(
  val id: Long,
  val path: String,
  val sizeBytes: Long,
  val dateModifiedSec: Long,
)

internal data class SyncDiffPlan(
  val idsToDelete: List<Long>,
  val newCount: Int,
  val updatedCount: Int,
)

internal object LibraryDiffPlanner {
  fun classifyChanges(
    existingSnapshots: List<SongSyncSnapshot>,
    incomingRows: List<MediaStoreRowMetadata>,
  ): Pair<Set<Long>, SyncDiffPlan> {
    val remaining = HashMap<Long, SongSyncSnapshot>(existingSnapshots.size)
    for (snap in existingSnapshots) {
      remaining[snap.id] = snap
    }

    val changedOrNewIds = HashSet<Long>()
    var newCount = 0
    var updatedCount = 0

    for (row in incomingRows) {
      val prev = remaining.remove(row.id)
      if (prev == null) {
        changedOrNewIds.add(row.id)
        newCount++
      } else if (
        prev.path != row.path ||
          prev.sizeBytes != row.sizeBytes ||
          prev.dateModifiedSec != row.dateModifiedSec
      ) {
        changedOrNewIds.add(row.id)
        updatedCount++
      }
    }

    return changedOrNewIds to
      SyncDiffPlan(
        idsToDelete = remaining.keys.toList(),
        newCount = newCount,
        updatedCount = updatedCount,
      )
  }
}

class MediaStoreScanner(
  private val context: Context,
  private val database: AppDatabase,
) {
  private val songDao = database.songDao()

  suspend fun scanAndSync(): ScanResult =
    withContext(Dispatchers.IO) {
      if (!AudioPermissions.hasAudioPermission(context)) {
        return@withContext ScanResult.PermissionDenied
      }

      val startTimeMs = System.currentTimeMillis()
      try {
        val existingSnapshots = songDao.getAllSyncSnapshots()
        val remaining = HashMap<Long, SongSyncSnapshot>(existingSnapshots.size)
        for (snap in existingSnapshots) {
          remaining[snap.id] = snap
        }

        val toUpsert = ArrayList<SongEntity>()
        var totalInStore = 0
        var addedCount = 0
        var updatedCount = 0

        val collectionUri: Uri =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
          } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
          }

        val projection = buildProjection()
        val selection =
          "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 10000"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

        context.contentResolver.query(collectionUri, projection, selection, null, sortOrder)?.use { cursor ->
          val colId = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
          val colTitle = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
          val colArtist = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
          val colAlbumId = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
          val colAlbum = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
          val colDuration = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
          val colTrack = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
          val colYear = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
          val colMime = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
          val colSize = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
          val colDateModified = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
          val colDateAdded = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
          @Suppress("DEPRECATION")
          val colData = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
          val colRelPath =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
              cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
            } else -1
          val colDisplayName = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
          val colGenre =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
              cursor.getColumnIndex(MediaStore.Audio.Media.GENRE)
            } else -1

          while (cursor.moveToNext()) {
            totalInStore++
            val id = cursor.getLong(colId)
            val sizeBytes = cursor.getLong(colSize)
            val dateModifiedSec = cursor.getLong(colDateModified)
            val path = extractPath(cursor, id, colData, colRelPath, colDisplayName)

            val prev = remaining.remove(id)
            val needsUpsert =
              if (prev == null) {
                addedCount++
                true
              } else if (
                prev.path != path ||
                  prev.sizeBytes != sizeBytes ||
                  prev.dateModifiedSec != dateModifiedSec
              ) {
                updatedCount++
                true
              } else {
                false
              }

            if (needsUpsert) {
              val contentUri =
                ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                  .toString()
              val albumId = cursor.getLong(colAlbumId)
              val rawTitle = cursor.getString(colTitle)?.trim().orEmpty()
              val rawArtist = cursor.getString(colArtist)?.trim().orEmpty()
              val rawAlbum = cursor.getString(colAlbum)?.trim().orEmpty()

              val cleanTitle =
                rawTitle.ifEmpty {
                  path.substringAfterLast('/').substringBeforeLast('.').ifEmpty { "Unknown Track" }
                }
              val cleanArtist =
                if (rawArtist.isEmpty() || rawArtist.equals("<unknown>", ignoreCase = true)) {
                  "Unknown Artist"
                } else {
                  rawArtist
                }
              val cleanAlbum =
                if (rawAlbum.isEmpty() || rawAlbum.equals("<unknown>", ignoreCase = true)) {
                  "Unknown Album"
                } else {
                  rawAlbum
                }

              val rawGenre =
                if (colGenre >= 0) cursor.getString(colGenre)?.trim().orEmpty() else ""

              toUpsert.add(
                SongEntity(
                  id = id,
                  contentUri = contentUri,
                  title = cleanTitle,
                  artist = cleanArtist,
                  albumId = albumId,
                  album = cleanAlbum,
                  durationMs = cursor.getLong(colDuration).coerceAtLeast(0L),
                  trackNumber = cursor.getInt(colTrack),
                  year = cursor.getInt(colYear),
                  mimeType = cursor.getString(colMime).orEmpty(),
                  path = path,
                  sizeBytes = sizeBytes,
                  dateModifiedSec = dateModifiedSec,
                  dateAddedSec = cursor.getLong(colDateAdded),
                  albumArtUri = "content://media/external/audio/albumart/$albumId",
                  genre = rawGenre,
                )
              )
            }
          }
        }

        val toDeleteIds = remaining.keys.toList()
        if (toUpsert.isNotEmpty() || toDeleteIds.isNotEmpty()) {
          database.withTransaction {
            toDeleteIds.chunked(500).forEach { chunk -> songDao.deleteSongsByIds(chunk) }
            toUpsert.chunked(500).forEach { chunk -> songDao.upsertSongs(chunk) }
          }
        }

        ScanResult.Success(
          totalInMediaStore = totalInStore,
          addedCount = addedCount,
          updatedCount = updatedCount,
          deletedCount = toDeleteIds.size,
          durationMs = System.currentTimeMillis() - startTimeMs,
        )
      } catch (_: SecurityException) {
        ScanResult.PermissionDenied
      } catch (_: android.database.sqlite.SQLiteFullException) {
        ScanResult.Error("Low device storage: could not save music library changes")
      } catch (t: Throwable) {
        ScanResult.Error(t.message ?: "Failed to scan MediaStore audio library")
      }
    }

  private fun buildProjection(): Array<String> {
    val base =
      mutableListOf(
        MediaStore.Audio.Media._ID,
        MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.ALBUM_ID,
        MediaStore.Audio.Media.ALBUM,
        MediaStore.Audio.Media.DURATION,
        MediaStore.Audio.Media.TRACK,
        MediaStore.Audio.Media.YEAR,
        MediaStore.Audio.Media.MIME_TYPE,
        MediaStore.Audio.Media.SIZE,
        MediaStore.Audio.Media.DATE_MODIFIED,
        MediaStore.Audio.Media.DATE_ADDED,
        @Suppress("DEPRECATION") MediaStore.Audio.Media.DATA,
        MediaStore.Audio.Media.DISPLAY_NAME,
      )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      base.add(MediaStore.Audio.Media.RELATIVE_PATH)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      base.add(MediaStore.Audio.Media.GENRE)
    }
    return base.toTypedArray()
  }

  private fun extractPath(
    cursor: Cursor,
    id: Long,
    colData: Int,
    colRelPath: Int,
    colDisplayName: Int,
  ): String {
    val dataPath = if (colData >= 0) cursor.getString(colData)?.trim().orEmpty() else ""
    if (dataPath.isNotEmpty()) return dataPath

    val relPath = if (colRelPath >= 0) cursor.getString(colRelPath)?.trim().orEmpty() else ""
    val displayName =
      if (colDisplayName >= 0) cursor.getString(colDisplayName)?.trim().orEmpty() else ""
    if (relPath.isNotEmpty() || displayName.isNotEmpty()) {
      return "$relPath$displayName"
    }
    return id.toString()
  }
}
