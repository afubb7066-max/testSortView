package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.core.controller.ScanPort
import com.mohammadjafari.sortview.core.controller.TransferPort
import com.mohammadjafari.sortview.core.controller.UndoController
import com.mohammadjafari.sortview.core.model.MsgKey
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.model.StatusMessage
import com.mohammadjafari.sortview.core.model.TransferJournalTicket
import com.mohammadjafari.sortview.core.model.TransferRecoveryMarkerCodec
import com.mohammadjafari.sortview.data.UndoBatch
import com.mohammadjafari.sortview.data.UndoMove
import com.mohammadjafari.sortview.data.undo.JournalEntry
import com.mohammadjafari.sortview.data.undo.JournalEntryState
import com.mohammadjafari.sortview.data.undo.JournalFileFingerprint
import com.mohammadjafari.sortview.data.undo.JournalTransferMode
import com.mohammadjafari.sortview.data.undo.UndoJournalCoordinator
import com.mohammadjafari.sortview.data.undo.UndoJournalStore
import com.mohammadjafari.sortview.fs.AbsoluteDestinationPathValidator
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.fs.TransferEvent
import com.mohammadjafari.sortview.media.groupForExtension
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UndoControllerRecoveryEdgeTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private class Engine : TransferPort {
        override val events: Flow<TransferEvent> = emptyFlow()
        override fun enqueue(src: String, dst: String) = true
        override fun cancelAll() = 0
        override fun isIdle() = true
    }

    private class Scan : ScanPort {
        override var statusAfterRescan: StatusMessage? = null
        override fun scanFolder() = Unit
        override fun openFolderWithCache(path: String) = Unit
        override fun updateFolderFingerprint() = Unit
        override fun fileToSortFile(file: File): SortFile {
            val extension = Paths.splitName(file.name).second.removePrefix(".")
            return SortFile(file.absolutePath, file.name, groupForExtension(extension))
        }
    }

    private fun controller(
        state: MutableStateFlow<SortUiState>,
        journal: UndoJournalCoordinator,
    ) = UndoController(
        scope = CoroutineScope(Dispatchers.Unconfined + Job()),
        state = state,
        transfer = Engine(),
        scan = Scan(),
        scanMediaPaths = { },
        startTransferService = { },
        mainDispatcher = Dispatchers.Unconfined,
        destinationValidator = AbsoluteDestinationPathValidator,
        undoJournalCoordinator = journal,
    ).also { it.attach() }

    private fun recordCommitted(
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

    private fun await(timeoutMs: Long = 5_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertTrue("condition not met before timeout", condition())
    }

    @Test
    fun journaledUndoUsesUniqueNameWhenTheOriginalSourcePathWasReused() {
        val sourceDir = tmp.newFolder("source-collision")
        val destinationDir = tmp.newFolder("destination-collision")
        val source = File(sourceDir, "restore.txt").apply { writeText("new occupant") }
        val destination = File(destinationDir, source.name).apply { writeText("moved payload") }
        val target = File(sourceDir, "restore (1).txt")
        val ticket = TransferJournalTicket("round-collision", "entry-collision")
        val store = UndoJournalStore(tmp.newFolder("store-collision"))
        val journal = UndoJournalCoordinator(store)
        recordCommitted(store, ticket, source, destination)
        val state = MutableStateFlow(SortUiState(candidateFolder = sourceDir.absolutePath))

        controller(state, journal).runUndoBatch(
            UndoBatch(listOf(UndoMove(source.absolutePath, destination.absolutePath, ticket))),
        )
        await { !state.value.busy && state.value.status?.parts?.firstOrNull()?.msgKey == MsgKey.MSG_UNDONE_BACK_N }

        assertEquals("new occupant", source.readText())
        assertEquals("moved payload", target.readText())
        assertFalse(destination.exists())
        assertEquals(JournalEntryState.UNDONE, journal.findEntry(ticket)?.state)
        assertFalse(TransferRecoveryMarkerCodec.markerFile(target, ticket.entryId).exists())
    }

    @Test
    fun missingJournaledDestinationReportsItAndRetiresTheStaleUndoEntry() {
        val sourceDir = tmp.newFolder("source-missing")
        val destinationDir = tmp.newFolder("destination-missing")
        val source = File(sourceDir, "gone.txt")
        val destination = File(destinationDir, source.name).apply { writeText("payload") }
        val ticket = TransferJournalTicket("round-missing", "entry-missing")
        val store = UndoJournalStore(tmp.newFolder("store-missing"))
        val journal = UndoJournalCoordinator(store)
        recordCommitted(store, ticket, source, destination)
        assertTrue(destination.delete())
        val state = MutableStateFlow(SortUiState(candidateFolder = sourceDir.absolutePath))

        controller(state, journal).runUndoBatch(
            UndoBatch(listOf(UndoMove(source.absolutePath, destination.absolutePath, ticket))),
        )
        await {
            !state.value.busy &&
                state.value.status?.parts?.firstOrNull()?.msgKey == MsgKey.MSG_NOTHING_NO_LONGER_IN_CATEGORY
        }

        assertFalse(source.exists())
        assertEquals(JournalEntryState.UNDONE, journal.findEntry(ticket)?.state)
    }
}
