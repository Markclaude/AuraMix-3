package com.example

import com.example.data.db.SongSyncSnapshot
import com.example.data.scanner.LibraryDiffPlanner
import com.example.data.scanner.MediaStoreRowMetadata
import com.example.ui.components.formatDurationMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryDiffPlannerTest {

  @Test
  fun `unchanged tracks are skipped while new modified and deleted tracks are detected`() {
    val existing =
      listOf(
        SongSyncSnapshot(id = 1L, path = "/music/a.mp3", sizeBytes = 1000L, dateModifiedSec = 500L),
        SongSyncSnapshot(id = 2L, path = "/music/b.mp3", sizeBytes = 2000L, dateModifiedSec = 600L),
        SongSyncSnapshot(id = 3L, path = "/music/c.mp3", sizeBytes = 3000L, dateModifiedSec = 700L),
        SongSyncSnapshot(id = 4L, path = "/music/d.mp3", sizeBytes = 4000L, dateModifiedSec = 800L),
      )

    val incoming =
      listOf(
        // Unchanged
        MediaStoreRowMetadata(id = 1L, path = "/music/a.mp3", sizeBytes = 1000L, dateModifiedSec = 500L),
        // Modified size
        MediaStoreRowMetadata(id = 2L, path = "/music/b.mp3", sizeBytes = 2048L, dateModifiedSec = 600L),
        // Moved path
        MediaStoreRowMetadata(id = 3L, path = "/music/new/c.mp3", sizeBytes = 3000L, dateModifiedSec = 700L),
        // Newly added (id 4 missing -> deleted)
        MediaStoreRowMetadata(id = 5L, path = "/music/e.mp3", sizeBytes = 5000L, dateModifiedSec = 900L),
      )

    val (changedOrNewIds, plan) = LibraryDiffPlanner.classifyChanges(existing, incoming)

    assertEquals(setOf(2L, 3L, 5L), changedOrNewIds)
    assertEquals(1, plan.newCount)
    assertEquals(2, plan.updatedCount)
    assertEquals(listOf(4L), plan.idsToDelete)
  }

  @Test
  fun `modified date change triggers update`() {
    val existing =
      listOf(SongSyncSnapshot(id = 10L, path = "/music/x.flac", sizeBytes = 9000L, dateModifiedSec = 100L))
    val incoming =
      listOf(MediaStoreRowMetadata(id = 10L, path = "/music/x.flac", sizeBytes = 9000L, dateModifiedSec = 101L))

    val (changedOrNewIds, plan) = LibraryDiffPlanner.classifyChanges(existing, incoming)

    assertTrue(changedOrNewIds.contains(10L))
    assertEquals(0, plan.newCount)
    assertEquals(1, plan.updatedCount)
    assertTrue(plan.idsToDelete.isEmpty())
  }

  @Test
  fun `formatDurationMs formats minutes and hours properly`() {
    assertEquals("0:00", formatDurationMs(0L))
    assertEquals("3:05", formatDurationMs(185_000L))
    assertEquals("1:02:09", formatDurationMs(3_729_000L))
  }
}
