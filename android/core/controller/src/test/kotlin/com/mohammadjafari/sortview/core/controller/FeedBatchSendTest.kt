package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.model.TransferEnqueueRequest
import com.mohammadjafari.sortview.data.FeedUndoStack
import com.mohammadjafari.sortview.fs.DestinationPathValidator
import com.mohammadjafari.sortview.fs.TransferEvent
import com.mohammadjafari.sortview.fs.TransferFailureKind
import com.mohammadjafari.sortview.fs.TransferSpaceCheck
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
    ): Fixture {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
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
            destinationValidator = validator,
        )
        undo.attach()
        val stack = FeedUndoStack()
        val sender = FeedBatchSender(
            scope = scope,
            state = state,
            undo = undo,
            feedUndoStack = stack,
            spaceCheck = TransferSpaceCheck(
                ioDispatcher = Dispatchers.Unconfined,
                sameVolume = { _, _ -> true },
            ),
            destinationResolver = destinationResolver,
            ioDispatcher = Dispatchers.Unconfined,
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

            fixture.transfer.finish(fixture.transfer.requests[0])
            fixture.transfer.fail(fixture.transfer.requests[1])
            val completed = awaitComplete(fixture.sender)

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
        } finally {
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
    fun aSecondConcurrentBatchCannotReorderOrSplitFeedUndoActions() = runBlocking {
        val fixture = fixture()
        try {
            val sourceDir = tmp.newFolder("source")
            val destination = tmp.newFolder("destination")
            val first = File(sourceDir, "first.jpg").apply { writeText("1") }
            val second = File(sourceDir, "second.jpg").apply { writeText("2") }

            val firstReport = fixture.sender.sendPathsToCategory(listOf(first.path), destination.path)
            val concurrent = fixture.sender.sendPathsToCategory(listOf(second.path), destination.path)

            assertFalse(firstReport.isComplete)
            assertTrue(concurrent.isComplete)
            assertEquals(FeedBatchRejection.ANOTHER_BATCH_ACTIVE, concurrent.rejection)
            assertEquals(0, concurrent.enqueuedCount)
            assertEquals(FeedBatchFileStatus.SKIPPED, concurrent.files.single().status)
            assertEquals(1, fixture.transfer.requests.size)

            fixture.transfer.finish(fixture.transfer.requests.single())
            awaitComplete(fixture.sender, firstReport.batchId)
            assertEquals(listOf(first.path), fixture.undoStack.pop())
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
