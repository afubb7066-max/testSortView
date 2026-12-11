package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.core.model.MsgKey

import com.mohammadjafari.sortview.fs.DestinationPathValidator
import com.mohammadjafari.sortview.fs.TransferCoordinator
import com.mohammadjafari.sortview.fs.TransferEvent
import com.mohammadjafari.sortview.fs.TransferFailureKind
import com.mohammadjafari.sortview.media.groupForExtension
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.model.StatusMessage
import com.mohammadjafari.sortview.core.model.TransferFileFingerprint
import com.mohammadjafari.sortview.core.model.TransferJournalMilestone
import com.mohammadjafari.sortview.core.model.TransferJournalTicket
import com.mohammadjafari.sortview.core.model.TransferJournalUpdate
import com.mohammadjafari.sortview.core.model.TransferRecoveryMarkerCodec
import com.mohammadjafari.sortview.core.controller.ScanPort
import com.mohammadjafari.sortview.core.controller.TransferEnginePort
import com.mohammadjafari.sortview.core.controller.TransferPort
import com.mohammadjafari.sortview.core.controller.UndoController
import com.mohammadjafari.sortview.data.UndoBatch
import com.mohammadjafari.sortview.data.UndoMove
import com.mohammadjafari.sortview.data.undo.JournalEntry
import com.mohammadjafari.sortview.data.undo.JournalEntryState
import com.mohammadjafari.sortview.data.undo.JournalFileFingerprint
import com.mohammadjafari.sortview.data.undo.JournalTransferMode
import com.mohammadjafari.sortview.data.undo.UndoJournalCoordinator
import com.mohammadjafari.sortview.data.undo.UndoJournalStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * v1.5.3 refactor part 3 JVM tests for [UndoController] — the whole
 * transfer/undo pipeline driven against real temporary directories: the
 * fake engine records enqueues (the test itself performs the move, like
 * the real worker would) and then emits the real [TransferEvent]s, so the
 * batch open → expect → record → seal → undo → restore round runs exactly
 * as it does on the device. Only the Context touch points (MediaStore
 * refresh, foreground service start) are lambdas wired to no-ops.
 */
class UndoControllerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    // ---------------- enqueue ----------------

    @Test
    fun enqueueMove_skipsSameFolderPairsAndSealsTheEmptyBatch() {
        val src = tmp.newFolder("src")
        val f = File(src, "a.txt"); f.writeText("x")
        val state = MutableStateFlow(SortUiState(candidateFolder = src.path))
        val engine = FakeEngine(); val scan = FakeScan()
        val undo = newTestUndoController(state, engine, scan)
        undo.doEnqueue(listOf(f.path), src.path)
        assertTrue(engine.enqueued.isEmpty())
        assertEquals(MsgKey.MSG_NO_NEW_FILES_QUEUED, state.value.status?.parts?.first()?.msgKey)
        assertFalse(undo.canUndoNow) // the v1.2.0 empty-batch seal
    }

    @Test
    fun enqueueMove_queuesTheMoveAndReportsIt() {
        val src = tmp.newFolder("src2"); val dst = tmp.newFolder("dst2")
        val f = File(src, "a.txt"); f.writeText("x")
        val state = MutableStateFlow(SortUiState(candidateFolder = src.path))
        val engine = FakeEngine(); val scan = FakeScan()
        val undo = newTestUndoController(state, engine, scan)
        undo.doEnqueue(listOf(f.path), dst.path)
        assertEquals(listOf(f.path to dst.path), engine.enqueued)
        assertEquals(MsgKey.MSG_QUEUED_N, state.value.status?.parts?.first()?.msgKey)
        assertEquals(setOf(f.path), state.value.pendingTransferPaths)
        // The batch is open with done < expected — Undo must stay locked
        // until the file reports back (the v1.1.0 device bug contract).
        assertFalse(undo.canUndoNow)
    }

    @Test
    fun enqueueMove_assignsOneJournalRoundAndDistinctTicketsToAcceptedFiles() {
        val src = tmp.newFolder("journal-ticket-src")
        val dst = tmp.newFolder("journal-ticket-dst")
        val first = File(src, "first.txt").apply { writeText("1") }
        val second = File(src, "second.txt").apply { writeText("2") }
        val third = File(src, "third.txt").apply { writeText("3") }
        val engine = FakeEngine()
        val coordinator = UndoJournalCoordinator(UndoJournalStore(tmp.newFolder("journal-ticket-store")))
        val undo = newTestUndoController(
            MutableStateFlow(SortUiState(candidateFolder = src.path)),
            engine,
            FakeScan(),
            undoJournalCoordinator = coordinator,
        )

        assertTrue(undo.doEnqueue(listOf(first.path, second.path), dst.path))
        assertTrue(undo.doEnqueue(listOf(third.path), dst.path))
        val tickets = engine.journalTickets.map { requireNotNull(it) }
        assertEquals(3, tickets.size)
        assertEquals(1, tickets.map { it.roundId }.toSet().size)
        assertEquals(3, tickets.map { it.entryId }.toSet().size)
    }

    @Test
    fun enqueueMove_invalidDestinationIsRejectedBeforeTheEngine() {
        val src = tmp.newFolder("invalid-src")
        val f = File(src, "a.txt").apply { writeText("x") }
        val state = MutableStateFlow(SortUiState(candidateFolder = src.path))
        val engine = FakeEngine()
        val validator = object : DestinationPathValidator {
            override fun isValidDestination(destination: File): Boolean = false
        }
        val undo = newTestUndoController(state, engine, FakeScan(), validator)

        assertFalse(undo.doEnqueue(listOf(f.path), "/storage/emulated/Bad"))
        assertTrue(engine.enqueued.isEmpty())
        assertEquals(MsgKey.ERR_INVALID_CATEGORY_DESTINATION, state.value.status?.parts?.first()?.msgKey)
        assertFalse(undo.hasOpenBatch)
        assertTrue(f.isFile)
    }

    // ---------------- full round: enqueue → Finished → undo ----------------

    @Test
    fun fullRound_finishedEventBooksTheRoundAndUndoRestoresTheFile() {
        val src = tmp.newFolder("src3"); val dst = tmp.newFolder("dst3")
        val f = File(src, "a.txt"); f.writeText("payload")
        val state = MutableStateFlow(
            SortUiState(candidateFolder = src.path),
        )
        state.value = state.value.copy(files = listOf(SortFile(f.path, f.name, groupForExtension("txt"))))
        val engine = FakeEngine(); val scan = FakeScan()
        val undo = newTestUndoController(state, engine, scan)
        undo.doEnqueue(listOf(f.path), dst.path)
        // The worker (faked here) performs the move, then the engine
        // publishes the real Finished event:
        val moved = File(dst, "a.txt")
        assertTrue(f.renameTo(moved))
        engine.finish(f.path, moved.path)
        awaitUndoTestCondition { state.value.done == 1 && undo.canUndoNow }
        assertTrue(state.value.files.isEmpty())
        // Media refresh is coalesced on IO after the transfer event reaches the controller.
        awaitUndoTestCondition { scan.fingerprintUpdates >= 1 }
        // Undo: the restored file lands back in the source list via
        // FeedRestoreMerger, the move is physically reversed.
        undo.undoLastMove()
        awaitUndoTestCondition { state.value.files.map { it.name } == listOf("a.txt") }
        assertTrue(File(src, "a.txt").isFile)
        assertFalse(moved.exists())
        assertEquals(MsgKey.MSG_UNDONE_BACK_N, state.value.status?.parts?.first()?.msgKey)
    }

    @Test
    fun undoLastMove_emptyStack_reportsNothingToUndo() {
        val state = MutableStateFlow(SortUiState())
        val undo = newTestUndoController(state, FakeEngine(), FakeScan())
        undo.undoLastMove()
        assertEquals(MsgKey.MSG_NOTHING_TO_UNDO, state.value.status?.parts?.first()?.msgKey)
        assertFalse(state.value.canUndo)
    }

    @Test
    fun runUndoBatch_gonePairReportsNoLongerInCategory() {
        val state = MutableStateFlow(SortUiState())
        val undo = newTestUndoController(state, FakeEngine(), FakeScan())
        undo.runUndoBatch(listOf("/nowhere/a.txt" to "/nowhere/dst/a.txt"))
        awaitUndoTestCondition { state.value.status?.parts?.first()?.msgKey == MsgKey.MSG_NOTHING_NO_LONGER_IN_CATEGORY }
        assertFalse(undo.isActive)
    }

    @Test
    fun cancelTransfers_adjustsDroppedAndReports() {
        val state = MutableStateFlow(SortUiState())
        val engine = FakeEngine(); val scan = FakeScan()
        val undo = newTestUndoController(state, engine, scan)
        engine.enqueued.add("x" to "y"); engine.enqueued.add("p" to "q")
        undo.cancelTransfers()
        assertEquals(2, engine.cancelled)
        assertEquals(MsgKey.MSG_CANCELLATION_REQUESTED, state.value.status?.parts?.first()?.msgKey)
        assertFalse(state.value.canUndo)
    }
}
