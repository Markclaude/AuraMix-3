package com.example.data.analysis

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.scanner.AudioPermissions

object AnalysisScheduler {
  private const val WORK_NAME = "automix_background_audio_analysis"

  fun scheduleIfIdle(
    context: Context,
    chargingOnly: Boolean,
    replaceExisting: Boolean = false,
  ) {
    val appCtx = context.applicationContext
    if (!AudioPermissions.hasAudioPermission(appCtx)) return
    if (AnalysisPriorityStore.isPlaybackActive.value) return

    val constraints =
      Constraints.Builder()
        .setRequiresCharging(chargingOnly)
        .setRequiresBatteryNotLow(true)
        .setRequiresStorageNotLow(true)
        .build()

    val request =
      OneTimeWorkRequestBuilder<AudioAnalysisWorker>()
        .setConstraints(constraints)
        .build()

    val policy =
      if (replaceExisting) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP

    WorkManager.getInstance(appCtx).enqueueUniqueWork(WORK_NAME, policy, request)
  }

  fun cancelRunning(context: Context) {
    WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK_NAME)
  }
}
