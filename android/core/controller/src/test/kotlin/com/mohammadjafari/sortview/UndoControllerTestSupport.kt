package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.core.controller.ScanPort
import com.mohammadjafari.sortview.core.controller.TransferPort
import com.mohammadjafari.sortview.core.controller.UndoController
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.model.StatusMessage
import com.mohammadjafari.sortview.core.model.TransferJournalTicket
import com.mohammadjafari.sortview.data.undo.JournalEntry
import com.mohammadjafari.sortview.data.undo.JournalEntryState
import com.mohammadjafari.sortview.data.undo.JournalFileFingerprint
import com.mohammadjafari.sortview.data.undo.JournalTransferMode
import com.mohammadjafari.sortview.data.undo.UndoJournalCoordinator
import com.mohammadjafari.sortview.data.undo.UndoJournalStore
import com.mohammadjafari.sortview.fs.DestinationPathValidator
import com.mohammadjafari.sortview.fs.TransferEvent
import com.mohammadjafari.sortview.fs.TransferFailureKind
import com.mohammadjafari.sortview.media.groupForExtension
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertTrue

/** Shared fakes and setup used by the split UndoController JVM regression suites. */
internal class FakeEngine : TransferPort {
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
        val count = enqueued.size
        enqueued.clear()
        cancelled = count
        return count
    }

    override fun isIdle(): Boolean = true

    fun finish(src: String, newPath: String, journalTicket: TransferJournalTicket? = null) {
        assertTrue(bus.tryEmit(TransferEvent.Finished(src, newPath, journalTicket)))
    }

    fun fail(src: String, message: String, kind: TransferFailureKind) {
        assertTrue(bus.tryEmit(TransferEvent.Error(src, message, kind)))
    }
}

internal class FakeScan : ScanPort {
    var fingerprintUpdates = 0
    override var statusAfterRescan: StatusMessage? = null
    override fun scanFolder() = Unit
    override fun openFolderWithCache(path: String) = Unit
    override fun updateFolderFingerprint() { fingerprintUpdates++ }
    override fun fileToSortFile(file: File): SortFile {
        val suffix = com.mohammadjafari.sortview.fs.Paths.splitName(file.name).second
        return SortFile(file.absolutePath, file.name, groupForExtension(suffix.drop(1)))
    }
}

internal fun recordCommittedMove(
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

internal fun newTestUndoController(
    state: MutableStateFlow<SortUiState>,
    engine: FakeEngine,
    scan: FakeScan,
    destinationValidator: DestinationPathValidator? = null,
    undoJournalCoordinator: UndoJournalCoordinator? = null,
    scanMediaPaths: (List<String>) -> Unit = {},
): UndoController = UndoController(
    scope = CoroutineScope(Dispatchers.Unconfined + Job()),
    state = state,
    transfer = engine,
    scan = scan,
    scanMediaPaths = scanMediaPaths,
    startTransferService = {},
    mainDispatcher = Dispatchers.Unconfined,
    destinationValidator = destinationValidator
        ?: com.mohammadjafari.sortview.fs.AbsoluteDestinationPathValidator,
    undoJournalCoordinator = undoJournalCoordinator,
).also { it.attach() }

internal fun awaitUndoTestCondition(timeoutMs: Long = 5_000, condition: () -> Boolean) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (!condition()) {
        if (System.currentTimeMillis() > deadline) throw AssertionError("condition not met in time")
        Thread.sleep(20)
    }
}
