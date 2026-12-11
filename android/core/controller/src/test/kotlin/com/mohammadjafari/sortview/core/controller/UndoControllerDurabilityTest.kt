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

class UndoControllerDurabilityTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun failedCommitFlushDoesNotSealOrExposeAnUndoRound() {
        val sourceDir = tmp.newFolder("journal-flush-failure-source")
        val destinationDir = tmp.newFolder("journal-flush-failure-destination")
        val source = File(sourceDir, "keep.bin").apply { writeText("payload") }
        val destination = File(destinationDir, source.name)
        val journalFiles = tmp.newFolder("journal-flush-failure-store")
        val journalStore = UndoJournalStore(journalFiles)
        val journal = UndoJournalCoordinator(journalStore)
        val engine = FakeEngine()
        val state = MutableStateFlow(SortUiState(candidateFolder = sourceDir.absolutePath))
        val undo = newTestUndoController(state, engine, FakeScan(), undoJournalCoordinator = journal)

        assertTrue(undo.doEnqueue(listOf(source.absolutePath), destinationDir.absolutePath))
        val ticket = requireNotNull(engine.journalTickets.single())
        val fingerprint = TransferFileFingerprint(source.length(), source.lastModified())
        journal.record(
            TransferJournalUpdate(
                ticket = ticket,
                milestone = TransferJournalMilestone.PREPARED,
                sourcePath = source.absolutePath,
                destinationDirectory = destinationDir.absolutePath,
            ),
        )
        journal.record(
            TransferJournalUpdate(
                ticket = ticket,
                milestone = TransferJournalMilestone.RENAME_PREPARED,
                sourcePath = source.absolutePath,
                destinationDirectory = destinationDir.absolutePath,
                destinationPath = destination.absolutePath,
                sourceFingerprint = fingerprint,
            ),
        )
        journal.record(
            TransferJournalUpdate(
                ticket = ticket,
                milestone = TransferJournalMilestone.RENAMED,
                sourcePath = source.absolutePath,
                destinationDirectory = destinationDir.absolutePath,
                destinationPath = destination.absolutePath,
                destinationFingerprint = fingerprint,
            ),
        )
        journal.record(
            TransferJournalUpdate(
                ticket = ticket,
                milestone = TransferJournalMilestone.COMMITTED,
                sourcePath = source.absolutePath,
                destinationDirectory = destinationDir.absolutePath,
                destinationPath = destination.absolutePath,
            ),
        )

        // Replace the append log with a directory so the idle-time COMMITTED append fails after
        // the required RENAME_PREPARED checkpoint has already been synced.
        val logFile = File(journalFiles, UndoJournalStore.LOG_FILE_NAME)
        assertTrue(logFile.delete())
        assertTrue(logFile.mkdir())
        engine.finish(source.absolutePath, destination.absolutePath, ticket)

        awaitUndoTestCondition { state.value.status?.parts?.firstOrNull()?.msgKey == MsgKey.MSG_UNDO_JOURNAL_WRITE_FAILED }
        assertTrue("failed durable commits must keep the round open", undo.hasOpenBatch)
        assertFalse("a round without a durable COMMITTED batch must not be Undo-visible", undo.canUndoNow)
        assertFalse(state.value.canUndo)
        assertTrue(journal.hasPendingCommittedEntries)
        assertTrue("the transfer source remains available for recovery", source.isFile)
    }

    @Test
    fun a110FileTransferBatchCanBeFullyUndoneAndKeepsEveryJournalEntryHealthy() = runBlocking {
        val sourceDir = tmp.newFolder("regression-110-source")
        val destinationDir = tmp.newFolder("regression-110-destination")
        val files = (0 until 110).map { index ->
            File(sourceDir, "file-%03d.bin".format(index)).apply { writeText("payload-$index") }
        }
        val initialFiles = files.map { file ->
            SortFile(file.absolutePath, file.name, groupForExtension("bin"))
        }
        val journalStore = UndoJournalStore(tmp.newFolder("regression-110-journal"))
        val journal = UndoJournalCoordinator(journalStore)
        val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val hub = TransferCoordinator(scope = engineScope, journalPort = journal)
        val controllerDispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val controllerScope = CoroutineScope(SupervisorJob() + controllerDispatcher)
        val state = MutableStateFlow(
            SortUiState(candidateFolder = sourceDir.absolutePath, files = initialFiles),
        )
        val scan = FakeScan()
        val undo = UndoController(
            scope = controllerScope,
            state = state,
            transfer = TransferEnginePort(hub.engine),
            scan = scan,
            scanMediaPaths = {},
            startTransferService = {},
            mainDispatcher = controllerDispatcher,
            hub = hub,
            undoJournalCoordinator = journal,
        ).also { it.attach() }

        try {
            withContext(controllerDispatcher) {
                assertTrue(undo.doEnqueue(files.map { it.absolutePath }, destinationDir.absolutePath))
            }
            awaitUndoTestCondition(30_000) { state.value.done == files.size && state.value.canUndo && !state.value.busy }
            assertTrue(files.all { !it.exists() })
            files.forEachIndexed { index, source ->
                assertEquals("payload-$index", File(destinationDir, source.name).readText())
            }
            val committedRound = journalStore.snapshot().single()
            assertEquals(files.size, committedRound.entries.size)
            assertTrue(committedRound.entries.all { it.state == JournalEntryState.COMMITTED })

            withContext(controllerDispatcher) { undo.undoLastMove() }
            awaitUndoTestCondition(30_000) {
                !state.value.undoActive && state.value.files.size == files.size &&
                    state.value.status?.parts?.firstOrNull()?.msgKey == MsgKey.MSG_UNDONE_BACK_N
            }
            files.forEachIndexed { index, source ->
                assertEquals("payload-$index", source.readText())
            }
            assertTrue("destination should be empty after the full Undo", destinationDir.listFiles().orEmpty().isEmpty())
            val undoneRound = journalStore.findRound(committedRound.roundId)!!
            assertEquals(files.size, undoneRound.entries.size)
            assertTrue(undoneRound.entries.all { it.state == JournalEntryState.UNDONE })
        } finally {
            controllerScope.cancel()
            engineScope.cancel()
            controllerDispatcher.close()
        }
    }

    // ---------------- cancel ----------------
}
