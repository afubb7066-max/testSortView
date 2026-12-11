package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.core.controller.ConfigPort
import com.mohammadjafari.sortview.core.controller.FeedController
import com.mohammadjafari.sortview.core.controller.ScanPort
import com.mohammadjafari.sortview.core.controller.TransferPort
import com.mohammadjafari.sortview.core.controller.UndoController
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.data.FeedPrefs
import com.mohammadjafari.sortview.fs.TransferEvent
import com.mohammadjafari.sortview.media.groupForExtension
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FeedControllerAvatarTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private class NoTransfers : TransferPort {
        override val events: Flow<TransferEvent> = emptyFlow()
        override fun enqueue(src: String, dst: String) = false
        override fun cancelAll() = 0
        override fun isIdle() = true
    }

    private class NoScan : ScanPort {
        override var statusAfterRescan: com.mohammadjafari.sortview.core.model.StatusMessage? = null
        override fun scanFolder() = Unit
        override fun openFolderWithCache(path: String) = Unit
        override fun updateFolderFingerprint() = Unit
        override fun fileToSortFile(file: File) = SortFile(file.absolutePath, file.name, groupForExtension("txt"))
    }

    private fun feed(prefs: MutableStateFlow<FeedPrefs>): FeedController {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        val state = MutableStateFlow(SortUiState())
        val undo = UndoController(
            scope = scope,
            state = state,
            transfer = NoTransfers(),
            scan = NoScan(),
            scanMediaPaths = {},
            startTransferService = {},
            mainDispatcher = Dispatchers.Unconfined,
        )
        return FeedController(
            scope = scope,
            state = state,
            loadPrefs = { prefs.value },
            savePrefs = { prefs.value = it },
            config = object : ConfigPort { override fun saveConfig() = Unit },
            undo = undo,
            mainDispatcher = Dispatchers.Unconfined,
        )
    }

    private fun await(timeoutMs: Long = 3_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            if (System.currentTimeMillis() > deadline) throw AssertionError("condition not met in time")
            Thread.sleep(10)
        }
    }

    @Test
    fun recordCategoryAvatar_replacesAndDeletesThePreviousFile() {
        val prefs = MutableStateFlow(FeedPrefs())
        val feed = feed(prefs)
        val old = File(tmp.newFolder("avatars-a"), "old.jpg").apply { writeText("a") }
        val newFile = File(tmp.newFolder("avatars-b"), "new.jpg").apply { writeText("b") }

        feed.recordCategoryAvatar("/x/cat", old.path)
        await { prefs.value.categoryAvatars["/x/cat"] == old.path }
        feed.recordCategoryAvatar("/x/cat", newFile.path)
        await { prefs.value.categoryAvatars["/x/cat"] == newFile.path }
        assertFalse(old.exists())
        assertTrue(newFile.exists())
        feed.clearCategoryAvatar("/x/cat")
        await { "/x/cat" !in prefs.value.categoryAvatars && !newFile.exists() }
        assertFalse("/x/cat" in prefs.value.categoryAvatars)
        assertFalse(newFile.exists())
    }
}
