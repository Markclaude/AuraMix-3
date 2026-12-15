package com.example.data.analysis

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.StatFs

object DeviceHealthMonitor {
  private const val LOW_BATTERY_PCT_THRESHOLD = 15
  private const val MIN_FREE_STORAGE_BYTES = 50L * 1024L * 1024L // 50 MB

  fun isLowBattery(context: Context): Boolean {
    val batteryStatus =
      try {
        context.applicationContext.registerReceiver(
          null,
          IntentFilter(Intent.ACTION_BATTERY_CHANGED),
        )
      } catch (_: Throwable) {
        null
      }

    if (batteryStatus != null) {
      val status = batteryStatus.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
      val isCharging =
        status == BatteryManager.BATTERY_STATUS_CHARGING ||
          status == BatteryManager.BATTERY_STATUS_FULL
      if (isCharging) return false

      val level = batteryStatus.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
      val scale = batteryStatus.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
      if (level >= 0 && scale > 0) {
        val pct = (level * 100f / scale.toFloat()).toInt()
        return pct <= LOW_BATTERY_PCT_THRESHOLD
      }
    }

    val bm = context.applicationContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    val capacity = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
    val charging = bm?.isCharging == true
    return !charging && capacity in 1..LOW_BATTERY_PCT_THRESHOLD
  }

  fun isLowStorage(context: Context): Boolean {
    return try {
      val stat = StatFs(context.applicationContext.filesDir.absolutePath)
      stat.availableBytes < MIN_FREE_STORAGE_BYTES
    } catch (_: Throwable) {
      false
    }
  }

  fun checkPauseReason(context: Context): String? =
    when {
      isLowStorage(context) -> "Low storage"
      isLowBattery(context) -> "Low battery"
      else -> null
    }
}
