package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.data.FeedPrefs
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.fs.TransferEvent
import com.mohammadjafari.sortview.media.groupForExtension
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FeedDateSubfolderPreferencesTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private class FakePrefs {
        private val lock = Any()
        private var stored = FeedPrefs()

        var current: FeedPrefs
            get() = synchronized(lock) { stored }
            set(value) = synchronized(lock) { stored = value }

        fun save(prefs: FeedPrefs) = synchronized(lock) { stored = prefs }
    }

    private class NeverFlow : Flow<TransferEvent> {
        override suspend fun collect(collector: kotlinx.coroutines.flow.FlowCollector<TransferEvent>) {
            kotlinx.coroutines.awaitCancellation()
        }
    }

    private class RecordingEngine : TransferPort {
        override val events: Flow<TransferEvent> = NeverFlow()
        override fun enqueue(src: String, dst: String) = true
        override fun cancelAll() = 0
        override fun isIdle() = true
    }

    private class RecordingScan : ScanPort {
        override var statusAfterRescan: com.mohammadjafari.sortview.core.model.StatusMessage? = null
        override fun scanFolder() = Unit
        override fun openFolderWithCache(path: String) = Unit
        override fun updateFolderFingerprint() = Unit
        override fun fileToSortFile(file: File) =
            SortFile(file.absolutePath, file.name, groupForExtension("txt"))
    }

    private class RecordingConfig : ConfigPort {
        override fun saveConfig() = Unit
    }

    private fun feed(state: MutableStateFlow<SortUiState>, prefs: FakePrefs): FeedController {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        val undo = UndoController(
            scope = scope,
            state = state,
            transfer = RecordingEngine(),
            scan = RecordingScan(),
            scanMediaPaths = { },
            startTransferService = { },
            mainDispatcher = Dispatchers.Unconfined,
        )
        return FeedController(
            scope = scope,
            state = state,
            loadPrefs = { prefs.current },
            savePrefs = prefs::save,
            config = RecordingConfig(),
            undo = undo,
            mainDispatcher = Dispatchers.Unconfined,
        )
    }

    private fun await(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 3_000
        while (!condition()) {
            if (System.currentTimeMillis() > deadline) error("condition not met in time")
            Thread.sleep(10)
        }
    }

    @Test
    fun normalizesKeysAndFormatsAndSupportsOverridesAndInheritance() {
        val prefs = FakePrefs()
        val category = tmp.newFolder("date-category")
        prefs.current = FeedPrefs(
            defaultDateSubfolderFormat = " yyyy_mm ",
            categoryDateSubfolderFormats = mapOf(File(category, ".").path to "yyyy_mm_dd"),
        )
        val feed = feed(MutableStateFlow(SortUiState()), prefs)
        val normalizedPath = Paths.normalizedPath(category.path)

        assertEquals("YYYY_MM_DD", feed.effectiveDateSubfolderFormat(category.path))
        assertEquals(setOf(normalizedPath), feed.feedPrefs.value.categoryDateSubfolderFormats.keys)
        assertEquals("YYYY_MM", feed.feedPrefs.value.defaultDateSubfolderFormat)

        feed.setDefaultDateSubfolderFormat("YYYY_SLASH_MM")
        await { prefs.current.defaultDateSubfolderFormat == "YYYY_SLASH_MM" }
        feed.setCategoryDateSubfolderFormat(category.path, "OFF")
        await { prefs.current.categoryDateSubfolderFormats[normalizedPath] == "OFF" }
        assertEquals("OFF", feed.effectiveDateSubfolderFormat(category.path))
        feed.setCategoryDateSubfolderFormat(category.path, null)
        await { normalizedPath !in prefs.current.categoryDateSubfolderFormats }
        assertEquals("YYYY_SLASH_MM", feed.effectiveDateSubfolderFormat(category.path))
    }

    @Test
    fun movingCategoryTransfersOverrideToTheNewNormalizedPath() {
        val prefs = FakePrefs()
        val oldCategory = tmp.newFolder("old-date-category")
        val newCategory = tmp.newFolder("new-date-category")
        prefs.current = FeedPrefs(
            categoryDateSubfolderFormats = mapOf(oldCategory.path to "YYYY_MM"),
        )
        val feed = feed(MutableStateFlow(SortUiState()), prefs)

        feed.moveCategoryDateSubfolderFormat(File(oldCategory, ".").path, newCategory.path)
        val newPath = Paths.normalizedPath(newCategory.path)
        await { prefs.current.categoryDateSubfolderFormats.keys == setOf(newPath) }
        assertEquals("YYYY_MM", feed.effectiveDateSubfolderFormat(newCategory.path))
        assertEquals("OFF", feed.effectiveDateSubfolderFormat(oldCategory.path))
    }
}
