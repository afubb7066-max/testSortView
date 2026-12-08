package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.core.controller.FeedBatchSender
import com.mohammadjafari.sortview.core.controller.FeedBatchSendResult
import com.mohammadjafari.sortview.core.controller.ScanPort
import com.mohammadjafari.sortview.core.controller.TransferPort
import com.mohammadjafari.sortview.core.controller.UndoController
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.model.StatusMessage
import com.mohammadjafari.sortview.core.model.TransferEnqueueRequest
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.fs.TransferEvent
import com.mohammadjafari.sortview.fs.TransferSpaceCheck
import com.mohammadjafari.sortview.media.groupForExtension
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * S15 batch send regressions: ONE enqueue → ONE undo round for the whole
 * range, a live per-file report derived from the state deltas the undo
 * collector books, the same-folder skip, and the cross-volume space gate
 * that refuses the batch BEFORE any file is touched.
 */
class FeedBatchSendTest {

    @get:Rule
    val tmp = TemporaryFolder()

    /** Records enqueues; Finished/Error events are emitted on demand by the test. */
    private class ScriptedEngine : TransferPort {
        private val _events = MutableSharedFlow<TransferEvent>(extraBufferCapacity = 64)
        override val events: Flow<TransferEvent> = _events
        val enqueued = mutableListOf<Pair<String, String>>()

        override fun enqueue(src: String, dst: String): Boolean {
            enqueued += src to dst
            return true
        }

        override fun enqueueBatch(requests: List<TransferEnqueueRequest>): List<Boolean> {
            requests.forEach { enqueued += it.src to it.dstDir }
            return requests.map { true }
        }

        override fun cancelAll(): Int = 0
        override fun isIdle(): Boolean = true

        suspend fun finish(src: String, newPath: String) {
            _events.emit(TransferEvent.Finished(src, newPath))
        }

        suspend fun fail(src: String, message: String) {
            _events.emit(TransferEvent.Error(src, message))
        }
    }

    private class RecordingScan : ScanPort {
        override var statusAfterRescan: StatusMessage? = null
        override fun scanFolder() {}
        override fun openFolderWithCache(path: String) {}
        override fun updateFolderFingerprint() {}
        override fun fileToSortFile(file: File): SortFile =
            SortFile(file.absolutePath, file.name, groupForExtension("txt"))
    }

    private fun filesState(files: List<File>): MutableStateFlow<SortUiState> = MutableStateFlow(
        SortUiState(files = files.map { SortFile(it.absolutePath, it.name, groupForExtension("txt")) }),
    )

    private fun newUndo(state: MutableStateFlow<SortUiState>, engine: ScriptedEngine): UndoController =
        UndoController(
            scope = CoroutineScope(Dispatchers.Unconfined + Job()),
            state = state,
            transfer = engine,
            scan = RecordingScan(),
            scanMediaPaths = { },
            startTransferService = { },
            mainDispatcher = Dispatchers.Unconfined,
        )

    private fun newSender(
        state: MutableStateFlow<SortUiState>,
        undo: UndoController,
        spaceCheck: TransferSpaceCheck = TransferSpaceCheck(),
    ): FeedBatchSender = FeedBatchSender(
        scope = CoroutineScope(Dispatchers.Unconfined + Job()),
        state = state,
        undo = undo,
        spaceCheck = spaceCheck,
        pollIntervalMs = 10,
    )

    private fun await(timeoutMs: Long = 3_000, cond: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!cond()) {
            if (System.currentTimeMillis() > deadline) throw AssertionError("condition not met in time")
            Thread.sleep(10)
        }
    }

    private fun threeFiles(dir: File): List<File> = (1..3).map { index ->
        File(dir, "clip$index.txt").apply { writeText("payload-$index") }
    }

    @Test
    fun batchSend_enqueuesOneRoundReportsEveryFileAndSealsOneUndoRound() = runBlocking {
        val srcDir = tmp.newFolder("batch-src")
        val dstDir = tmp.newFolder("batch-dst")
        val files = threeFiles(srcDir)
        val state = filesState(files)
        val engine = ScriptedEngine()
        val undo = newUndo(state, engine)
        undo.attach()
        val sender = newSender(state, undo)

        val result = sender.sendPathsToCategory(files.map { it.absolutePath }, dstDir.absolutePath)
        assertEquals(FeedBatchSendResult.Queued(count = 3, skippedSameFolder = 0), result)
        assertEquals(3, engine.enqueued.size)
        assertTrue(engine.enqueued.all { it.second == dstDir.absolutePath })

        for (file in files) engine.finish(file.absolutePath, File(dstDir, file.name).absolutePath)
        await { sender.report.value?.finished == true }
        val report = sender.report.value!!
        assertEquals(3, report.total)
        assertEquals(3, report.succeeded)
        assertEquals(0, report.failed)
        assertTrue(report.failedPaths.isEmpty())

        // ONE undo round carries the whole batch; nothing else was sealed.
        assertTrue(undo.canUndoNow)
        assertTrue(undo.popRoundContaining(files[0].absolutePath) != null)
        assertNull("the range must ride a single round", undo.popRoundContaining(files[1].absolutePath))
        assertTrue(state.value.files.isEmpty())
    }

    @Test
    fun batchSend_reportsFailedFilesAlongsideSucceededOnes() = runBlocking {
        val srcDir = tmp.newFolder("fail-src")
        val dstDir = tmp.newFolder("fail-dst")
        val files = threeFiles(srcDir)
        val state = filesState(files)
        val engine = ScriptedEngine()
        val undo = newUndo(state, engine)
        undo.attach()
        val sender = newSender(state, undo)

        sender.sendPathsToCategory(files.map { it.absolutePath }, dstDir.absolutePath)
        engine.finish(files[0].absolutePath, File(dstDir, files[0].name).absolutePath)
        engine.finish(files[1].absolutePath, File(dstDir, files[1].name).absolutePath)
        engine.fail(files[2].absolutePath, "disk full")
        await { sender.report.value?.finished == true }

        val report = sender.report.value!!
        assertEquals(3, report.total)
        assertEquals(2, report.succeeded)
        assertEquals(1, report.failed)
        assertEquals(listOf(files[2].absolutePath), report.failedPaths)
        // The failed file stays in the feed list; the moved ones leave it.
        assertEquals(listOf(files[2].absolutePath), state.value.files.map { it.path })
        assertTrue(state.value.errorPaths.contains(files[2].absolutePath))
        // The two successful moves are still undoable as one round.
        assertTrue(undo.canUndoNow)
        assertTrue(undo.popRoundContaining(files[0].absolutePath) != null)
        sender.clearReport()
    }

    @Test
    fun sameFolderFilesAreSkippedAndOnlyMovableOnesAreEnqueued() = runBlocking {
        val dstDir = tmp.newFolder("mixed-dst")
        val srcDir = tmp.newFolder("mixed-src")
        val inDst = File(dstDir, "already.txt").apply { writeText("d") }
        val inSrc = File(srcDir, "movable.txt").apply { writeText("s") }
        val state = filesState(listOf(inDst, inSrc))
        val engine = ScriptedEngine()
        val undo = newUndo(state, engine)
        undo.attach()
        val sender = newSender(state, undo)

        val result = sender.sendPathsToCategory(
            listOf(inDst.absolutePath, inSrc.absolutePath),
            dstDir.absolutePath,
        )
        assertEquals(FeedBatchSendResult.Queued(count = 1, skippedSameFolder = 1), result)
        assertEquals(listOf(inSrc.absolutePath to dstDir.absolutePath), engine.enqueued)
        sender.clearReport()
    }

    @Test
    fun invalidOrBlankDestinationIsRefusedWithoutEnqueue() = runBlocking {
        val srcDir = tmp.newFolder("inv-src")
        val file = File(srcDir, "a.txt").apply { writeText("a") }
        val state = filesState(listOf(file))
        val engine = ScriptedEngine()
        val undo = newUndo(state, engine)
        undo.attach()
        val sender = newSender(state, undo)

        assertEquals(
            FeedBatchSendResult.InvalidDestination,
            sender.sendPathsToCategory(listOf(file.absolutePath), "relative/path"),
        )
        assertEquals(
            FeedBatchSendResult.InvalidDestination,
            sender.sendPathsToCategory(listOf(file.absolutePath), "   "),
        )
        assertTrue(engine.enqueued.isEmpty())
        assertEquals(FeedBatchSendResult.NothingQueued, sender.sendPathsToCategory(emptyList(), "/x/dst"))
        assertTrue(engine.enqueued.isEmpty())
    }

    @Test
    fun insufficientCrossVolumeSpace_refusesBeforeAnyFileIsTouched() = runBlocking {
        val srcDir = tmp.newFolder("gate-src")
        val file = File(srcDir, "big.txt").apply { writeText("x".repeat(100)) }
        val sharedMemory = File("/dev/shm")
        Assume.assumeTrue("requires a second filesystem", sharedMemory.isDirectory)
        val dstDir = java.nio.file.Files
            .createTempDirectory(sharedMemory.toPath(), "batch-gate-")
            .toFile()
        try {
            Assume.assumeTrue(Paths.storageVolumeId(srcDir) != Paths.storageVolumeId(dstDir))
            val state = filesState(listOf(file))
            val engine = ScriptedEngine()
            val undo = newUndo(state, engine)
            undo.attach()
            val sender = newSender(
                state,
                undo,
                spaceCheck = TransferSpaceCheck(freeBytes = { 10L }, marginBytes = 1L),
            )

            val result = sender.sendPathsToCategory(listOf(file.absolutePath), dstDir.absolutePath)
            // needed = 100 real bytes + 1 margin; only 10 bytes free.
            assertEquals(FeedBatchSendResult.InsufficientSpace(neededBytes = 101L, freeBytes = 10L), result)
            assertTrue("nothing may be enqueued when the gate refuses", engine.enqueued.isEmpty())
            assertEquals("the feed list must stay untouched", listOf(file.absolutePath), state.value.files.map { it.path })
            assertNull(sender.report.value)
        } finally {
            dstDir.deleteRecursively()
        }
    }
}
