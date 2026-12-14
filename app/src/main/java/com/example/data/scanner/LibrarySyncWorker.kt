package com.example.data.scanner

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.repository.MusicLibraryRepository
import java.util.concurrent.TimeUnit

class LibrarySyncWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  override suspend fun doWork(): Result {
    if (!AudioPermissions.hasAudioPermission(applicationContext)) {
      return Result.success()
    }
    val repository = MusicLibraryRepository.getInstance(applicationContext)
    return when (repository.syncLibrary()) {
      is ScanResult.Success -> Result.success()
      ScanResult.PermissionDenied -> Result.success()
      is ScanResult.Error -> Result.retry()
    }
  }

  companion object {
    private const val ONE_TIME_WORK_NAME = "automix_library_sync_once"
    private const val PERIODIC_WORK_NAME = "automix_library_sync_periodic"

    fun enqueueImmediate(context: Context) {
      val constraints = Constraints.Builder().setRequiresStorageNotLow(true).build()
      val request = OneTimeWorkRequestBuilder<LibrarySyncWorker>().setConstraints(constraints).build()
      WorkManager.getInstance(context.applicationContext)
        .enqueueUniqueWork(ONE_TIME_WORK_NAME, ExistingWorkPolicy.KEEP, request)
    }

    fun schedulePeriodic(context: Context) {
      val constraints =
        Constraints.Builder()
          .setRequiresBatteryNotLow(true)
          .setRequiresStorageNotLow(true)
          .build()
      val request =
        PeriodicWorkRequestBuilder<LibrarySyncWorker>(6, TimeUnit.HOURS)
          .setConstraints(constraints)
          .build()
      WorkManager.getInstance(context.applicationContext)
        .enqueueUniquePeriodicWork(
          PERIODIC_WORK_NAME,
          ExistingPeriodicWorkPolicy.KEEP,
          request,
        )
    }
  }
}
