package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.core.controller.ScanPort
import com.mohammadjafari.sortview.core.controller.TransferPort
import com.mohammadjafari.sortview.core.controller.UndoController
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.model.StatusMessage
import com.mohammadjafari.sortview.core.model.TransferJournalTicket
import com.mohammadjafari.sortview.data.UndoBatch
import com.mohammadjafari.sortview.data.UndoMove
import com.mohammadjafari.sortview.data.undo.JournalEntry
import com.mohammadjafari.sortview.data.undo.JournalEntryState
import com.mohammadjafari.sortview.data.undo.JournalFileFingerprint
import com.mohammadjafari.sortview.data.undo.JournalTransferMode
import com.mohammadjafari.sortview.data.undo.UndoJournalCoordinator
import com.mohammadjafari.sortview.data.undo.UndoJournalStore
import com.mohammadjafari.sortview.fs.AbsoluteDestinationPathValidator
import com.mohammadjafari.sortview.fs.TransferEvent
import com.mohammadjafari.sortview.media.groupForExtension
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UndoCreatedDirectoriesTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private class IdleTransfer : TransferPort {
        override val events: Flow<TransferEvent> = emptyFlow()
        override fun enqueue(src: String, dst: String) = false
        override fun cancelAll() = 0
        override fun isIdle() = true
    }

    private class NoOpScan : ScanPort {
        override var statusAfterRescan: StatusMessage? = null
        override fun scanFolder() = Unit
        override fun openFolderWithCache(path: String) = Unit
        override fun updateFolderFingerprint() = Unit
        override fun fileToSortFile(file: File) = SortFile(
            file.absolutePath,
            file.name,
            groupForExtension(file.extension),
        )
    }

    @Test
    fun undoRemovesRecordedEmptyDateFoldersAndPreservesPreexistingEmptyFolder() = runBlocking {
        val sourceDir = tmp.newFolder("sources")
        val category = tmp.newFolder("category")
        val createdYear = File(category, "2024").apply { mkdir() }
        val createdMonth = File(createdYear, "03").apply { mkdir() }
        val preExisting = File(category, "already-here").apply { mkdir() }
        val firstSource = File(sourceDir, "photo.jpg")
        val secondSource = File(sourceDir, "clip.mp4")
        val firstDestination = File(createdMonth, firstSource.name).apply { writeText("photo") }
        val secondDestination = File(preExisting, secondSource.name).apply { writeText("clip") }
        val roundId = "created-date-directories"
        val firstTicket = TransferJournalTicket(roundId, "photo-entry")
        val secondTicket = TransferJournalTicket(roundId, "clip-entry")
        val store = UndoJournalStore(tmp.newFolder("journal"))
        val entries = listOf(
            entry(firstTicket, firstSource, firstDestination),
            entry(secondTicket, secondSource, secondDestination),
        )
        store.recordPreparedBatch(roundId, entries)
        listOf(firstTicket to firstDestination, secondTicket to secondDestination).forEach { (ticket, file) ->
            store.transitionEntry(
                roundId,
                ticket.entryId,
                JournalEntryState.RENAMED,
                destinationFingerprint = fingerprint(file),
            )
            store.transitionEntry(roundId, ticket.entryId, JournalEntryState.COMMITTED)
        }
        val journal = UndoJournalCoordinator(store)
        journal.recordCreatedDirectory(roundId, createdYear.absolutePath)
        journal.recordCreatedDirectory(roundId, createdMonth.absolutePath)

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val state = kotlinx.coroutines.flow.MutableStateFlow(SortUiState(candidateFolder = sourceDir.absolutePath))
        val controller = UndoController(
            scope = scope,
            state = state,
            transfer = IdleTransfer(),
            scan = NoOpScan(),
            scanMediaPaths = { },
            startTransferService = { },
            mainDispatcher = Dispatchers.Unconfined,
            destinationValidator = AbsoluteDestinationPathValidator,
            undoJournalCoordinator = UndoJournalCoordinator(store),
        )
        try {
            controller.runUndoBatch(
                UndoBatch(
                    listOf(
                        UndoMove(firstSource.absolutePath, firstDestination.absolutePath, firstTicket),
                        UndoMove(secondSource.absolutePath, secondDestination.absolutePath, secondTicket),
                    ),
                ),
            )
            withTimeout(5_000) {
                while (controller.isActive) delay(10)
            }

            assertEquals("photo", firstSource.readText())
            assertEquals("clip", secondSource.readText())
            assertFalse(createdMonth.exists())
            assertFalse(createdYear.exists())
            assertTrue(preExisting.isDirectory)
            assertEquals(JournalEntryState.UNDONE, store.findEntry(roundId, firstTicket.entryId)?.state)
            assertEquals(JournalEntryState.UNDONE, store.findEntry(roundId, secondTicket.entryId)?.state)
        } finally {
            scope.cancel()
        }
    }

    private fun entry(ticket: TransferJournalTicket, source: File, destination: File): JournalEntry =
        JournalEntry(
            entryId = ticket.entryId,
            sourcePath = source.absolutePath,
            destinationPath = destination.absolutePath,
            transferMode = JournalTransferMode.RENAME,
            sourceFingerprint = fingerprint(destination),
        )

    private fun fingerprint(file: File) = JournalFileFingerprint(file.length(), file.lastModified())
}
