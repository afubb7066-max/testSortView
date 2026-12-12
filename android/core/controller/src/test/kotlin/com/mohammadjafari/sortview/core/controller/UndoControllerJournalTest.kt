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

class UndoControllerJournalTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun failedTransferClearsInFlightVisibilityAndKeepsItsSourceInTheGridState() {
        val sourceDir = tmp.newFolder("failed-grid-source")
        val destinationDir = tmp.newFolder("failed-grid-destination")
        val file = File(sourceDir, "return-to-grid.jpg").apply { writeText("keep me") }
        val sortFile = SortFile(file.absolutePath, file.name, groupForExtension("jpg"))
        val state = MutableStateFlow(
            SortUiState(candidateFolder = sourceDir.absolutePath, files = listOf(sortFile)),
        )
        val engine = FakeEngine()
        val undo = newTestUndoController(state, engine, FakeScan())

        assertTrue(undo.doEnqueue(listOf(file.absolutePath), destinationDir.absolutePath))
        state.value = state.value.copy(movingPaths = setOf(file.absolutePath))
        engine.fail(file.absolutePath, "simulated transfer failure", TransferFailureKind.GENERAL)

        awaitUndoTestCondition { file.absolutePath in state.value.errorPaths && file.absolutePath !in state.value.pendingTransferPaths }
        assertFalse(file.absolutePath in state.value.movingPaths)
        assertEquals("the failed source remains available for the grid to show again", listOf(sortFile), state.value.files)
        assertEquals("keep me", file.readText())
    }

    @Test
    fun journalWriteFailureUsesASeparateClearStatusMessage() {
        val src = tmp.newFolder("journal-error-src")
        val dst = tmp.newFolder("journal-error-dst")
        val file = File(src, "keep.bin").apply { writeText("kept") }
        val state = MutableStateFlow(SortUiState(candidateFolder = src.path))
        val engine = FakeEngine()
        val undo = newTestUndoController(state, engine, FakeScan())
        assertTrue(undo.doEnqueue(listOf(file.path), dst.path))

        engine.fail(
            file.path,
            "Undo journal could not be saved; transfer stopped before changing the source file",
            TransferFailureKind.JOURNAL_WRITE,
        )

        assertTrue(file.isFile)
        assertFalse(File(dst, file.name).exists())
        assertEquals(MsgKey.MSG_UNDO_JOURNAL_WRITE_FAILED, state.value.status?.parts?.first()?.msgKey)
        assertEquals(emptySet<String>(), state.value.pendingTransferPaths)
    }

    @Test
    fun undoProgressRemainsVisibleUntilFilesystemReconciliationFinishes() {
        val sourceDir = tmp.newFolder("undo-progress-source")
        val destinationDir = tmp.newFolder("undo-progress-destination")
        val source = File(sourceDir, "restore.txt")
        val destination = File(destinationDir, source.name).apply { writeText("payload") }
        val state = MutableStateFlow(SortUiState(candidateFolder = sourceDir.absolutePath))
        val mediaRefreshStarted = CountDownLatch(1)
        val finishMediaRefresh = CountDownLatch(1)
        val undo = newTestUndoController(
            state,
            FakeEngine(),
            FakeScan(),
            scanMediaPaths = {
                mediaRefreshStarted.countDown()
                if (!finishMediaRefresh.await(5, TimeUnit.SECONDS)) {
                    throw AssertionError("media refresh was not released")
                }
            },
        )

        undo.runUndoBatch(listOf(source.absolutePath to destination.absolutePath))
        assertTrue(mediaRefreshStarted.await(5, TimeUnit.SECONDS))
        assertTrue(state.value.undoActive)
        assertEquals(MsgKey.MSG_UNDOING_LAST_MOVE, state.value.status?.parts?.first()?.msgKey)

        finishMediaRefresh.countDown()
        awaitUndoTestCondition { !state.value.undoActive }
        assertTrue(source.isFile)
        assertFalse(destination.exists())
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
        val undo = newTestUndoController(state, FakeEngine(), FakeScan(), undoJournalCoordinator = coordinator)

        undo.runUndoBatch(UndoBatch(listOf(UndoMove(source.absolutePath, destination.absolutePath, ticket))))
        awaitUndoTestCondition { !undo.isActive && state.value.status?.parts?.firstOrNull()?.msgKey == MsgKey.MSG_UNDONE_BACK_N }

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
        val undo = newTestUndoController(state, FakeEngine(), FakeScan(), undoJournalCoordinator = coordinator)

        undo.runUndoBatch(UndoBatch(listOf(UndoMove(source.absolutePath, destination.absolutePath, ticket))))
        awaitUndoTestCondition { !undo.isActive && state.value.status?.parts?.firstOrNull()?.msgKey == MsgKey.MSG_UNDO_NOT_SAFE }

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
        val undo = newTestUndoController(
            state,
            FakeEngine(),
            FakeScan(),
            destinationValidator = unavailableVolume,
            undoJournalCoordinator = coordinator,
        )

        undo.runUndoBatch(UndoBatch(listOf(UndoMove(source.absolutePath, destination.absolutePath, ticket))))
        awaitUndoTestCondition { !undo.isActive && state.value.status?.parts?.firstOrNull()?.msgKey == MsgKey.MSG_UNDO_NOT_SAFE }

        assertEquals(JournalEntryState.COMMITTED, coordinator.findEntry(ticket)?.state)
        assertTrue(undo.canUndoNow)
        assertFalse(source.exists())
    }
}
