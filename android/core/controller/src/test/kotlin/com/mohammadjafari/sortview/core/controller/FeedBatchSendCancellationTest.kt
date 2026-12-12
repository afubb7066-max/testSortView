package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.model.TransferEnqueueRequest
import com.mohammadjafari.sortview.core.model.TransferFileFingerprint
import com.mohammadjafari.sortview.core.model.TransferJournalMilestone
import com.mohammadjafari.sortview.core.model.TransferJournalUpdate
import com.mohammadjafari.sortview.data.FeedUndoStack
import com.mohammadjafari.sortview.data.undo.UndoJournalCoordinator
import com.mohammadjafari.sortview.data.undo.UndoJournalStore
import com.mohammadjafari.sortview.fs.DestinationPathValidator
import com.mohammadjafari.sortview.fs.NoOpTransferHubPort
import com.mohammadjafari.sortview.fs.TransferCoordinator
import com.mohammadjafari.sortview.fs.TransferEvent
import com.mohammadjafari.sortview.fs.TransferFailureKind
import com.mohammadjafari.sortview.fs.TransferHubPort
import com.mohammadjafari.sortview.fs.TransferSpaceCheck
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FeedBatchSendCancellationTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private class FakeTransfer : TransferPort {
        private val bus = MutableSharedFlow<TransferEvent>(extraBufferCapacity = 32)
        override val events: Flow<TransferEvent> = bus
        val requests = mutableListOf<TransferEnqueueRequest>()
        var batchCalls = 0

        override fun enqueue(src: String, dst: String): Boolean {
            requests += TransferEnqueueRequest(src, dst)
            return true
        }

        override fun enqueue(src: String, dst: String, journalTicket: com.mohammadjafari.sortview.core.model.TransferJournalTicket?): Boolean {
            requests += TransferEnqueueRequest(src, dst, journalTicket)
            return true
        }

        override fun enqueueBatch(requests: List<TransferEnqueueRequest>): List<Boolean> {
            batchCalls++
            this.requests += requests
            return requests.map { true }
        }

        override fun cancelAll(): Int = 0
        override fun isIdle(): Boolean = true

        fun finish(request: TransferEnqueueRequest) {
            bus.tryEmit(
                TransferEvent.Finished(
                    request.src,
                    File(request.dstDir, File(request.src).name).path,
                    request.journalTicket,
                ),
            )
        }

        fun fail(request: TransferEnqueueRequest) {
            bus.tryEmit(
                TransferEvent.Error(
                    request.src,
                    "disk full",
                    TransferFailureKind.GENERAL,
                    request.journalTicket,
                ),
            )
        }
    }

    private data class Fixture(
        val scope: CoroutineScope,
        val state: MutableStateFlow<SortUiState>,
        val transfer: FakeTransfer,
        val undo: UndoController,
        val undoStack: FeedUndoStack,
        val sender: FeedBatchSender,
    )

    private fun fixture(
        destinationResolver: FeedDestinationPathResolver = CategoryRootDestinationPathResolver,
        undoJournalCoordinator: UndoJournalCoordinator? = null,
        hub: TransferHubPort = NoOpTransferHubPort,
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        ioDispatcher: CoroutineDispatcher = Dispatchers.Unconfined,
    ): Fixture {
        val state = MutableStateFlow(SortUiState())
        val transfer = FakeTransfer()
        val validator = object : DestinationPathValidator {
            override fun isValidDestination(destination: File): Boolean {
                var existing = destination
                while (!existing.exists()) existing = existing.parentFile ?: return false
                return existing.isDirectory
            }
        }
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
                        com.mohammadjafari.sortview.media.groupForExtension("txt"),
                    )
            },
            scanMediaPaths = {},
            startTransferService = {},
            mainDispatcher = Dispatchers.Unconfined,
            hub = hub,
            destinationValidator = validator,
            undoJournalCoordinator = undoJournalCoordinator,
        )
        undo.attach()
        val stack = FeedUndoStack()
        val sender = FeedBatchSender(
            scope = scope,
            state = state,
            undo = undo,
            feedUndoStack = stack,
            spaceCheck = TransferSpaceCheck(
                ioDispatcher = ioDispatcher,
                sameVolume = { _, _ -> true },
            ),
            destinationResolver = destinationResolver,
            ioDispatcher = ioDispatcher,
        )
        return Fixture(scope, state, transfer, undo, stack, sender)
    }

    @Test
    fun aCommitFlushFailureReleasesTheQueueAndBlocksTheNextFeedBatchSafely() = runBlocking {
        val journalFiles = tmp.newFolder("failed-feed-commit-journal")
        val journal = UndoJournalCoordinator(UndoJournalStore(journalFiles))
        val fixture = fixture(undoJournalCoordinator = journal)
        try {
            val sourceDir = tmp.newFolder("failed-feed-source")
            val destinationDir = tmp.newFolder("failed-feed-destination")
            val first = File(sourceDir, "first.jpg").apply { writeText("first") }
            val second = File(sourceDir, "second.jpg").apply { writeText("second") }
            val firstReport = fixture.sender.sendPathsToCategory(listOf(first.path), destinationDir.path)
            val firstRequest = fixture.transfer.requests.single()
            val ticket = requireNotNull(firstRequest.journalTicket)
            val fingerprint = TransferFileFingerprint(first.length(), first.lastModified())
            val destinationPath = File(firstRequest.dstDir, first.name).absolutePath

            journal.record(
                TransferJournalUpdate(
                    ticket = ticket,
                    milestone = TransferJournalMilestone.PREPARED,
                    sourcePath = first.absolutePath,
                    destinationDirectory = firstRequest.dstDir,
                ),
            )
            journal.record(
                TransferJournalUpdate(
                    ticket = ticket,
                    milestone = TransferJournalMilestone.RENAME_PREPARED,
                    sourcePath = first.absolutePath,
                    destinationDirectory = firstRequest.dstDir,
                    destinationPath = destinationPath,
                    sourceFingerprint = fingerprint,
                ),
            )
            journal.record(
                TransferJournalUpdate(
                    ticket = ticket,
                    milestone = TransferJournalMilestone.RENAMED,
                    sourcePath = first.absolutePath,
                    destinationDirectory = firstRequest.dstDir,
                    destinationPath = destinationPath,
                    destinationFingerprint = fingerprint,
                ),
            )
            journal.record(
                TransferJournalUpdate(
                    ticket = ticket,
                    milestone = TransferJournalMilestone.COMMITTED,
                    sourcePath = first.absolutePath,
                    destinationDirectory = firstRequest.dstDir,
                    destinationPath = destinationPath,
                ),
            )

            val logFile = File(journalFiles, UndoJournalStore.LOG_FILE_NAME)
            assertTrue(logFile.delete())
            assertTrue(logFile.mkdir())
            fixture.transfer.finish(firstRequest)
            val completedFirst = awaitComplete(fixture.sender, firstReport.batchId)
            assertTrue(completedFirst.undoSettled)
            assertFalse("a failed durable COMMITTED append must not offer Undo", completedFirst.undoAvailable)
            withTimeout(3_000) {
                while (fixture.state.value.status?.parts?.firstOrNull()?.msgKey !=
                    com.mohammadjafari.sortview.core.model.MsgKey.MSG_UNDO_JOURNAL_WRITE_FAILED
                ) delay(5)
            }

            val blocked = withTimeout(3_000) {
                fixture.sender.sendPathsToCategory(listOf(second.path), destinationDir.path)
            }
            assertEquals(FeedBatchFileStatus.FAILED, blocked.files.single().status)
            assertTrue(blocked.files.single().message.orEmpty().contains("Undo journal could not be saved"))
            assertEquals("the next batch must not reach the engine", 1, fixture.transfer.requests.size)
            assertFalse(second.path in fixture.state.value.pendingTransferPaths)
        } finally {
            fixture.scope.cancel()
        }
    }

    @Test
    fun cancelDropsFeedBatchesThatHaveNotReachedTheTransferEngine() = runBlocking {
        val fixture = fixture()
        try {
            assertEquals(0L, fixture.undo.currentTransferCancellationGeneration)
            val sourceDir = tmp.newFolder("cancel-queued-source")
            val destination = tmp.newFolder("cancel-queued-destination")
            val first = File(sourceDir, "first.jpg").apply { writeText("1") }
            val second = File(sourceDir, "second.jpg").apply { writeText("2") }

            val firstReport = fixture.sender.sendPathsToCategory(listOf(first.path), destination.path)
            val secondRequest = async {
                fixture.sender.sendPathsToCategory(listOf(second.path), destination.path)
            }
            withTimeout(3_000) {
                while (fixture.sender.reports.value.none { it.batchId != firstReport.batchId }) delay(5)
            }
            val secondId = fixture.sender.reports.value.last().batchId

            fixture.undo.cancelTransfers()
            assertEquals(1L, fixture.undo.currentTransferCancellationGeneration)
            val cancelled = awaitComplete(fixture.sender, secondId)
            assertEquals(FeedBatchFileStatus.CANCELLED, cancelled.files.single().status)
            assertFalse(second.path in fixture.state.value.pendingTransferPaths)
            assertEquals(1, fixture.transfer.requests.size)

            fixture.transfer.finish(fixture.transfer.requests.single())
            awaitComplete(fixture.sender, firstReport.batchId)
            assertEquals(FeedBatchFileStatus.CANCELLED, secondRequest.await().files.single().status)
            assertEquals(listOf(first.path), fixture.transfer.requests.map { it.src })
        } finally {
            fixture.scope.cancel()
        }
    }

    @Test
    fun serviceCancelSignalCancelsFeedBatchesWaitingAboveTheTransferEngine() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val hub = TransferCoordinator(scope = scope)
        val fixture = fixture(hub = hub, scope = scope)
        try {
            assertEquals(0L, fixture.undo.currentTransferCancellationGeneration)
            val sourceDir = tmp.newFolder("service-cancel-source")
            val destination = tmp.newFolder("service-cancel-destination")
            val first = File(sourceDir, "first.jpg").apply { writeText("1") }
            val waiting = File(sourceDir, "waiting.jpg").apply { writeText("2") }

            val firstReport = fixture.sender.sendPathsToCategory(listOf(first.path), destination.path)
            val waitingRequest = async {
                fixture.sender.sendPathsToCategory(listOf(waiting.path), destination.path)
            }
            withTimeout(3_000) {
                while (fixture.sender.reports.value.none { it.batchId != firstReport.batchId }) delay(5)
            }
            val waitingId = fixture.sender.reports.value.last().batchId

            // The coordinator publishes a signal even with no engine-side drops; the second Feed
            // batch has not reached the engine, so that signal must invalidate its captured epoch.
            assertEquals(0, hub.cancelFromService())
            assertTrue(fixture.undo.currentTransferCancellationGeneration > 0L)
            val cancelled = awaitComplete(fixture.sender, waitingId)
            assertEquals(FeedBatchFileStatus.CANCELLED, cancelled.files.single().status)
            assertFalse(waiting.path in fixture.state.value.pendingTransferPaths)
            assertEquals(listOf(first.path), fixture.transfer.requests.map { it.src })

            fixture.transfer.finish(fixture.transfer.requests.single())
            awaitComplete(fixture.sender, firstReport.batchId)
            assertEquals(FeedBatchFileStatus.CANCELLED, waitingRequest.await().files.single().status)
        } finally {
            fixture.scope.cancel()
        }
    }

    private suspend fun awaitComplete(
        sender: FeedBatchSender,
        batchId: Long = sender.reports.value.last().batchId,
    ): FeedBatchSendReport = withTimeout(3_000) {
        while (true) {
            sender.reports.value.firstOrNull { it.batchId == batchId }?.let { report ->
                if (report.isComplete) return@withTimeout report
            }
            delay(5)
        }
        error("unreachable")
    }
}
