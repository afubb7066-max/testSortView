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

class FeedBatchSendTest {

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
    fun reportsEachTransferAndAddsOnlySuccessfulFilesToOneUndoAction() = runBlocking {
        val fixture = fixture()
        try {
            val sourceDir = tmp.newFolder("sources")
            val destination = tmp.newFolder("destination")
            val success = File(sourceDir, "success.mp4").apply { writeText("video") }
            val failure = File(sourceDir, "failure.mp4").apply { writeText("video") }
            fixture.state.value = fixture.state.value.copy(errorPaths = setOf(success.path, failure.path))

            val queued = fixture.sender.sendPathsToCategory(listOf(success.path, failure.path), destination.path)
            assertEquals(2, queued.enqueuedCount)
            assertFalse(queued.isComplete)
            assertEquals(1, fixture.transfer.batchCalls)
            assertEquals(2, fixture.transfer.requests.size)
            assertEquals(setOf(success.path, failure.path), fixture.state.value.pendingTransferPaths)

            fixture.transfer.finish(fixture.transfer.requests[0])
            fixture.transfer.fail(fixture.transfer.requests[1])
            val completed = awaitComplete(fixture.sender)

            assertTrue(completed.undoSettled)
            assertTrue(completed.undoAvailable)
            assertEquals(2, completed.totalCount)
            assertEquals(1, completed.movedCount)
            assertEquals(1, completed.failedCount)
            assertEquals("disk full", completed.files.single { it.path == failure.path }.message)
            assertEquals(1, fixture.undoStack.size)
            assertEquals(listOf(success.path), fixture.undoStack.pop())
            assertEquals(
                listOf(success.path to File(destination, success.name).path),
                fixture.undo.popRoundContaining(success.path)?.pairs,
            )
            assertEquals(1, fixture.state.value.feedUndoDepth)
            assertEquals(setOf(failure.path), fixture.state.value.errorPaths)
            assertEquals(emptySet<String>(), fixture.state.value.pendingTransferPaths)
        } finally {
            fixture.scope.cancel()
        }
    }

    @Test
    fun feedPathsBecomePendingBeforeDestinationAndSpacePreflightCompletes() = runBlocking {
        val resolverEntered = CountDownLatch(1)
        val finishResolution = CountDownLatch(1)
        val resolver = FeedDestinationPathResolver { _, categoryPath, _ ->
            resolverEntered.countDown()
            if (!finishResolution.await(5, TimeUnit.SECONDS)) error("destination resolver timed out")
            categoryPath
        }
        val fixture = fixture(destinationResolver = resolver, ioDispatcher = Dispatchers.IO)
        try {
            val sourceDir = tmp.newFolder("pending-preflight-source")
            val destination = tmp.newFolder("pending-preflight-destination")
            val source = File(sourceDir, "pending.jpg").apply { writeText("payload") }
            fixture.state.value = fixture.state.value.copy(
                selection = setOf(source.path),
                selectionMode = true,
            )

            // The test waits on a blocking latch below, so dispatch outside runBlocking's
            // event loop or this child cannot start until after the timeout expires.
            val sending = async(Dispatchers.IO) {
                fixture.sender.sendPathsToCategory(listOf(source.path), destination.path)
            }
            assertTrue("destination resolution did not start", resolverEntered.await(3, TimeUnit.SECONDS))
            assertEquals(setOf(source.path), fixture.state.value.pendingTransferPaths)
            assertFalse(source.path in fixture.state.value.selection)
            assertFalse(sending.isCompleted)

            finishResolution.countDown()
            val queued = sending.await()
            assertEquals(1, queued.enqueuedCount)
            assertTrue(source.path in fixture.state.value.pendingTransferPaths)
            fixture.transfer.finish(fixture.transfer.requests.single())
            awaitComplete(fixture.sender, queued.batchId)
            assertFalse(source.path in fixture.state.value.pendingTransferPaths)
        } finally {
            finishResolution.countDown()
            fixture.scope.cancel()
        }
    }

    @Test
    fun sameFolderEntriesAreSkippedWithoutBreakingTheOtherQueuedMove() = runBlocking {
        val fixture = fixture()
        try {
            val sourceDir = tmp.newFolder("source")
            val destination = tmp.newFolder("destination")
            val alreadyThere = File(destination, "already.jpg").apply { writeText("x") }
            val source = File(sourceDir, "move.jpg").apply { writeText("y") }

            val queued = fixture.sender.sendPathsToCategory(
                listOf(alreadyThere.path, source.path),
                destination.path,
            )
            assertEquals(1, queued.enqueuedCount)
            assertEquals(1, queued.skippedCount)
            assertEquals(1, fixture.transfer.requests.size)
            assertEquals(source.path, fixture.transfer.requests.single().src)

            fixture.transfer.finish(fixture.transfer.requests.single())
            val completed = awaitComplete(fixture.sender)
            assertEquals(1, completed.movedCount)
            assertEquals(1, completed.skippedCount)
            assertEquals(listOf(source.path), fixture.undoStack.pop())
        } finally {
            fixture.scope.cancel()
        }
    }

    @Test
    fun dateSubfolderDestinationsAreSpaceCheckedAndQueuedInOneBatch() = runBlocking {
        val destination = tmp.newFolder("date-category")
        val sourceInCategory = File(destination, "IMG_20240305.jpg").apply { writeText("image") }
        val sourceDir = tmp.newFolder("date-sources")
        val sourceOutside = File(sourceDir, "clip.mp4").apply { writeText("video") }
        val resolver = FeedDestinationPathResolver { sourcePath, categoryPath, format ->
            assertEquals("YYYY", format)
            val folder = if (sourcePath == sourceInCategory.path) "2024" else "2025"
            File(categoryPath, folder).path
        }
        val fixture = fixture(resolver)
        try {
            val report = fixture.sender.sendPathsToCategory(
                listOf(sourceInCategory.path, sourceOutside.path),
                destination.path,
                dateSubfolderFormat = "YYYY",
            )

            assertEquals(2, report.enqueuedCount)
            assertEquals(emptyList<String>(), report.spaceCheck?.sameFolderPaths)
            assertEquals(2, report.spaceCheck?.transferablePaths?.size)
            assertEquals(
                listOf(File(destination, "2024").path, File(destination, "2025").path),
                fixture.transfer.requests.map { it.dstDir },
            )
            assertEquals(1, fixture.transfer.batchCalls)
        } finally {
            fixture.scope.cancel()
        }
    }

    @Test
    fun aSecondConcurrentBatchQueuesAfterTheFirstAndKeepsUndoRoundsSeparate() = runBlocking {
        val journal = UndoJournalCoordinator(UndoJournalStore(tmp.newFolder("queued-round-journal")))
        val fixture = fixture(undoJournalCoordinator = journal)
        try {
            val sourceDir = tmp.newFolder("source")
            val destination = tmp.newFolder("destination")
            val first = File(sourceDir, "first.jpg").apply { writeText("1") }
            val second = File(sourceDir, "second.jpg").apply { writeText("2") }

            val firstReport = fixture.sender.sendPathsToCategory(listOf(first.path), destination.path)
            val secondRequest = async {
                fixture.sender.sendPathsToCategory(listOf(first.path, second.path), destination.path)
            }

            withTimeout(3_000) {
                while (fixture.sender.reports.value.none { it.batchId != firstReport.batchId }) delay(5)
            }
            val queuedSecond = fixture.sender.reports.value.last()
            assertFalse(firstReport.isComplete)
            assertFalse(queuedSecond.isComplete)
            assertEquals(0, queuedSecond.enqueuedCount)
            assertEquals(
                listOf(FeedBatchFileStatus.SKIPPED, FeedBatchFileStatus.CHECKING_SPACE),
                queuedSecond.files.map { it.status },
            )
            assertEquals(
                "File is already in a feed batch",
                queuedSecond.files.single { it.path == first.path }.message,
            )
            assertEquals(setOf(first.path, second.path), fixture.state.value.pendingTransferPaths)
            assertEquals(1, fixture.transfer.requests.size)

            fixture.transfer.finish(fixture.transfer.requests.single())
            awaitComplete(fixture.sender, firstReport.batchId)
            val secondReport = secondRequest.await()
            assertEquals(1, secondReport.enqueuedCount)
            assertEquals(1, secondReport.skippedCount)
            assertEquals(listOf(first.path, second.path), fixture.transfer.requests.map { it.src })
            val firstRoundId = requireNotNull(firstReport.undoRoundId)
            val secondRoundId = requireNotNull(secondReport.undoRoundId)
            assertFalse("independent batches must have different journal rounds", firstRoundId == secondRoundId)

            fixture.transfer.finish(fixture.transfer.requests.last())
            awaitComplete(fixture.sender, secondReport.batchId)
            assertEquals(emptySet<String>(), fixture.state.value.pendingTransferPaths)
            assertEquals(listOf(second.path), fixture.undoStack.pop())
            assertEquals(listOf(first.path), fixture.undoStack.pop())
            assertEquals(
                listOf(first.path to File(destination, first.name).path),
                fixture.undo.popBatchForJournalRound(firstRoundId)?.pairs,
            )
            assertEquals(
                listOf(second.path to File(destination, second.name).path),
                fixture.undo.popBatchForJournalRound(secondRoundId)?.pairs,
            )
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
