package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.data.session.FolderSession
import com.mohammadjafari.sortview.data.session.FolderSessionStore
import com.mohammadjafari.sortview.media.MediaGroup
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FeedSessionCoordinatorTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun pageChangesAreDebouncedAndOnlyTheLatestPositionIsWritten() {
        val folder = tmp.newFolder("feed")
        val store = FolderSessionStore(tmp.newFolder("files"))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val coordinator = coordinator(scope, store, debounceMillis = 120L)
        try {
            coordinator.openFolder(folder.path, TEST_VOLUME)
            val opened = awaitSession(coordinator)

            coordinator.recordPosition(opened, "/feed/first.jpg", 0)
            Thread.sleep(20)
            assertNull(store.load(folder.path, TEST_VOLUME)?.lastViewedPath)

            coordinator.recordPosition(opened, "/feed/second.jpg", 1)
            Thread.sleep(180)
            val saved = store.load(folder.path, TEST_VOLUME)
            assertEquals("/feed/second.jpg", saved?.lastViewedPath)
            assertEquals(1, saved?.lastViewedIndex)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun flushWritesPendingPositionBeforeReturning() {
        val folder = tmp.newFolder("flush")
        val store = FolderSessionStore(tmp.newFolder("files"))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val coordinator = coordinator(scope, store, debounceMillis = 5_000L)
        try {
            coordinator.openFolder(folder.path, TEST_VOLUME)
            val opened = awaitSession(coordinator)
            coordinator.recordPosition(opened, "/flush/current.png", 7)

            assertTrue(coordinator.flush())
            val saved = store.load(folder.path, TEST_VOLUME)
            assertEquals("/flush/current.png", saved?.lastViewedPath)
            assertEquals(7, saved?.lastViewedIndex)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun sortModeAndSeedPersistAndSurvivePagerPositionWrites() {
        val folder = tmp.newFolder("sort-session")
        val store = FolderSessionStore(tmp.newFolder("files-sort-session"))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val coordinator = coordinator(scope, store, debounceMillis = 5_000L)
        try {
            coordinator.openFolder(folder.path, TEST_VOLUME)
            val opened = awaitSession(coordinator)
            coordinator.updateSort(opened, "type", 1L)
            coordinator.updateSort(opened, "random", 9876L)
            coordinator.recordPosition(coordinator.session.value!!, "/sort-session/current.jpg", 3)

            assertTrue(coordinator.flush())

            val saved = store.load(folder.path, TEST_VOLUME)
            assertEquals("random", saved?.sortMode)
            assertEquals(9876L, saved?.randomSeed)
            assertEquals("/sort-session/current.jpg", saved?.lastViewedPath)
            assertEquals(3, saved?.lastViewedIndex)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun filterSelectionPersistsAndSurvivesSortAndPagerWrites() {
        val folder = tmp.newFolder("filter-session")
        val store = FolderSessionStore(tmp.newFolder("files-filter-session"))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val coordinator = coordinator(scope, store, debounceMillis = 5_000L)
        val activeFilter = "q1;s=under1mb;r=1080p;f=2024-03-01;t=2024-03-15;b=media_recorded"
        try {
            coordinator.openFolder(folder.path, TEST_VOLUME)
            val opened = awaitSession(coordinator)
            coordinator.updateFilter(opened, activeFilter)
            coordinator.updateSort(opened, "largest", 42L)
            coordinator.recordPosition(coordinator.session.value!!, "/filter/current.jpg", 2)

            assertTrue(coordinator.flush())

            val saved = store.load(folder.path, TEST_VOLUME)
            assertEquals(activeFilter, saved?.activeFilter)
            assertEquals("largest", saved?.sortMode)
            assertEquals(42L, saved?.randomSeed)
            assertEquals("/filter/current.jpg", saved?.lastViewedPath)
            assertEquals(2, saved?.lastViewedIndex)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun reopeningFolderPersistsItsPendingPositionBeforeLoadingSession() {
        val first = tmp.newFolder("first")
        val second = tmp.newFolder("second")
        val store = FolderSessionStore(tmp.newFolder("files"))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val coordinator = coordinator(scope, store, debounceMillis = 5_000L)
        try {
            coordinator.openFolder(first.path, TEST_VOLUME)
            val openedFirst = awaitSession(coordinator)
            coordinator.recordPosition(openedFirst, "/first/resume.jpg", 4)

            coordinator.openFolder(second.path, TEST_VOLUME)
            awaitSession(coordinator) { it.folderPath == second.canonicalPath }
            coordinator.openFolder(first.path, TEST_VOLUME)
            val reopenedFirst = awaitSession(coordinator) { it.folderPath == first.canonicalPath }

            assertEquals("/first/resume.jpg", reopenedFirst.lastViewedPath)
            assertEquals(4, reopenedFirst.lastViewedIndex)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun restoreIndexUsesSavedPathAndIgnoresStaleIndexWhenThatPathDisappears() {
        val files = listOf(
            SortFile("/feed/a.jpg", "a.jpg", MediaGroup.IMAGE),
            SortFile("/feed/b.jpg", "b.jpg", MediaGroup.IMAGE),
            SortFile("/feed/c.jpg", "c.jpg", MediaGroup.IMAGE),
        )
        val saved = FolderSession(
            folderPath = "/feed",
            volumeId = TEST_VOLUME,
            lastViewedPath = "/feed/b.jpg",
            lastViewedIndex = 0,
        )

        assertEquals(1, FeedSessionCoordinator.restoreIndex(saved, files))
        // A transfer removed the saved file. Its pre-transfer index must not
        // send the user to an unrelated file deep in the shorter feed.
        assertEquals(
            0,
            FeedSessionCoordinator.restoreIndex(
                saved.copy(lastViewedPath = "/feed/missing.jpg", lastViewedIndex = 99),
                files,
            ),
        )
        // Older sessions that only stored an index retain their clamped fallback.
        assertEquals(
            2,
            FeedSessionCoordinator.restoreIndex(saved.copy(lastViewedPath = null, lastViewedIndex = 99), files),
        )
        assertEquals(0, FeedSessionCoordinator.restoreIndex(saved, emptyList()))
    }

    private fun coordinator(
        scope: CoroutineScope,
        store: FolderSessionStore,
        debounceMillis: Long,
    ) = FeedSessionCoordinator(
        scope = scope,
        store = store,
        volumeIdForFolder = { TEST_VOLUME },
        debounceMillis = debounceMillis,
    )

    private fun awaitSession(
        coordinator: FeedSessionCoordinator,
        predicate: (FolderSession) -> Boolean = { true },
    ): FolderSession {
        val deadline = System.currentTimeMillis() + 3_000
        while (System.currentTimeMillis() < deadline) {
            coordinator.session.value?.takeIf(predicate)?.let { return it }
            Thread.sleep(10)
        }
        throw AssertionError("folder session was not opened in time")
    }

    companion object {
        private const val TEST_VOLUME = "test-volume"
    }
}
