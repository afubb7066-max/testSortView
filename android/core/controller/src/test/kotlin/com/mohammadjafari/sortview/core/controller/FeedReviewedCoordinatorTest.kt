package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.data.session.ReviewedStore
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FeedReviewedCoordinatorTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun loadsFolderMarksAndSupportsToggleUndo() = runBlocking {
        val filesDir = tmp.newFolder("files")
        val folder = tmp.newFolder("folder")
        val file = File(folder, "photo.jpg").apply { writeText("original") }
        val scope = testScope()
        try {
            val state = MutableStateFlow(SortUiState())
            val coordinator = coordinator(filesDir, scope, state)
            coordinator.openFolder(folder.path)
            awaitReady(state)
            assertEquals(0, state.value.reviewedCount)

            assertFalse(coordinator.toggle(file.path))
            assertEquals(1, state.value.reviewedCount)
            assertTrue(file.path in state.value.reviewedPaths)
            assertTrue(file.path in state.value.checkedReviewedPaths)

            assertTrue(coordinator.toggle(file.path))
            assertEquals(0, state.value.reviewedCount)
            assertFalse(file.path in state.value.reviewedPaths)

            coordinator.setReviewed(file.path, reviewed = true)
            assertEquals(1, state.value.reviewedCount)
            coordinator.setReviewed(file.path, reviewed = false)
            assertEquals(0, state.value.reviewedCount)

            coordinator.setReviewed(file.path, reviewed = true)
            coordinator.clear()
            assertEquals(0, state.value.reviewedCount)
            assertTrue(state.value.reviewedPaths.isEmpty())
            assertTrue(ReviewedStore(filesDir, folder.path, TEST_VOLUME, scope).reviewedPaths().isEmpty())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun pageCheckRemovesAChangedFingerprintLazily() = runBlocking {
        val filesDir = tmp.newFolder("files")
        val folder = tmp.newFolder("folder")
        val file = File(folder, "photo.jpg").apply { writeText("old") }
        val scope = testScope()
        try {
            val originalSize = file.length()
            val originalMtime = file.lastModified()
            val seed = ReviewedStore(filesDir, folder.path, TEST_VOLUME, scope, debounceMillis = LONG_DEBOUNCE)
            seed.mark(file.path, originalSize, originalMtime)
            assertTrue(seed.flush())

            val state = MutableStateFlow(SortUiState())
            val coordinator = coordinator(filesDir, scope, state)
            coordinator.openFolder(folder.path)
            awaitReady(state)
            assertTrue(file.path in state.value.reviewedPaths)

            file.writeText("a different and larger payload")
            coordinator.checkPage(file.path)
            withTimeout(TIMEOUT_MS) {
                while (file.path in state.value.reviewedPaths) delay(POLL_MS)
            }
            assertEquals(0, state.value.reviewedCount)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun folderLoadDoesNotFingerprintMarksUntilTheirPageSettles() = runBlocking {
        val filesDir = tmp.newFolder("files")
        val folder = tmp.newFolder("folder")
        val file = File(folder, "photo.jpg").apply { writeText("original") }
        val scope = testScope()
        try {
            val seed = ReviewedStore(filesDir, folder.path, TEST_VOLUME, scope, debounceMillis = LONG_DEBOUNCE)
            seed.mark(file.path, file.length(), file.lastModified())
            assertTrue(seed.flush())
            assertTrue(file.delete())

            val state = MutableStateFlow(SortUiState())
            val coordinator = coordinator(filesDir, scope, state)
            coordinator.openFolder(folder.path)
            awaitReady(state)

            assertEquals(1, state.value.reviewedCount)
            assertTrue(file.path in state.value.reviewedPaths)
            assertTrue(state.value.checkedReviewedPaths.isEmpty())

            coordinator.checkPage(file.path)
            withTimeout(TIMEOUT_MS) {
                while (file.path in state.value.reviewedPaths) delay(POLL_MS)
            }
            assertEquals(0, state.value.reviewedCount)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun openingAnotherFolderLoadsOnlyItsReviewedSet() = runBlocking {
        val filesDir = tmp.newFolder("files")
        val firstFolder = tmp.newFolder("first")
        val secondFolder = tmp.newFolder("second")
        val firstFile = File(firstFolder, "first.jpg").apply { writeText("first") }
        val scope = testScope()
        try {
            val seed = ReviewedStore(filesDir, firstFolder.path, TEST_VOLUME, scope, debounceMillis = LONG_DEBOUNCE)
            seed.mark(firstFile.path, firstFile.length(), firstFile.lastModified())
            assertTrue(seed.flush())

            val state = MutableStateFlow(SortUiState())
            val coordinator = coordinator(filesDir, scope, state)
            coordinator.openFolder(firstFolder.path)
            awaitReady(state)
            assertTrue(firstFile.path in state.value.reviewedPaths)

            coordinator.openFolder(secondFolder.path)
            awaitReady(state)
            assertEquals(0, state.value.reviewedCount)
            assertTrue(state.value.reviewedPaths.isEmpty())
        } finally {
            scope.cancel()
        }
    }

    private fun coordinator(
        filesDir: File,
        scope: CoroutineScope,
        state: MutableStateFlow<SortUiState>,
    ) = FeedReviewedCoordinator(
        scope = scope,
        state = state,
        storeForFolder = { path, volume ->
            ReviewedStore(filesDir, path, volume, scope, debounceMillis = LONG_DEBOUNCE)
        },
        volumeIdForFolder = { TEST_VOLUME },
        ioDispatcher = Dispatchers.IO,
    )

    private suspend fun awaitReady(state: MutableStateFlow<SortUiState>) {
        withTimeout(TIMEOUT_MS) {
            while (!state.value.reviewedStoreReady) delay(POLL_MS)
        }
    }

    private fun testScope() = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    companion object {
        private const val TEST_VOLUME = "feed-reviewed-test-volume"
        private const val LONG_DEBOUNCE = 60_000L
        private const val TIMEOUT_MS = 5_000L
        private const val POLL_MS = 10L
    }
}
