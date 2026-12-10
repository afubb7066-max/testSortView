package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.core.controller.ConfigPort
import com.mohammadjafari.sortview.core.controller.FeedController
import com.mohammadjafari.sortview.core.controller.ScanPort
import com.mohammadjafari.sortview.core.controller.TransferPort
import com.mohammadjafari.sortview.core.controller.UndoController
import com.mohammadjafari.sortview.core.model.FeedShortcutPreferences
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.model.StatusMessage
import com.mohammadjafari.sortview.data.FeedPrefs
import com.mohammadjafari.sortview.fs.TransferEvent
import com.mohammadjafari.sortview.media.MediaGroup
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test

class FeedShortcutControllerTest {

    private class NoOpTransfer : TransferPort {
        override val events: Flow<TransferEvent> = emptyFlow()
        override fun enqueue(src: String, dst: String) = true
        override fun cancelAll() = 0
        override fun isIdle() = true
    }

    private class NoOpScan : ScanPort {
        override var statusAfterRescan: StatusMessage? = null
        override fun scanFolder() = Unit
        override fun openFolderWithCache(path: String) = Unit
        override fun updateFolderFingerprint() = Unit
        override fun fileToSortFile(file: File) = SortFile(file.path, file.name, MediaGroup.OTHER)
    }

    @Test
    fun pinnedActionsAreNormalizedAndPersistedInUserOrder() = runBlocking {
        val state = MutableStateFlow(SortUiState())
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        var prefs = FeedPrefs()
        val persisted = CompletableDeferred<FeedPrefs>()
        val undo = UndoController(
            scope = scope,
            state = state,
            transfer = NoOpTransfer(),
            scan = NoOpScan(),
            scanMediaPaths = {},
            startTransferService = {},
            mainDispatcher = Dispatchers.Unconfined,
        )
        val controller = FeedController(
            scope = scope,
            state = state,
            loadPrefs = { prefs },
            savePrefs = {
                prefs = it
                persisted.complete(it)
            },
            config = object : ConfigPort {
                override fun saveConfig() = Unit
            },
            undo = undo,
            mainDispatcher = Dispatchers.Unconfined,
        )
        val expected = listOf(
            FeedShortcutPreferences.RANGE_ANCHOR,
            FeedShortcutPreferences.RANGE_FROM_START,
            FeedShortcutPreferences.TOGGLE_SOUND,
            FeedShortcutPreferences.OPEN_WITH,
            FeedShortcutPreferences.RANGE_THROUGH_END,
        )

        try {
            controller.setPinnedFeedActions(
                listOf(
                    FeedShortcutPreferences.LAST_FILE,
                    "removed_action",
                    FeedShortcutPreferences.FIRST_FILE,
                    FeedShortcutPreferences.LAST_FILE,
                    FeedShortcutPreferences.SEND_TO_CATEGORY,
                    FeedShortcutPreferences.RANGE_ANCHOR,
                    FeedShortcutPreferences.RANGE_FROM_START,
                    FeedShortcutPreferences.TOGGLE_SOUND,
                    FeedShortcutPreferences.OPEN_WITH,
                    FeedShortcutPreferences.RANGE_THROUGH_END,
                ),
            )

            val saved = withTimeout(3_000) { persisted.await() }
            assertEquals(expected, controller.feedPrefs.value.pinnedFeedActions)
            assertEquals(expected, saved.pinnedFeedActions)
            assertEquals(expected, prefs.pinnedFeedActions)
        } finally {
            scope.cancel()
        }
    }
}
