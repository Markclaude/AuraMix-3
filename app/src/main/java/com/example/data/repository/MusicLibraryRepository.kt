package com.example.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.example.data.analysis.AnalysisPriorityStore
import com.example.data.db.AlbumSummary
import com.example.data.db.AppDatabase
import com.example.data.db.ArtistSummary
import com.example.data.db.PlaylistEntity
import com.example.data.db.PlaylistSongCrossRef
import com.example.data.db.PlaylistSummary
import com.example.data.db.SongEntity
import com.example.data.db.SongTagEntity
import com.example.data.db.TagBucketSummary
import com.example.data.db.TransitionHistoryEntity
import com.example.data.scanner.MediaStoreScanner
import com.example.data.scanner.ScanResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class MusicLibraryRepository private constructor(context: Context) {
  private val database = AppDatabase.getInstance(context)
  private val songDao = database.songDao()
  private val playlistDao = database.playlistDao()
  private val songAnalysisDao = database.songAnalysisDao()
  private val songTagDao = database.songTagDao()
  private val transitionHistoryDao = database.transitionHistoryDao()
  private val scanner = MediaStoreScanner(context.applicationContext, database)

  fun observeSongs(query: String): Flow<List<SongEntity>> {
    val clean = query.trim()
    return if (clean.isEmpty()) songDao.observeAllSongs() else songDao.searchSongs(clean)
  }

  suspend fun getSongsPage(query: String, limit: Int, offset: Int): List<SongEntity> =
    withContext(Dispatchers.IO) {
      val clean = query.trim()
      if (clean.isEmpty()) songDao.getSongsPage(limit, offset)
      else songDao.searchSongsPage(clean, limit, offset)
    }

  suspend fun getSongsSnapshot(query: String): List<SongEntity> =
    withContext(Dispatchers.IO) {
      val clean = query.trim()
      if (clean.isEmpty()) songDao.getAllSongsSnapshot()
      else songDao.searchSongsSnapshot(clean)
    }

  suspend fun getExistingSongsInOrder(ids: List<Long>): List<SongEntity> =
    withContext(Dispatchers.IO) {
      if (ids.isEmpty()) return@withContext emptyList()
      val byId = HashMap<Long, SongEntity>(ids.size)
      ids.distinct().chunked(500).forEach { chunk ->
        songDao.getSongsByIds(chunk).forEach { song -> byId[song.id] = song }
      }
      ids.mapNotNull { byId[it] }
    }

  suspend fun resetForReanalysis() {
    withContext(Dispatchers.IO) {
      database.withTransaction {
        songAnalysisDao.clearAllAnalyses()
        songTagDao.clearAutoTags()
        songTagDao.deleteEmptyUserTags()
      }
      AnalysisPriorityStore.bumpTagRevision()
    }
  }

  fun observeArtists(query: String): Flow<List<ArtistSummary>> {
    val clean = query.trim()
    return if (clean.isEmpty()) songDao.observeArtists() else songDao.searchArtists(clean)
  }

  fun observeAlbums(query: String): Flow<List<AlbumSummary>> {
    val clean = query.trim()
    return if (clean.isEmpty()) songDao.observeAlbums() else songDao.searchAlbums(clean)
  }

  fun observePlaylists(query: String): Flow<List<PlaylistSummary>> {
    val clean = query.trim()
    return if (clean.isEmpty()) playlistDao.observePlaylists() else playlistDao.searchPlaylists(clean)
  }

  fun observeAllTagsMap(): Flow<Map<Long, SongTagEntity>> =
    songTagDao.observeAllTags().map { list -> list.associateBy { it.songId } }

  fun observeGenreSummaries(query: String): Flow<List<TagBucketSummary>> {
    val clean = query.trim()
    return if (clean.isEmpty()) {
      songTagDao.observeGenreSummaries()
    } else {
      songTagDao.searchGenreSummaries(clean)
    }
  }

  fun observeMoodSummaries(query: String): Flow<List<TagBucketSummary>> {
    val clean = query.trim()
    return if (clean.isEmpty()) {
      songTagDao.observeMoodSummaries()
    } else {
      songTagDao.searchMoodSummaries(clean)
    }
  }

  fun observeSongsByGenre(genre: String): Flow<List<SongEntity>> =
    songTagDao.observeSongsByGenre(genre)

  fun observeSongsByMood(mood: String): Flow<List<SongEntity>> =
    songTagDao.observeSongsByMood(mood)

  suspend fun saveUserTagCorrection(
    songId: Long,
    userGenre: String?,
    userMood: String?,
  ) {
    val cleanGenre = userGenre?.trim()?.takeIf { it.isNotEmpty() }
    val cleanMood = userMood?.trim()?.takeIf { it.isNotEmpty() }
    songTagDao.saveUserCorrection(
      songId = songId,
      userGenre = cleanGenre,
      userMood = cleanMood,
      taggedAtMs = System.currentTimeMillis(),
    )
    AnalysisPriorityStore.bumpTagRevision()
  }

  fun observeSongsByArtist(artist: String): Flow<List<SongEntity>> =
    songDao.observeSongsByArtist(artist)

  fun observeSongsByAlbum(albumId: Long): Flow<List<SongEntity>> =
    songDao.observeSongsByAlbum(albumId)

  fun observeSongsForPlaylist(playlistId: Long): Flow<List<SongEntity>> =
    playlistDao.observeSongsForPlaylist(playlistId)

  fun observeSongIdsForPlaylist(playlistId: Long): Flow<List<Long>> =
    playlistDao.observeSongIdsForPlaylist(playlistId)

  fun observeSongCount(): Flow<Int> = songDao.observeSongCount()

  fun observeAnalyzedCount(): Flow<Int> = songTagDao.observeAnalyzedAndTaggedCount()

  fun observeInstrumentTaggedCount(): Flow<Int> = songAnalysisDao.observeInstrumentTaggedCount()

  fun observeAverageAnalysisMs(): Flow<Double?> = songAnalysisDao.observeAverageAnalysisMs()

  fun observeRecentTransitions(limit: Int = 25): Flow<List<TransitionHistoryEntity>> =
    transitionHistoryDao.observeRecent(limit)

  suspend fun clearTransitionHistory() {
    transitionHistoryDao.clearAll()
  }

  suspend fun syncLibrary(): ScanResult = scanner.scanAndSync()

  suspend fun createPlaylist(name: String): Long {
    val clean = name.trim()
    require(clean.isNotEmpty()) { "Playlist name cannot be blank" }
    return playlistDao.insertPlaylist(PlaylistEntity(name = clean))
  }

  suspend fun renamePlaylist(playlistId: Long, newName: String) {
    val clean = newName.trim()
    if (clean.isNotEmpty()) {
      playlistDao.renamePlaylist(playlistId, clean)
    }
  }

  suspend fun deletePlaylist(playlistId: Long) {
    playlistDao.deletePlaylist(playlistId)
  }

  suspend fun addSongsToPlaylist(playlistId: Long, songIds: List<Long>) {
    if (songIds.isEmpty()) return
    val startPos = playlistDao.getMaxPosition(playlistId) + 1
    val refs =
      songIds.mapIndexed { index, songId ->
        PlaylistSongCrossRef(playlistId = playlistId, songId = songId, position = startPos + index)
      }
    playlistDao.insertPlaylistSongs(refs)
  }

  suspend fun removeSongFromPlaylist(playlistId: Long, songId: Long) {
    playlistDao.removeSongFromPlaylist(playlistId, songId)
  }

  companion object {
    @Volatile private var instance: MusicLibraryRepository? = null

    fun getInstance(context: Context): MusicLibraryRepository =
      instance
        ?: synchronized(this) {
          instance ?: MusicLibraryRepository(context.applicationContext).also { instance = it }
        }
  }
}
