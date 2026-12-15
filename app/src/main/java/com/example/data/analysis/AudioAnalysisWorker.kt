package com.example.data.analysis

import android.content.Context
import android.os.Process
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.data.db.AppDatabase
import com.example.data.db.SongAnalysisEntity
import com.example.data.db.SongEntity
import com.example.data.scanner.AudioPermissions
import com.example.data.settings.MixSettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

class AudioAnalysisWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  private val database = AppDatabase.getInstance(appContext)
  private val analysisDao = database.songAnalysisDao()
  private val songTagDao = database.songTagDao()
  private val settingsRepository = MixSettingsRepository.getInstance(appContext)
  private val analyzer = SpectralOnsetAudioAnalyzer(appContext)
  private val tagger: SongTagger = RuleBasedSongTagger()

  override suspend fun doWork(): Result {
    if (!AudioPermissions.hasAudioPermission(applicationContext)) {
      return Result.success()
    }
    if (AnalysisPriorityStore.isPlaybackActive.value || isStopped) {
      return Result.success()
    }
    DeviceHealthMonitor.checkPauseReason(applicationContext)?.let { reason ->
      AnalysisPriorityStore.setPausedReason(reason)
      return Result.retry()
    }

    val settings = settingsRepository.settingsFlow.first()
    val detectInstruments = settings.instrumentTaggingEnabled

    Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
    AnalysisPriorityStore.setWorkerRunning(true, null)

    try {
      val concurrencyLimit = Semaphore(PARALLEL_JOBS)
      val analysisDispatcher = Dispatchers.Default.limitedParallelism(PARALLEL_JOBS)

      // Pass 1: Analyze unanalyzed tracks and immediately assign auto genre & mood tags
      while (!isStopped && !AnalysisPriorityStore.isPlaybackActive.value) {
        val pauseReason = DeviceHealthMonitor.checkPauseReason(applicationContext)
        if (pauseReason != null) {
          AnalysisPriorityStore.setPausedReason(pauseReason)
          return Result.retry()
        }

        val batch = fetchNextPriorityBatch(BATCH_SIZE)
        if (batch.isEmpty()) break

        coroutineScope {
          batch
            .map { song ->
              async(analysisDispatcher) {
                concurrencyLimit.withPermit {
                  if (
                    isStopped ||
                    AnalysisPriorityStore.isPlaybackActive.value ||
                    DeviceHealthMonitor.checkPauseReason(applicationContext) != null
                  ) {
                    return@withPermit
                  }
                  AnalysisPriorityStore.setWorkerRunning(true, song.title)
                  analyzeAndCacheSong(song, detectInstruments = detectInstruments)
                }
              }
            }
            .awaitAll()
        }
      }

      // Pass 2: Lightweight tagging for songs already analyzed earlier (resumable, skips during playback)
      while (!isStopped && !AnalysisPriorityStore.isPlaybackActive.value) {
        val pauseReason = DeviceHealthMonitor.checkPauseReason(applicationContext)
        if (pauseReason != null) {
          AnalysisPriorityStore.setPausedReason(pauseReason)
          return Result.retry()
        }

        val untaggedBatch = fetchNextTaggingBatch(TAG_BATCH_SIZE)
        if (untaggedBatch.isEmpty()) break

        for (song in untaggedBatch) {
          if (isStopped || AnalysisPriorityStore.isPlaybackActive.value) break
          AnalysisPriorityStore.setWorkerRunning(true, song.title)
          val analysis = analysisDao.getAnalysisForSong(song.id)
          tagAndSavePreservingUserEdits(song, analysis)
        }
      }

      // Pass 3 (optional): Segment-only mix-zone instrument tagging on already-analyzed songs
      if (detectInstruments) {
        while (!isStopped && !AnalysisPriorityStore.isPlaybackActive.value) {
          val pauseReason = DeviceHealthMonitor.checkPauseReason(applicationContext)
          if (pauseReason != null) {
            AnalysisPriorityStore.setPausedReason(pauseReason)
            return Result.retry()
          }

          val batch = fetchNextInstrumentBatch(BATCH_SIZE)
          if (batch.isEmpty()) break

          coroutineScope {
            batch
              .map { song ->
                async(analysisDispatcher) {
                  concurrencyLimit.withPermit {
                    if (
                      isStopped ||
                      AnalysisPriorityStore.isPlaybackActive.value ||
                      DeviceHealthMonitor.checkPauseReason(applicationContext) != null
                    ) {
                      return@withPermit
                    }
                    AnalysisPriorityStore.setWorkerRunning(true, "Instruments: ${song.title}")
                    backfillMixZoneInstruments(song)
                  }
                }
              }
              .awaitAll()
          }
        }
      }

      AnalysisPriorityStore.setPausedReason(null)
      return Result.success()
    } catch (_: android.database.sqlite.SQLiteFullException) {
      AnalysisPriorityStore.setPausedReason("Low storage")
      return Result.retry()
    } catch (_: SecurityException) {
      return Result.success()
    } finally {
      AnalysisPriorityStore.setWorkerRunning(false, null)
    }
  }

  private suspend fun fetchNextPriorityBatch(limit: Int): List<SongEntity> {
    val priorityIds = AnalysisPriorityStore.prioritySongIds.value
    if (priorityIds.isNotEmpty()) {
      val unanalyzedPriority = analysisDao.getUnanalyzedSongsInIds(priorityIds)
      if (unanalyzedPriority.isNotEmpty()) {
        val rankById = priorityIds.withIndex().associate { it.value to it.index }
        return unanalyzedPriority
          .sortedBy { rankById[it.id] ?: Int.MAX_VALUE }
          .take(limit)
      }
    }
    return analysisDao.getNextUnanalyzedSongs(limit)
  }

  private suspend fun fetchNextTaggingBatch(limit: Int): List<SongEntity> {
    val priorityIds = AnalysisPriorityStore.prioritySongIds.value
    if (priorityIds.isNotEmpty()) {
      val untaggedPriority = songTagDao.getAnalyzedPrioritySongsWithoutTags(priorityIds)
      if (untaggedPriority.isNotEmpty()) {
        val rankById = priorityIds.withIndex().associate { it.value to it.index }
        return untaggedPriority
          .sortedBy { rankById[it.id] ?: Int.MAX_VALUE }
          .take(limit)
      }
    }
    return songTagDao.getNextAnalyzedSongsWithoutTags(limit)
  }

  private suspend fun fetchNextInstrumentBatch(limit: Int): List<SongEntity> {
    val priorityIds = AnalysisPriorityStore.prioritySongIds.value
    if (priorityIds.isNotEmpty()) {
      val priority = analysisDao.getAnalyzedPrioritySongsWithoutInstruments(priorityIds, limit)
      if (priority.isNotEmpty()) {
        val rankById = priorityIds.withIndex().associate { it.value to it.index }
        return priority.sortedBy { rankById[it.id] ?: Int.MAX_VALUE }
      }
    }
    return analysisDao.getNextAnalyzedSongsWithoutInstruments(limit)
  }

  private suspend fun analyzeAndCacheSong(song: SongEntity, detectInstruments: Boolean) {
    val shouldAbort = { isStopped || AnalysisPriorityStore.isPlaybackActive.value }
    if (shouldAbort()) return

    val result =
      analyzer.analyze(
        song = song,
        shouldAbort = shouldAbort,
        detectMixZoneInstruments = detectInstruments,
      )
    if (shouldAbort()) return

    val entity =
      result?.toEntity()
        ?: SongAnalysisEntity(
          songId = song.id,
          fileSizeBytes = song.sizeBytes,
          dateModifiedSec = song.dateModifiedSec,
          durationMs = song.durationMs,
          bpm = 0f,
          bpmConfidence = 0f,
          firstBeatMs = 0L,
          downbeatPhase = 0,
          beatTimesMsCsv = "",
          energyCurveCsv = "",
          bassCurveCsv = "",
          drumCurveCsv = "",
          introEndMs = 0L,
          outroStartMs = song.durationMs,
          vocalStartMs = -1L,
          vocalEndMs = -1L,
          musicalKey = "",
          keyConfidence = 0f,
          loudnessDb = -60f,
          avgEnergy = 0f,
          avgBass = 0f,
          avgDrums = 0f,
          mixInPointMs = 0L,
          mixOutPointMs = song.durationMs,
          analyzedAtMs = System.currentTimeMillis(),
        )
    analysisDao.upsertAnalysis(entity)
    tagAndSavePreservingUserEdits(song, entity, result?.genrePrediction?.genre)
  }

  private suspend fun backfillMixZoneInstruments(song: SongEntity) {
    val shouldAbort = { isStopped || AnalysisPriorityStore.isPlaybackActive.value }
    if (shouldAbort()) return

    val scan = analyzer.analyzeMixZoneInstrumentsOnly(song, shouldAbort)
    if (shouldAbort()) return

    if (scan != null) {
      analysisDao.updateInstrumentTags(
        songId = song.id,
        introInstrumentsCsv = SpectralInstrumentTagger.toCsv(scan.introInstruments),
        outroInstrumentsCsv = SpectralInstrumentTagger.toCsv(scan.outroInstruments),
        instrumentSource = scan.instrumentSource,
        durationMs = scan.durationMs,
      )
    } else {
      // Mark attempted so corrupted/unreadable files aren't retried forever
      analysisDao.updateInstrumentTags(
        songId = song.id,
        introInstrumentsCsv = "",
        outroInstrumentsCsv = "",
        instrumentSource = "SKIPPED",
        durationMs = 0L,
      )
    }
    AnalysisPriorityStore.bumpTagRevision()
  }

  private suspend fun tagAndSavePreservingUserEdits(
    song: SongEntity,
    analysis: SongAnalysisEntity?,
    predictedGenre: String? = null,
  ) {
    val tagged = tagger.tag(song, analysis, predictedGenre)
    songTagDao.upsertAutoTagPreservingUserCorrection(
      songId = song.id,
      autoGenre = tagged.genre,
      autoMood = tagged.mood,
      isGenreFromMetadata = tagged.isGenreFromMetadata,
      taggedAtMs = System.currentTimeMillis(),
    )
    AnalysisPriorityStore.bumpTagRevision()
  }

  companion object {
    private const val PARALLEL_JOBS = 2
    private const val BATCH_SIZE = 4
    private const val TAG_BATCH_SIZE = 32
  }
}
