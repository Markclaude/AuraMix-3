package com.example

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.data.analysis.AnalysisPriorityStore
import com.example.data.analysis.AnalysisScheduler
import com.example.data.analysis.DeviceHealthMonitor
import com.example.data.scanner.AudioPermissions
import com.example.data.scanner.LibrarySyncWorker
import com.example.data.settings.MixSettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AutoMixApp : Application(), ImageLoaderFactory {
  private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onCreate() {
    super.onCreate()
    if (AudioPermissions.hasAudioPermission(this)) {
      LibrarySyncWorker.schedulePeriodic(this)
      appScope.launch {
        val reason = DeviceHealthMonitor.checkPauseReason(this@AutoMixApp)
        AnalysisPriorityStore.setPausedReason(reason)
        if (reason == null) {
          val settings = MixSettingsRepository.getInstance(this@AutoMixApp).settingsFlow.first()
          AnalysisScheduler.scheduleIfIdle(this@AutoMixApp, settings.analyzeOnlyWhileCharging)
        }
      }
    }
  }

  override fun newImageLoader(): ImageLoader =
    ImageLoader.Builder(this)
      .memoryCache {
        MemoryCache.Builder(this)
          .maxSizePercent(0.15)
          .build()
      }
      .diskCache {
        DiskCache.Builder()
          .directory(cacheDir.resolve("album_art_cache"))
          .maxSizeBytes(32L * 1024L * 1024L)
          .build()
      }
      .allowRgb565(true)
      .crossfade(150)
      .build()
}
