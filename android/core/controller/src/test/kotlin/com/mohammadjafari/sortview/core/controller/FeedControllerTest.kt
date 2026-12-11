package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.core.model.MsgKey
import com.mohammadjafari.sortview.core.model.QuickCategoryAddResult
import com.mohammadjafari.sortview.data.FeedPrefs
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.controller.ConfigPort
import com.mohammadjafari.sortview.core.controller.FeedController
import com.mohammadjafari.sortview.core.controller.ScanPort
import com.mohammadjafari.sortview.core.controller.TransferPort
import com.mohammadjafari.sortview.core.controller.UndoController
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.fs.TransferEvent
import com.mohammadjafari.sortview.media.groupForExtension
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * v1.5.3 refactor part 5 JVM tests for [FeedController] — the
 * android_prefs.json domain: the quick-dock pin/unpin with the 6-slot cap,
 * the swipe targets, the language override with its write-before-publish
 * ordering, the send-sheet quick category creation (explicit mounted-volume
 * destination + sanitize + duplicate guard), the category-removal cleanup, the avatar
 * bookkeeping and the feed send/cancel pair. The prefs "file" is an
 * in-memory fake that records every save; the enqueue lands in a real
 * [UndoController] with a recording [TransferPort].
 */
class FeedControllerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private class RecordingEngine : TransferPort {
        override val events: Flow<TransferEvent> = NeverFlow()
        val enqueued = mutableListOf<Pair<String, String>>()
        override fun enqueue(src: String, dst: String): Boolean {
            enqueued.add(src to dst)
            return true
        }
        override fun cancelAll(): Int = 0
        override fun isIdle(): Boolean = true
    }

    private class NeverFlow : Flow<TransferEvent> {
        override suspend fun collect(collector: kotlinx.coroutines.flow.FlowCollector<TransferEvent>) {
            kotlinx.coroutines.awaitCancellation()
        }
    }

    private class RecordingScan : ScanPort {
        override var statusAfterRescan: com.mohammadjafari.sortview.core.model.StatusMessage? = null
        override fun scanFolder() {}
        override fun openFolderWithCache(path: String) {}
        override fun updateFolderFingerprint() {}
        override fun fileToSortFile(file: File): SortFile = SortFile(file.absolutePath, file.name, groupForExtension("txt"))
    }

    private class RecordingConfig : ConfigPort {
        var saves = 0
        override fun saveConfig() {
            saves++
        }
    }

    /** Thread-safe in-memory android_prefs.json with a save log. */
    private class FakePrefs {
        private val lock = Any()
        private var _current = FeedPrefs()
        private val _saves = mutableListOf<FeedPrefs>()

        var current: FeedPrefs
            get() = synchronized(lock) { _current }
            set(value) = synchronized(lock) { _current = value }

        val saveCount: Int
            get() = synchronized(lock) { _saves.size }

        fun lastSave(): FeedPrefs = synchronized(lock) { _saves.last() }

        fun recordSave(p: FeedPrefs) = synchronized(lock) {
            _current = p
            _saves.add(p)
        }
    }

    private fun feed(state: MutableStateFlow<SortUiState>, engine: RecordingEngine, prefs: FakePrefs): FeedController {
        val undo = UndoController(
            scope = CoroutineScope(Dispatchers.Unconfined + Job()),
            state = state,
            transfer = engine,
            scan = RecordingScan(),
            scanMediaPaths = { },
            startTransferService = { },
            mainDispatcher = Dispatchers.Unconfined,
        )
        return FeedController(
            scope = CoroutineScope(Dispatchers.Unconfined + Job()),
            state = state,
            loadPrefs = { prefs.current },
            savePrefs = { prefs.recordSave(it) },
            config = RecordingConfig(),
            undo = undo,
            mainDispatcher = Dispatchers.Unconfined,
        )
    }

    private fun await(timeoutMs: Long = 3_000, cond: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!cond()) {
            if (System.currentTimeMillis() > deadline) throw AssertionError("condition not met in time")
            Thread.sleep(10)
        }
    }

    // ---------------- quick dock / operational shortcuts ----------------

    @Test
    fun toggleQuickCategory_pinsUnpinsAndCapsAtSix() {
        val state = MutableStateFlow(SortUiState())
        val prefs = FakePrefs()
        val feed = feed(state, RecordingEngine(), prefs)
        for (i in 1..6) feed.toggleQuickCategory("/cat/$i")
        assertEquals((1..6).map { "/cat/$it" }, feed.feedPrefs.value.quickCategories)
        // The 7th pin pushes the OLDEST off (tap order kept); the flow
        // publishes synchronously.
        feed.toggleQuickCategory("/cat/7")
        assertEquals((2..7).map { "/cat/$it" }, feed.feedPrefs.value.quickCategories)
        // Toggling an existing pin unpins it (the flow publishes
        // synchronously; the file save rides IO).
        feed.toggleQuickCategory("/cat/4")
        assertEquals(listOf("/cat/2", "/cat/3", "/cat/5", "/cat/6", "/cat/7"), feed.feedPrefs.value.quickCategories)
        await { prefs.saveCount == 8 }
    }

    @Test
    fun swipeTargetsAndSwitchesPersistThroughThePrefsFlow() {
        val state = MutableStateFlow(SortUiState())
        val prefs = FakePrefs()
        val feed = feed(state, RecordingEngine(), prefs)
        feed.setSwipeLeftCategory("/x/movies")
        feed.setSwipeRightCategory(null)
        feed.setFeedSoundOn(false)
        feed.setFeedAutoplay(false)
        feed.setFeedLoop(false)
        feed.setFeedTypeFilter(listOf("VIDEO"))
        feed.setShowQuickDock(false)
        feed.setAutoQuickScanEnabled(true)
        feed.setSwipeGuideSeen()
        // The flow publishes synchronously; the "file" save rides IO.
        await { prefs.saveCount == 9 }
        val p = feed.feedPrefs.value
        assertEquals("/x/movies", p.swipeLeftPath)
        assertNull(p.swipeRightPath)
        assertFalse(p.soundOn)
        assertFalse(p.autoplay)
        assertFalse(p.loop)
        assertEquals(listOf("VIDEO"), p.typeFilter)
        assertFalse(p.showQuickDock)
        assertTrue(p.autoQuickScanEnabled)
        assertTrue(p.swipeGuideSeen)
    }

    // ---------------- co-writer safety (v1.6.0 part 0) ----------------

    /**
     * v1.5.1 «پوشه‌های اخیر» bug: android_prefs.json is co-written —
     * ui/PickerSupport saves recentPickerPaths from the picker while the
     * controller holds everything else. A controller whose save wrote its
     * stale in-memory snapshot WHOLE-FILE erased the recents ring the
     * picker recorded after construction — visibly: the first feed send
     * (bumpCategoryUsage) wiped the ring. Every save must re-read the
     * current "file" and keep the co-written field.
     */
    @Test
    fun feedSaves_keepRecentsACoWriterRecordedAfterConstruction() {
        val state = MutableStateFlow(SortUiState())
        val prefs = FakePrefs()
        val feed = feed(state, RecordingEngine(), prefs)
        // The picker's co-writer records a pick AFTER the controller was
        // constructed — only the "file" (prefs.current) knows about it.
        prefs.current = prefs.current.copy(recentPickerPaths = listOf("/picked/one"))
        feed.setFeedSoundOn(false)
        await { !prefs.current.soundOn }
        // The recents ring survives the controller save; the owned field
        // still carries the new value.
        assertEquals(listOf("/picked/one"), prefs.current.recentPickerPaths)
        assertFalse(prefs.current.soundOn)
    }

    /** The reported bug verbatim: the FIRST feed send wiped the recents. */
    @Test
    fun firstFeedSend_doesNotWipeTheRecentsRing() {
        val src = tmp.newFolder("recents-src")
        val f = File(src, "a.mp4"); f.writeText("v")
        val state = MutableStateFlow(SortUiState())
        val prefs = FakePrefs()
        val feed = feed(state, RecordingEngine(), prefs)
        prefs.current = prefs.current.copy(recentPickerPaths = listOf("/picked/one"))
        feed.sendPathToCategory(f.path, "/x/movies")
        await { prefs.current.categoryUsage["/x/movies"] == 1 && state.value.feedSentTotal == 1 }
        assertEquals(listOf("/picked/one"), prefs.current.recentPickerPaths)
        assertEquals(1, state.value.feedSentTotal)
    }

    /** The language save bypasses saveFeedPrefs — it must merge too. */
    @Test
    fun setAppLanguage_saveKeepsTheRecentsRing() {
        val state = MutableStateFlow(SortUiState())
        val prefs = FakePrefs()
        val feed = feed(state, RecordingEngine(), prefs)
        prefs.current = prefs.current.copy(recentPickerPaths = listOf("/picked/one"))
        feed.setAppLanguage("fa")
        await { feed.feedPrefs.value.language == "fa" }
        assertEquals("fa", prefs.lastSave().language)
        assertEquals(listOf("/picked/one"), prefs.current.recentPickerPaths)
    }

    // ---------------- language override ----------------

    @Test
    fun setAppLanguage_normalizesAndSavesBeforePublishing() {
        val state = MutableStateFlow(SortUiState())
        val prefs = FakePrefs()
        val feed = feed(state, RecordingEngine(), prefs)
        feed.setAppLanguage("fa")
        await { feed.feedPrefs.value.language == "fa" }
        // The file write happened BEFORE the publish (the v1.3.0 race fix):
        // the fake records every save, and the last save already carried
        // the new value when the flow published it.
        assertEquals("fa", prefs.lastSave().language)
        feed.setAppLanguage("de") // unknown → explicit "system"
        await { feed.feedPrefs.value.language == "system" }
        assertEquals("system", prefs.lastSave().language)
    }

    // ---------------- quick add ----------------

    @Test
    fun quickAddCategory_usesTheExactUserDestinationAndSavesConfig() {
        val state = MutableStateFlow(SortUiState(candidateFolder = "/storage/emulated/0/Reels"))
        val prefs = FakePrefs()
        val engine = RecordingEngine()
        val config = RecordingConfig()
        // Rebuild with the recording config so the save is observable.
        val undo = UndoController(
            scope = CoroutineScope(Dispatchers.Unconfined + Job()),
            state = state,
            transfer = engine,
            scan = RecordingScan(),
            scanMediaPaths = { },
            startTransferService = { },
            mainDispatcher = Dispatchers.Unconfined,
        )
        val feed2 = FeedController(
            scope = CoroutineScope(Dispatchers.Unconfined + Job()),
            state = state,
            loadPrefs = { prefs.current },
            savePrefs = { prefs.recordSave(it) },
            config = config,
            undo = undo,
            destinationValidator = MountedRootValidator(File("/storage/emulated/0")),
            mainDispatcher = Dispatchers.Unconfined,
        )
        val result = feed2.quickAddCategory("Reels Saved", "/storage/emulated/0/Reels Saved")
        assertEquals(QuickCategoryAddResult.ADDED, result)
        // The configured root is /storage/emulated/0; its container is not a destination.
        assertEquals(1, state.value.categories.size)
        assertEquals("Reels Saved", state.value.categories[0].name)
        assertEquals("/storage/emulated/0/Reels Saved", state.value.categories[0].path)
        assertEquals(1, config.saves)
        assertEquals(
            QuickCategoryAddResult.INVALID_DESTINATION,
            feed2.quickAddCategory("Wrong root", "/storage/emulated/Wrong root"),
        )
        assertEquals(1, state.value.categories.size)
        assertEquals(1, config.saves)
    }

    @Test
    fun quickAddCategory_rejectsDuplicatesAndBadNames() {
        val state = MutableStateFlow(SortUiState(categories = listOf(com.mohammadjafari.sortview.core.model.Category("Saved", "/x/Saved"))))
        val prefs = FakePrefs()
        val feed = feed(state, RecordingEngine(), prefs)
        assertEquals(
            QuickCategoryAddResult.DUPLICATE,
            feed.quickAddCategory("saved", "/x/whatever"),
        ) // name duplicate (case-insensitive)
        assertEquals(
            QuickCategoryAddResult.INVALID_DESTINATION,
            feed.quickAddCategory("New", "relative/path"),
        ) // not absolute
        assertEquals(1, state.value.categories.size) // nothing added
    }

    // ---------------- send + cancel ----------------

    @Test
    fun sendPathToCategory_settlesThenEnqueuesAndBumpsUsage() {
        val src = tmp.newFolder("send-src")
        val f = File(src, "a.mp4"); f.writeText("v")
        val state = MutableStateFlow(SortUiState())
        val prefs = FakePrefs()
        val engine = RecordingEngine()
        val feed = feed(state, engine, prefs)
        feed.sendPathToCategory(f.path, "/x/movies")
        await { prefs.current.categoryUsage["/x/movies"] == 1 && state.value.feedSentTotal == 1 }
        assertEquals(1, state.value.feedSentTotal)
        await { engine.enqueued == listOf(f.path to "/x/movies") }
        assertEquals(1, state.value.feedUndoDepth)
    }

    @Test
    fun cancelPendingSend_stopsTheSendBeforeTheEngine() {
        val src = tmp.newFolder("cancel-src")
        val f = File(src, "a.mp4"); f.writeText("v")
        val state = MutableStateFlow(SortUiState())
        val prefs = FakePrefs()
        val engine = RecordingEngine()
        val feed = feed(state, engine, prefs)
        feed.sendPathToCategory(f.path, "/x/movies")
        assertTrue(feed.cancelPendingSend(f.path))
        assertFalse(feed.cancelPendingSend(f.path)) // already gone
        Thread.sleep(350) // outlast the settle window: nothing enqueued
        assertTrue(engine.enqueued.isEmpty())
        assertEquals(0, state.value.feedSentTotal)
    }

    // ---------------- undo paths ----------------

    @Test
    fun undoFeedSend_onEmptyStack_reportsNothingToUndo() {
        val state = MutableStateFlow(SortUiState())
        val prefs = FakePrefs()
        val feed = feed(state, RecordingEngine(), prefs)
        feed.undoFeedSend("/never/sent")
        await { state.value.status?.parts?.first()?.msgKey == MsgKey.MSG_NOTHING_TO_UNDO }
    }

    @Test
    fun undoFeedLast_emptyStack_reportsNothingAndReturnsNull() {
        val state = MutableStateFlow(SortUiState())
        val prefs = FakePrefs()
        val feed = feed(state, RecordingEngine(), prefs)
        assertNull(feed.undoFeedLast())
        assertEquals(MsgKey.MSG_NOTHING_TO_UNDO, state.value.status?.parts?.first()?.msgKey)
    }

    // ---------------- category-removal cleanup + avatars ----------------
    @Test
    fun forgetCategoryIfPresent_dropsEveryReference() {
        val state = MutableStateFlow(SortUiState())
        val prefs = FakePrefs()
        prefs.current = FeedPrefs(
            quickCategories = listOf("/x/gone", "/x/kept"),
            swipeLeftPath = "/x/gone",
            swipeRightPath = "/x/kept",
            categoryAvatars = mapOf("/x/gone" to "/avatars/gone.jpg", "/x/kept" to "/avatars/kept.jpg"),
            categoryDateSubfolderFormats = mapOf("/x/gone" to "YYYY_MM", "/x/kept" to "YYYY"),
        )
        val feed = feed(state, RecordingEngine(), prefs)
        feed.forgetCategoryIfPresent("/x/gone")
        await { prefs.current.quickCategories == listOf("/x/kept") } // the save rides IO
        val p = prefs.current
        assertEquals(listOf("/x/kept"), p.quickCategories)
        assertNull(p.swipeLeftPath)
        assertEquals("/x/kept", p.swipeRightPath)
        assertEquals(setOf("/x/kept"), p.categoryAvatars.keys)
        assertEquals(mapOf("/x/kept" to "YYYY"), p.categoryDateSubfolderFormats)
    }

    @Test
    fun recordCategoryAvatar_replacesAndDeletesThePreviousFile() {
        val state = MutableStateFlow(SortUiState())
        val prefs = FakePrefs()
        val feed = feed(state, RecordingEngine(), prefs)
        val old = File(tmp.newFolder("avatars-a"), "old.jpg"); old.writeText("a")
        val newF = File(tmp.newFolder("avatars-b"), "new.jpg"); newF.writeText("b")
        feed.recordCategoryAvatar("/x/cat", old.path)
        await { prefs.current.categoryAvatars["/x/cat"] == old.path }
        feed.recordCategoryAvatar("/x/cat", newF.path)
        await { prefs.current.categoryAvatars["/x/cat"] == newF.path }
        assertFalse(old.exists()) // the previous picture file is deleted
        assertTrue(newF.exists())
        feed.clearCategoryAvatar("/x/cat")
        await { !prefs.current.categoryAvatars.containsKey("/x/cat") && !newF.exists() }
        assertFalse(prefs.current.categoryAvatars.containsKey("/x/cat"))
        assertFalse(newF.exists())
    }
}
