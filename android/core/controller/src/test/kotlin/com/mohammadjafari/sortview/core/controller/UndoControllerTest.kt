package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.core.model.MsgKey

import com.mohammadjafari.sortview.fs.DestinationPathValidator
import com.mohammadjafari.sortview.fs.TransferEvent
import com.mohammadjafari.sortview.fs.TransferFailureKind
import com.mohammadjafari.sortview.media.groupForExtension
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.model.StatusMessage
import com.mohammadjafari.sortview.core.model.TransferJournalTicket
import com.mohammadjafari.sortview.core.model.TransferRecoveryMarkerCodec
import com.mohammadjafari.sortview.core.controller.ScanPort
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

    /** Records enqueues; [finish] emits the real engine outcome event. */
    private class FakeEngine : TransferPort {
        override val events: Flow<TransferEvent> = MutableSharedFlow(extraBufferCapacity = 8)
        private val bus = events as MutableSharedFlow<TransferEvent>
        val enqueued = mutableListOf<Pair<String, String>>()
        val journalTickets = mutableListOf<TransferJournalTicket?>()
        var cancelled = 0
        override fun enqueue(src: String, dst: String): Boolean {
            enqueued.add(src to dst)
            return true
        }
        override fun enqueue(src: String, dst: String, journalTicket: TransferJournalTicket?): Boolean {
            journalTickets += journalTicket
            return enqueue(src, dst)
        }
        override fun cancelAll(): Int {
            val n = enqueued.size
            enqueued.clear()
            cancelled = n
            return n
        }
        override fun isIdle(): Boolean = true
        fun finish(src: String, newPath: String) {
            assertTrue(bus.tryEmit(TransferEvent.Finished(src, newPath)))
        }
        fun fail(src: String, message: String, kind: TransferFailureKind) {
            assertTrue(bus.tryEmit(TransferEvent.Error(src, message, kind)))
        }
    }

    /** Records the scan-side calls the pipeline makes. */
    private class FakeScan : ScanPort {
        var fingerprintUpdates = 0
        override var statusAfterRescan: StatusMessage? = null
        override fun scanFolder() {}
        override fun openFolderWithCache(path: String) {}
        override fun updateFolderFingerprint() {
            fingerprintUpdates++
        }
        override fun fileToSortFile(file: File): SortFile {
            val suffix = com.mohammadjafari.sortview.fs.Paths.splitName(file.name).second
            return SortFile(file.absolutePath, file.name, groupForExtension(suffix.drop(1)))
        }
    }

    private fun recordCommittedMove(
        store: UndoJournalStore,
        ticket: TransferJournalTicket,
        source: File,
        destination: File,
    ) {
        val fingerprint = JournalFileFingerprint(destination.length(), destination.lastModified())
        store.recordPrepared(
            ticket.roundId,
            JournalEntry(
                entryId = ticket.entryId,
                sourcePath = source.absolutePath,
                destinationPath = destination.absolutePath,
                transferMode = JournalTransferMode.RENAME,
                sourceFingerprint = fingerprint,
            ),
        )
        store.transitionEntry(
            ticket.roundId,
            ticket.entryId,
            JournalEntryState.RENAMED,
            destinationFingerprint = fingerprint,
        )
        store.transitionEntry(ticket.roundId, ticket.entryId, JournalEntryState.COMMITTED)
    }

    private fun controller(
        state: MutableStateFlow<SortUiState>,
        engine: FakeEngine,
        scan: FakeScan,
        destinationValidator: DestinationPathValidator? = null,
        undoJournalCoordinator: UndoJournalCoordinator? = null,
    ): UndoController = UndoController(
        scope = CoroutineScope(Dispatchers.Unconfined + Job()),
        state = state,
        transfer = engine,
        scan = scan,
        scanMediaPaths = { },
        startTransferService = { },
        mainDispatcher = Dispatchers.Unconfined,
        destinationValidator = destinationValidator
            ?: com.mohammadjafari.sortview.fs.AbsoluteDestinationPathValidator,
        undoJournalCoordinator = undoJournalCoordinator,
    ).also { it.attach() }

    private fun await(timeoutMs: Long = 5_000, cond: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!cond()) {
            if (System.currentTimeMillis() > deadline) throw AssertionError("condition not met in time")
            Thread.sleep(20)
        }
    }

    // ---------------- enqueue ----------------

    @Test
    fun enqueueMove_skipsSameFolderPairsAndSealsTheEmptyBatch() {
        val src = tmp.newFolder("src")
        val f = File(src, "a.txt"); f.writeText("x")
        val state = MutableStateFlow(SortUiState(candidateFolder = src.path))
        val engine = FakeEngine(); val scan = FakeScan()
        val undo = controller(state, engine, scan)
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
        val undo = controller(state, engine, scan)
        undo.doEnqueue(listOf(f.path), dst.path)
        assertEquals(listOf(f.path to dst.path), engine.enqueued)
        assertEquals(MsgKey.MSG_QUEUED_N, state.value.status?.parts?.first()?.msgKey)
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
        val undo = controller(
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
    fun journalWriteFailureUsesASeparateClearStatusMessage() {
        val src = tmp.newFolder("journal-error-src")
        val dst = tmp.newFolder("journal-error-dst")
        val file = File(src, "keep.bin").apply { writeText("kept") }
        val state = MutableStateFlow(SortUiState(candidateFolder = src.path))
        val engine = FakeEngine()
        val undo = controller(state, engine, FakeScan())
        assertTrue(undo.doEnqueue(listOf(file.path), dst.path))

        engine.fail(
            file.path,
            "Undo journal could not be saved; transfer stopped before changing the source file",
            TransferFailureKind.JOURNAL_WRITE,
        )

        assertTrue(file.isFile)
        assertFalse(File(dst, file.name).exists())
        assertEquals(MsgKey.MSG_UNDO_JOURNAL_WRITE_FAILED, state.value.status?.parts?.first()?.msgKey)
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
        val undo = controller(state, engine, FakeScan(), validator)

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
        val undo = controller(state, engine, scan)
        undo.doEnqueue(listOf(f.path), dst.path)
        // The worker (faked here) performs the move, then the engine
        // publishes the real Finished event:
        val moved = File(dst, "a.txt")
        assertTrue(f.renameTo(moved))
        engine.finish(f.path, moved.path)
        await { state.value.done == 1 && undo.canUndoNow }
        assertTrue(state.value.files.isEmpty())
        assertTrue(scan.fingerprintUpdates >= 1)
        // Undo: the restored file lands back in the source list via
        // FeedRestoreMerger, the move is physically reversed.
        undo.undoLastMove()
        await { state.value.files.map { it.name } == listOf("a.txt") }
        assertTrue(File(src, "a.txt").isFile)
        assertFalse(moved.exists())
        assertEquals(MsgKey.MSG_UNDONE_BACK_N, state.value.status?.parts?.first()?.msgKey)
    }

    @Test
    fun undoLastMove_emptyStack_reportsNothingToUndo() {
        val state = MutableStateFlow(SortUiState())
        val undo = controller(state, FakeEngine(), FakeScan())
        undo.undoLastMove()
        assertEquals(MsgKey.MSG_NOTHING_TO_UNDO, state.value.status?.parts?.first()?.msgKey)
        assertFalse(state.value.canUndo)
    }

    @Test
    fun runUndoBatch_gonePairReportsNoLongerInCategory() {
        val state = MutableStateFlow(SortUiState())
        val undo = controller(state, FakeEngine(), FakeScan())
        undo.runUndoBatch(listOf("/nowhere/a.txt" to "/nowhere/dst/a.txt"))
        await { state.value.status?.parts?.first()?.msgKey == MsgKey.MSG_NOTHING_NO_LONGER_IN_CATEGORY }
        assertFalse(undo.isActive)
    }

    @Test
    fun journaledUndoRestoresTheFileAndClearsItsOwnershipMarker() {
        val sourceDir = tmp.newFolder("journaled-undo-source")
        val destinationDir = tmp.newFolder("journaled-undo-destination")
        val source = File(sourceDir, "restore.txt")
        val destination = File(destinationDir, source.name).apply { writeText("payload") }
        val ticket = TransferJournalTicket("round-journaled-undo", "entry-journaled-undo")
        val store = UndoJournalStore(tmp.newFolder("journaled-undo-store"))
        val coordinator = UndoJournalCoordinator(store)
        recordCommittedMove(store, ticket, source, destination)
        val state = MutableStateFlow(SortUiState(candidateFolder = sourceDir.absolutePath))
        val undo = controller(state, FakeEngine(), FakeScan(), undoJournalCoordinator = coordinator)

        undo.runUndoBatch(UndoBatch(listOf(UndoMove(source.absolutePath, destination.absolutePath, ticket))))
        await { !undo.isActive && state.value.status?.parts?.firstOrNull()?.msgKey == MsgKey.MSG_UNDONE_BACK_N }

        assertEquals("payload", source.readText())
        assertFalse(destination.exists())
        assertEquals(JournalEntryState.UNDONE, coordinator.findEntry(ticket)?.state)
        assertFalse(TransferRecoveryMarkerCodec.markerFile(source, ticket.entryId).exists())
    }

    @Test
    fun journaledUndoRefusesAChangedDestinationAndKeepsTheRoundRetryable() {
        val sourceDir = tmp.newFolder("journaled-undo-mutated-source")
        val destinationDir = tmp.newFolder("journaled-undo-mutated-destination")
        val source = File(sourceDir, "changed.txt")
        val destination = File(destinationDir, source.name).apply { writeText("edited after transfer") }
        val ticket = TransferJournalTicket("round-journaled-undo-mutated", "entry-journaled-undo-mutated")
        val store = UndoJournalStore(tmp.newFolder("journaled-undo-mutated-store"))
        val coordinator = UndoJournalCoordinator(store)
        val originalFingerprint = JournalFileFingerprint(size = 7L, mtime = destination.lastModified())
        store.recordPrepared(
            ticket.roundId,
            JournalEntry(
                entryId = ticket.entryId,
                sourcePath = source.absolutePath,
                destinationPath = destination.absolutePath,
                transferMode = JournalTransferMode.RENAME,
                sourceFingerprint = originalFingerprint,
            ),
        )
        store.transitionEntry(
            ticket.roundId,
            ticket.entryId,
            JournalEntryState.RENAMED,
            destinationFingerprint = originalFingerprint,
        )
        store.transitionEntry(ticket.roundId, ticket.entryId, JournalEntryState.COMMITTED)
        val state = MutableStateFlow(SortUiState(candidateFolder = sourceDir.absolutePath))
        val undo = controller(state, FakeEngine(), FakeScan(), undoJournalCoordinator = coordinator)

        undo.runUndoBatch(UndoBatch(listOf(UndoMove(source.absolutePath, destination.absolutePath, ticket))))
        await { !undo.isActive && state.value.status?.parts?.firstOrNull()?.msgKey == MsgKey.MSG_UNDO_NOT_SAFE }

        assertFalse(source.exists())
        assertEquals("edited after transfer", destination.readText())
        assertEquals(JournalEntryState.COMMITTED, coordinator.findEntry(ticket)?.state)
        assertTrue(undo.canUndoNow)
    }

    @Test
    fun journaledUndoKeepsItsEntryWhenTheDestinationVolumeIsUnavailable() {
        val sourceDir = tmp.newFolder("journaled-undo-offline-source")
        val destinationDir = tmp.newFolder("journaled-undo-offline-destination")
        val source = File(sourceDir, "offline.txt")
        val destination = File(destinationDir, source.name).apply { writeText("payload") }
        val ticket = TransferJournalTicket("round-journaled-undo-offline", "entry-journaled-undo-offline")
        val store = UndoJournalStore(tmp.newFolder("journaled-undo-offline-store"))
        val coordinator = UndoJournalCoordinator(store)
        recordCommittedMove(store, ticket, source, destination)
        assertTrue(destination.delete())
        val unavailableVolume = object : DestinationPathValidator {
            override fun isValidDestination(destination: File): Boolean = false
        }
        val state = MutableStateFlow(SortUiState(candidateFolder = sourceDir.absolutePath))
        val undo = controller(
            state,
            FakeEngine(),
            FakeScan(),
            destinationValidator = unavailableVolume,
            undoJournalCoordinator = coordinator,
        )

        undo.runUndoBatch(UndoBatch(listOf(UndoMove(source.absolutePath, destination.absolutePath, ticket))))
        await { !undo.isActive && state.value.status?.parts?.firstOrNull()?.msgKey == MsgKey.MSG_UNDO_NOT_SAFE }

        assertEquals(JournalEntryState.COMMITTED, coordinator.findEntry(ticket)?.state)
        assertTrue(undo.canUndoNow)
        assertFalse(source.exists())
    }

    // ---------------- cancel ----------------

    @Test
    fun cancelTransfers_adjustsDroppedAndReports() {
        val state = MutableStateFlow(SortUiState())
        val engine = FakeEngine(); val scan = FakeScan()
        val undo = controller(state, engine, scan)
        engine.enqueued.add("x" to "y"); engine.enqueued.add("p" to "q")
        undo.cancelTransfers()
        assertEquals(2, engine.cancelled)
        assertEquals(MsgKey.MSG_CANCELLATION_REQUESTED, state.value.status?.parts?.first()?.msgKey)
        assertFalse(state.value.canUndo)
    }
}
