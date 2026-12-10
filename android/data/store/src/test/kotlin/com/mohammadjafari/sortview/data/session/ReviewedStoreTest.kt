package com.mohammadjafari.sortview.data.session

import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReviewedStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun markRoundTripsAndUnmarkActsAsUndo() {
        val filesDir = tmp.newFolder("files")
        val folder = tmp.newFolder("folder")
        val scope = testScope()
        try {
            val store = store(filesDir, folder, scope)
            val unusualPath = "/folder/name with\ttab\nand newline.jpg"
            store.mark(unusualPath, size = 123L, mtime = 456L)
            assertTrue(store.flush())
            val tsv = reviewedFile(filesDir, folder)
            assertTrue(tsv.isFile)
            assertEquals(3, tsv.readLines().single().split('\t').size)

            val reopened = store(filesDir, folder, scope)
            assertTrue(reopened.isReviewed(unusualPath, size = 123L, mtime = 456L))
            reopened.unmark(unusualPath)
            assertTrue(reopened.flush())

            val afterUndo = store(filesDir, folder, scope)
            assertFalse(afterUndo.isReviewed(unusualPath, size = 123L, mtime = 456L))
            assertEquals(0, afterUndo.count())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun mutationsPersistAfterTheDebounceWithoutExplicitFlush() = runBlocking {
        val filesDir = tmp.newFolder("files")
        val folder = tmp.newFolder("folder")
        val scope = testScope()
        try {
            val store = store(filesDir, folder, scope, debounceMillis = 40L)
            store.mark("/folder/first.jpg", 10L, 100L)
            delay(20L)
            store.mark("/folder/second.jpg", 20L, 200L)

            val tsv = reviewedFile(filesDir, folder)
            withTimeout(5_000L) {
                while (!tsv.isFile || tsv.readLines().size != 2) delay(10L)
            }
            val reopened = store(filesDir, folder, scope)
            assertTrue(reopened.isReviewed("/folder/first.jpg", 10L, 100L))
            assertTrue(reopened.isReviewed("/folder/second.jpg", 20L, 200L))
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun changedSizeOrMtimeInvalidatesTheSavedFingerprintLazily() {
        val filesDir = tmp.newFolder("files")
        val folder = tmp.newFolder("folder")
        val scope = testScope()
        try {
            val store = store(filesDir, folder, scope)
            store.mark("/folder/photo.jpg", size = 100L, mtime = 200L)
            assertTrue(store.flush())

            val reopened = store(filesDir, folder, scope)
            assertFalse(reopened.isReviewed("/folder/photo.jpg", size = 101L, mtime = 200L))
            assertEquals(0, reopened.count())
            reopened.mark("/folder/photo.jpg", size = 101L, mtime = 200L)
            assertTrue(reopened.isReviewed("/folder/photo.jpg", size = 101L, mtime = 200L))
            assertFalse(reopened.isReviewed("/folder/photo.jpg", size = 101L, mtime = 201L))
            assertEquals(0, reopened.count())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun reviewedPathsSnapshotsWithoutValidatingOrChangingLruOrder() {
        val filesDir = tmp.newFolder("files")
        val folder = tmp.newFolder("folder")
        val scope = testScope()
        try {
            val store = store(filesDir, folder, scope, maxEntries = 2)
            store.mark("/folder/a", 1L, 1L)
            store.mark("/folder/b", 2L, 2L)

            assertEquals(setOf("/folder/a", "/folder/b"), store.reviewedPaths())
            store.mark("/folder/c", 3L, 3L)

            val remaining = store.reviewedPaths()
            assertFalse("/folder/a" in remaining)
            assertTrue("/folder/b" in remaining)
            assertTrue("/folder/c" in remaining)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun pruneMissingRemovesOnlyEntriesAbsentFromTheCompletedListing() {
        val filesDir = tmp.newFolder("files")
        val folder = tmp.newFolder("folder")
        val scope = testScope()
        try {
            val store = store(filesDir, folder, scope)
            store.mark("/folder/keep.jpg", 1L, 10L)
            store.mark("/folder/remove.jpg", 2L, 20L)
            assertTrue(store.flush())

            assertEquals(1, store.pruneMissing(setOf("/folder/keep.jpg")))
            assertEquals(1, store.count())
            assertTrue(store.flush())
            val reopened = store(filesDir, folder, scope)
            assertTrue(reopened.isReviewed("/folder/keep.jpg", 1L, 10L))
            assertFalse(reopened.isReviewed("/folder/remove.jpg", 2L, 20L))
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun clearRemovesAndPersistsAnEmptyFolderSet() {
        val filesDir = tmp.newFolder("files")
        val folder = tmp.newFolder("folder")
        val scope = testScope()
        try {
            val store = store(filesDir, folder, scope)
            store.mark("/folder/one.jpg", 1L, 10L)
            store.mark("/folder/two.jpg", 2L, 20L)
            assertTrue(store.flush())

            store.clear()
            assertEquals(0, store.count())
            assertTrue(store.flush())
            assertEquals(0, store(filesDir, folder, scope).count())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun accessOrderEvictsTheLeastRecentlyUsedEntry() {
        val filesDir = tmp.newFolder("files")
        val folder = tmp.newFolder("folder")
        val scope = testScope()
        try {
            val store = store(filesDir, folder, scope, maxEntries = 3)
            store.mark("/folder/a", 1L, 1L)
            store.mark("/folder/b", 2L, 2L)
            store.mark("/folder/c", 3L, 3L)
            assertTrue(store.isReviewed("/folder/a", 1L, 1L)) // make A newer than B
            store.mark("/folder/d", 4L, 4L)

            assertEquals(3, store.count())
            assertFalse(store.isReviewed("/folder/b", 2L, 2L))
            assertTrue(store.isReviewed("/folder/a", 1L, 1L))
            assertTrue(store.isReviewed("/folder/d", 4L, 4L))
            assertTrue(store.flush())

            val reopened = store(filesDir, folder, scope, maxEntries = 3)
            assertEquals(3, reopened.count())
            reopened.mark("/folder/e", 5L, 5L)
            assertFalse(reopened.isReviewed("/folder/c", 3L, 3L))
            assertTrue(reopened.isReviewed("/folder/a", 1L, 1L))
            assertTrue(reopened.isReviewed("/folder/d", 4L, 4L))
            assertTrue(reopened.isReviewed("/folder/e", 5L, 5L))
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun defaultCapacityIsFiftyThousandEntries() {
        val filesDir = tmp.newFolder("files")
        val folder = tmp.newFolder("folder")
        val scope = testScope()
        try {
            val store = store(filesDir, folder, scope)
            for (index in 0..ReviewedStore.MAX_ENTRIES) {
                store.mark("/folder/file-$index", index.toLong(), index.toLong())
            }

            assertEquals(ReviewedStore.MAX_ENTRIES, store.count())
            assertFalse(store.isReviewed("/folder/file-0", 0L, 0L))
            assertTrue(
                store.isReviewed(
                    "/folder/file-${ReviewedStore.MAX_ENTRIES}",
                    ReviewedStore.MAX_ENTRIES.toLong(),
                    ReviewedStore.MAX_ENTRIES.toLong(),
                ),
            )
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun lookupRemainsPracticalWithTwentyThousandRecords() {
        val filesDir = tmp.newFolder("files")
        val folder = tmp.newFolder("folder")
        val scope = testScope()
        try {
            val store = store(filesDir, folder, scope)
            val count = 20_000
            repeat(count) { index ->
                store.mark("/folder/perf-$index", index.toLong(), (index * 2L))
            }

            val started = System.nanoTime()
            var matches = 0
            repeat(count) { index ->
                if (store.isReviewed("/folder/perf-$index", index.toLong(), index * 2L)) matches++
            }
            val elapsed = System.nanoTime() - started
            assertEquals(count, matches)
            assertTrue(
                "20,000 O(1) fingerprint lookups took ${TimeUnit.NANOSECONDS.toMillis(elapsed)}ms",
                elapsed < TimeUnit.SECONDS.toNanos(15),
            )
        } finally {
            scope.cancel()
        }
    }

    private fun store(
        filesDir: File,
        folder: File,
        scope: CoroutineScope,
        maxEntries: Int = ReviewedStore.MAX_ENTRIES,
        debounceMillis: Long = TEST_DEBOUNCE_MS,
    ) = ReviewedStore(
        filesDir = filesDir,
        folderPath = folder.path,
        volumeId = TEST_VOLUME,
        scope = scope,
        maxEntries = maxEntries,
        debounceMillis = debounceMillis,
        ioDispatcher = Dispatchers.IO,
    )

    private fun reviewedFile(filesDir: File, folder: File) = File(
        File(filesDir, ReviewedStore.REVIEWED_DIRECTORY),
        "${FolderSessionStore.folderKey(TEST_VOLUME, folder.path)}.tsv",
    )

    private fun testScope() = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    companion object {
        private const val TEST_VOLUME = "reviewed-test-volume"
        private const val TEST_DEBOUNCE_MS = 60_000L
    }
}
