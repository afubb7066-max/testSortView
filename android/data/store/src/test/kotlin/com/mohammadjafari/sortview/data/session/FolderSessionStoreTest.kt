package com.mohammadjafari.sortview.data.session

import java.io.File
import java.util.concurrent.atomic.AtomicLong
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FolderSessionStoreTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun openAndSaveRoundTripEverySessionField() {
        val clock = AtomicLong(1_000L)
        val store = FolderSessionStore(temporaryFolder.root, nowMillis = clock::get)
        val folder = File(temporaryFolder.root, "photos")

        val opened = store.open(folder.path, "sd-volume-1")
        assertEquals(folder.canonicalPath, opened.folderPath)
        assertEquals("sd-volume-1", opened.volumeId)
        assertEquals(1_000L, opened.lastOpened)

        val updated = store.save(
            opened.copy(
                lastViewedPath = File(folder, "image.jpg").path,
                lastViewedIndex = 12,
                randomSeed = 42L,
                sortMode = "random",
                activeFilter = "family",
            ),
        )
        assertEquals(opened.lastOpened, updated.lastOpened)
        assertEquals(updated, store.load(folder.path, "sd-volume-1"))

        val file = sessionFile(folder, "sd-volume-1")
        assertTrue(file.isFile)
        assertTrue(file.readText().contains("\"schemaVersion\":1"))
        assertFalse(File(file.parentFile, file.name + ".tmp").exists())
    }

    @Test
    fun folderKeyCanonicalizesPathAndIncludesStableVolumeId() {
        val folder = temporaryFolder.newFolder("media")
        val equivalentPath = File(folder.parentFile, "unused/../media").path

        assertEquals(
            FolderSessionStore.folderKey("volume-a", folder.path),
            FolderSessionStore.folderKey("volume-a", equivalentPath),
        )
        assertFalse(
            FolderSessionStore.folderKey("volume-a", folder.path) ==
                FolderSessionStore.folderKey("volume-b", folder.path),
        )
    }

    @Test
    fun reopeningMovesFolderToMostRecentAndEvictsLeastRecentlyUsedAboveThirty() {
        val clock = AtomicLong(10_000L)
        val store = FolderSessionStore(temporaryFolder.root, nowMillis = clock::get)
        val folders = (0 until FolderSessionStore.MAX_FOLDERS + 1).map { index ->
            File(temporaryFolder.root, "folder-$index") to "volume-$index"
        }

        folders.take(FolderSessionStore.MAX_FOLDERS).forEach { (folder, volume) ->
            store.open(folder.path, volume)
        }
        val oldestBeforeReopen = store.load(folders.first().first.path, folders.first().second)!!.lastOpened
        val reopened = store.open(folders.first().first.path, folders.first().second)
        assertTrue(reopened.lastOpened > oldestBeforeReopen)

        val newest = folders.last()
        store.open(newest.first.path, newest.second)

        assertNotNull(store.load(folders.first().first.path, folders.first().second))
        assertNull(store.load(folders[1].first.path, folders[1].second))
        assertNotNull(store.load(newest.first.path, newest.second))
        assertEquals(FolderSessionStore.MAX_FOLDERS, store.listSessions().size)
    }

    @Test
    fun corruptSessionIsQuarantinedAndReopenedWithSafeDefaults() {
        val clock = AtomicLong(5_000L)
        val store = FolderSessionStore(temporaryFolder.root, nowMillis = clock::get)
        val folder = File(temporaryFolder.root, "corrupt-me")
        val first = store.open(folder.path, "internal")
        val file = sessionFile(folder, "internal")
        file.writeText("{ broken json")

        val recovered = store.open(folder.path, "internal")

        assertEquals(first.folderPath, recovered.folderPath)
        assertEquals("internal", recovered.volumeId)
        assertNull(recovered.lastViewedPath)
        assertEquals(0, recovered.lastViewedIndex)
        assertEquals(FolderSession.DEFAULT_SORT_MODE, recovered.sortMode)
        assertTrue(File(file.parentFile, file.name + ".corrupt").isFile)
        assertEquals(recovered, store.load(folder.path, "internal"))
    }

    @Test
    fun blankIdentityIsRejectedRatherThanSharingAnotherFoldersState() {
        val store = FolderSessionStore(temporaryFolder.root)
        val folder = File(temporaryFolder.root, "folder")

        assertNull(store.load(folder.path, "volume"))
        assertTrue(runCatching { store.open(folder.path, " ") }.isFailure)
        assertTrue(runCatching { store.open(" ", "volume") }.isFailure)
    }

    private fun sessionFile(folder: File, volumeId: String): File = File(
        File(temporaryFolder.root, FolderSessionStore.SESSIONS_DIRECTORY),
        "${FolderSessionStore.folderKey(volumeId, folder.path)}.json",
    )
}
