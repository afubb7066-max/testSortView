package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.MsgKey

import com.mohammadjafari.sortview.scan.ScanCache
import com.mohammadjafari.sortview.core.model.SortUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/**
 * v1.5.3 refactor part 2 JVM tests for [ScanController] — the real
 * [FolderScanner] and [ScanCache] against real temporary directories (no
 * mocks for the file system; only the Context-bound thumbnail engine is
 * faked). Covers: the full rescan contract (sorted rows, found count,
 * Ready status), the extension filter, the subfolder switch, the Type
 * sort mode, the v1.5.2 cache-first open (fresh / stale / miss), the
 * ON_RESUME silent rescan, the statusAfterRescan hand-off and the
 * thumbnail cache wipe.
 */
class ScanControllerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    /** The real engine is Context-bound; scan logic never decodes here. */
    private class NoThumbs : ThumbPort<String> {
        override fun invalidate() {}
        override suspend fun thumbnailFor(path: String, ext: String, reqPx: Int): String? = null
    }

    private fun newState(root: File, tweak: SortUiState = SortUiState()): MutableStateFlow<SortUiState> =
        MutableStateFlow(tweak.copy(candidateFolder = root.path))

    private fun newController(
        root: File,
        state: MutableStateFlow<SortUiState>,
        folderScanLifecycle: FolderScanLifecycle = FolderScanLifecycle.NONE,
    ): ScanController<String> = ScanController(
        scope = CoroutineScope(Dispatchers.IO),
        state = state,
        scanCache = ScanCache(uniqueDir("cache")),
        thumbs = NoThumbs(),
        undoActive = { false },
        mainDispatcher = Dispatchers.Unconfined,
        folderScanLifecycle = folderScanLifecycle,
    )

    private fun uniqueDir(prefix: String): File =
        File(tmp.root, "$prefix-${System.nanoTime()}").apply { mkdirs() }

    private fun await(timeoutMs: Long = 5_000, cond: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!cond()) {
            if (System.currentTimeMillis() > deadline) throw AssertionError("condition not met in time")
            Thread.sleep(20)
        }
    }

    private fun rootWith(vararg names: String): File {
        val root = tmp.newFolder("root-${System.nanoTime()}")
        for (n in names) File(root, n).writeText("x")
        return root
    }

    // ---------------- full rescan ----------------

    @Test
    fun scanFolder_sortsByNameAndReportsReady() {
        val root = rootWith("b.jpg", "a.txt", "c10.png", "c9.png")
        val state = newState(root)
        val scan = newController(root, state)
        scan.scanFolder()
        // Ready is written one update AFTER the rows land — awaiting the
        // status makes the test race-free (and proves the scan finished).
        await { state.value.status?.parts?.first()?.msgKey == MsgKey.MSG_READY }
        assertEquals(listOf("a.txt", "b.jpg", "c9.png", "c10.png"), state.value.files.map { it.name })
    }

    @Test
    fun sortMetadataIsLazyCachedAndRefreshedWhenFileSizeChanges() = runBlocking {
        val root = rootWith("a.txt", "b.jpg")
        val state = newState(root)
        val cache = ScanCache(uniqueDir("cache-sort-metadata"))
        val scan = ScanController(
            scope = CoroutineScope(Dispatchers.IO),
            state = state,
            scanCache = cache,
            thumbs = NoThumbs(),
            undoActive = { false },
            mainDispatcher = Dispatchers.Unconfined,
        )
        scan.scanFolder()
        await { state.value.status?.parts?.first()?.msgKey == MsgKey.MSG_READY }

        val canonicalPaths = scan.canonicalPathsForSort(state.value.files)
        val filePath = File(root, "a.txt").absolutePath
        assertEquals(File(filePath).canonicalPath, canonicalPaths[filePath])
        assertTrue(cache.load(root, false, "")!!.fileMetadata.isEmpty())

        val firstRead = scan.fileMetadataForSort(state.value.files)
        assertEquals(2, firstRead.size)
        assertEquals(firstRead, cache.load(root, false, "")!!.fileMetadata)

        File(filePath).writeText("larger")
        val refreshed = scan.fileMetadataForSort(state.value.files)
        assertEquals(6L, refreshed[filePath]?.sizeBytes)
        assertEquals(refreshed, cache.load(root, false, "")!!.fileMetadata)
    }

    @Test
    fun folderScanLifecycle_notifiesForFullAndFreshCachedListings() {
        val root = rootWith("a.txt")
        val state = newState(root)
        val events = CopyOnWriteArrayList<String>()
        val lifecycle = object : FolderScanLifecycle {
            override fun onScanStarted(folderPath: String) { events.add("started") }
            override fun onListingReady(folderPath: String) { events.add("ready") }
        }
        val scan = newController(root, state, lifecycle)

        scan.scanFolder()
        await { events.size == 2 && state.value.status?.parts?.first()?.msgKey == MsgKey.MSG_READY }
        scan.openFolderWithCache(root.path)
        await { events.size == 4 && state.value.status?.parts?.first()?.msgKey == MsgKey.STATUS_SCAN_READY_CACHE }
        File(root, "late.txt").writeText("x")
        scan.openFolderWithCache(root.path)
        await { events.size == 6 && state.value.files.size == 2 }

        assertEquals(listOf("started", "ready", "started", "ready", "started", "ready"), events)
    }

    @Test
    fun scanFolder_typeModeSortsSuffixFirst() {
        val root = rootWith("b.jpg", "a.txt")
        val state = newState(root, SortUiState(sortByName = false))
        val scan = newController(root, state)
        scan.scanFolder()
        await { !state.value.scanning && state.value.files.isNotEmpty() }
        // ".jpg" < ".txt" alphabetically — the suffix compares FIRST.
        assertEquals(listOf("b.jpg", "a.txt"), state.value.files.map { it.name })
    }

    @Test
    fun scanFolder_extensionFilterKeepsOnlyMatching() {
        val root = rootWith("b.jpg", "a.txt", "c.jpg")
        val state = newState(root, SortUiState(filterText = ".jpg"))
        val scan = newController(root, state)
        scan.scanFolder()
        await { !state.value.scanning && state.value.files.isNotEmpty() }
        assertEquals(listOf("b.jpg", "c.jpg"), state.value.files.map { it.name })
    }

    @Test
    fun scanFolder_includeSubfoldersWalksDeeper() {
        val root = tmp.newFolder("root-sub-${System.nanoTime()}")
        File(root, "a.txt").writeText("x")
        val sub = File(root, "sub").apply { mkdirs() }
        File(sub, "b.txt").writeText("y")
        val flat = newState(root, SortUiState(includeSubfolders = false))
        val scanFlat = newController(root, flat)
        scanFlat.scanFolder()
        await { !flat.value.scanning && flat.value.files.isNotEmpty() }
        assertEquals(listOf("a.txt"), flat.value.files.map { it.name })
        val deep = newState(root, SortUiState(includeSubfolders = true))
        val scanDeep = newController(root, deep)
        scanDeep.scanFolder()
        await { !deep.value.scanning && deep.value.files.size == 2 }
        assertEquals(listOf("a.txt", "b.txt"), deep.value.files.map { it.name })
    }

    // ---------------- v1.5.2 cache-first open ----------------

    @Test
    fun openFolderWithCache_freshListing_showsCacheStatusWithoutRescan() {
        val root = rootWith("a.txt", "b.jpg")
        val state = newState(root)
        val scan = newController(root, state)
        scan.scanFolder()
        // Ready is written AFTER the disk cache entry lands — waiting for it
        // removes the write/cache race from the test.
        await { !state.value.scanning && state.value.status?.parts?.first()?.msgKey == MsgKey.MSG_READY }
        // Nothing changed on disk — the cached listing is fresh: the open
        // reports the cache status and NEVER flips scanning back on.
        scan.openFolderWithCache(root.path)
        await { state.value.status?.parts?.first()?.msgKey == MsgKey.STATUS_SCAN_READY_CACHE }
        assertEquals(listOf("a.txt", "b.jpg"), state.value.files.map { it.name })
        assertFalse(state.value.scanning)
    }

    @Test
    fun openFolderWithCache_staleListing_settlesWithSilentRescan() {
        val root = rootWith("a.txt")
        val state = newState(root)
        val scan = newController(root, state)
        scan.scanFolder()
        await { !state.value.scanning && state.value.status?.parts?.first()?.msgKey == MsgKey.MSG_READY }
        File(root, "late.jpg").writeText("x")
        scan.openFolderWithCache(root.path)
        // The cached (stale) listing appears immediately with the scan flag
        // set until one silent rescan replaces it with the current listing.
        await { state.value.files.map { it.name } == listOf("a.txt", "late.jpg") }
        assertFalse(state.value.scanning)
        assertEquals(MsgKey.STATUS_SCAN_READY_STATS, state.value.status?.parts?.first()?.msgKey)
    }

    @Test
    fun openFolderWithCache_noCache_fallsBackToFullScan() {
        val root = rootWith("a.txt", "b.txt")
        val state = newState(root)
        val scan = newController(root, state) // fresh empty cache dir, no entry
        scan.openFolderWithCache(root.path)
        await { state.value.status?.parts?.first()?.msgKey == MsgKey.MSG_READY }
        assertEquals(2, state.value.files.size)
    }

    // ---------------- ON_RESUME silent rescan ----------------

    @Test
    fun refreshIfFolderChanged_rescansAfterExternalChange() {
        val root = rootWith("a.txt")
        val state = newState(root)
        val scan = newController(root, state)
        scan.scanFolder()
        await { !state.value.scanning && state.value.status?.parts?.first()?.msgKey == MsgKey.MSG_READY }
        File(root, "new.bin").writeText("x")
        scan.refreshIfFolderChanged()
        await { state.value.files.map { it.name } == listOf("a.txt", "new.bin") }
    }

    @Test
    fun refreshIfFolderChanged_skippedWhileUndoActive() {
        val root = rootWith("a.txt")
        val state = newState(root)
        val scan = ScanController(
            scope = CoroutineScope(Dispatchers.IO),
            state = state,
            scanCache = ScanCache(uniqueDir("cache-undo")),
            thumbs = NoThumbs(),
            undoActive = { true },
            mainDispatcher = Dispatchers.Unconfined,
        )
        scan.scanFolder()
        await { !state.value.scanning && state.value.status?.parts?.first()?.msgKey == MsgKey.MSG_READY }
        File(root, "new.bin").writeText("x")
        scan.refreshIfFolderChanged()
        Thread.sleep(300) // the guarded check must NOT schedule a rescan
        assertEquals(listOf("a.txt"), state.value.files.map { it.name })
    }

    // ---------------- statusAfterRescan hand-off ----------------

    @Test
    fun scanFolder_consumesTheStatusLeftForTheNextRescan() {
        val root = rootWith("a.txt")
        val state = newState(root)
        val scan = newController(root, state)
        val after = com.mohammadjafari.sortview.core.model.statusOf(MsgKey.MSG_UNDONE_BACK_N, "n" to 3)
        scan.statusAfterRescan = after
        scan.scanFolder()
        await { !state.value.scanning && state.value.status == after }
        assertEquals(after, state.value.status)
        assertNull(scan.statusAfterRescan)
    }

    // ---------------- thumbnail cache wipe ----------------

    @Test
    fun clearThumbnailCache_wipesTheDiskLevelAndRescans() {
        val root = rootWith("a.txt")
        val state = newState(root)
        val thumbsDir = uniqueDir("thumbs-wipe")
        val scan = ScanController(
            scope = CoroutineScope(Dispatchers.IO),
            state = state,
            scanCache = ScanCache(uniqueDir("cache-wipe")),
            thumbs = NoThumbs(),
            undoActive = { false },
            mainDispatcher = Dispatchers.Unconfined,
        )
        val cache = ThumbnailCacheController(
            scope = CoroutineScope(Dispatchers.IO),
            state = state,
            thumbs = NoThumbs(),
            thumbsDir = thumbsDir,
            scanFolder = scan::scanFolder,
            mainDispatcher = Dispatchers.Unconfined,
        )
        scan.scanFolder()
        await { !state.value.scanning && state.value.status?.parts?.first()?.msgKey == MsgKey.MSG_READY }
        File(thumbsDir, "junk.bin").writeText("0123456789")
        cache.clearThumbnailCache()
        // The "cleared" status flash is immediately superseded by the
        // follow-up rescan's Ready (desktop parity) — assert the EFFECTS:
        // the junk file is gone and the rescan re-landed the row.
        await {
            !File(thumbsDir, "junk.bin").exists() &&
                !state.value.scanning &&
                state.value.status?.parts?.first()?.msgKey == MsgKey.MSG_READY
        }
        assertFalse(state.value.confirmClearThumbs)
        assertEquals(listOf("a.txt"), state.value.files.map { it.name })
        assertEquals(MsgKey.MSG_READY, state.value.status?.parts?.first()?.msgKey)
    }
}
