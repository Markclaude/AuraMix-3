package com.example.ui.components

import java.text.NumberFormat
import java.util.Locale

fun formatDurationMs(ms: Long): String {
  if (ms <= 0L) return "0:00"
  val totalSeconds = ms / 1000L
  val hours = totalSeconds / 3600L
  val minutes = (totalSeconds % 3600L) / 60L
  val seconds = totalSeconds % 60L
  return if (hours > 0L) {
    String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
  } else {
    String.format(Locale.US, "%d:%02d", minutes, seconds)
  }
}

fun formatTrackCount(count: Int): String =
  if (count == 1) "1 track" else "${formatCount(count)} tracks"

fun formatCount(count: Int): String =
  NumberFormat.getIntegerInstance(Locale.US).format(count)
