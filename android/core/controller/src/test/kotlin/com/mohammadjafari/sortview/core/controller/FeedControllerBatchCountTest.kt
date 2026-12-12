package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.data.FeedPrefs
import com.mohammadjafari.sortview.fs.TransferEvent
import com.mohammadjafari.sortview.media.groupForExtension
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FeedControllerBatchCountTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private class AcceptingTransfer : TransferPort {
        override val events: Flow<TransferEvent> = emptyFlow()
        override fun enqueue(src: String, dst: String): Boolean = true
        override fun cancelAll(): Int = 0
        override fun isIdle(): Boolean = true
    }

    @Test
    fun batchSentFromGridUsesSharedSenderWithoutIncreasingFeedCounter() = runBlocking {
        val source = tmp.newFolder("source")
        val destination = tmp.newFolder("destination")
        val file = File(source, "grid.jpg").apply { writeText("data") }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val state = kotlinx.coroutines.flow.MutableStateFlow(SortUiState())
        val transfer = AcceptingTransfer()
        val undo = UndoController(
            scope = scope,
            state = state,
            transfer = transfer,
            scan = object : ScanPort {
                override var statusAfterRescan: com.mohammadjafari.sortview.core.model.StatusMessage? = null
                override fun scanFolder() = Unit
                override fun openFolderWithCache(path: String) = Unit
                override fun updateFolderFingerprint() = Unit
                override fun fileToSortFile(file: File) =
                    com.mohammadjafari.sortview.core.model.SortFile(
                        file.absolutePath,
                        file.name,
                        groupForExtension("jpg"),
                    )
            },
            scanMediaPaths = {},
            startTransferService = {},
            mainDispatcher = Dispatchers.Unconfined,
        )
        val controller = FeedController(
            scope = scope,
            state = state,
            loadPrefs = { FeedPrefs() },
            savePrefs = {},
            config = object : ConfigPort {
                override fun saveConfig() = Unit
            },
            undo = undo,
            mainDispatcher = Dispatchers.Unconfined,
        )

        try {
            val report = withTimeout(5_000) {
                controller.sendPathsToCategory(
                    listOf(file.path),
                    destination.path,
                    countAsFeed = false,
                )
            }
            assertEquals(1, report.enqueuedCount)
            assertEquals(0, state.value.feedSentTotal)
        } finally {
            scope.cancel()
        }
    }
}
