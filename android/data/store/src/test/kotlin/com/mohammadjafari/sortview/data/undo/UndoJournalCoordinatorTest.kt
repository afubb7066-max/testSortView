package com.mohammadjafari.sortview.data.undo

import com.mohammadjafari.sortview.core.model.TransferFileFingerprint
import com.mohammadjafari.sortview.core.model.TransferJournalMilestone
import com.mohammadjafari.sortview.core.model.TransferJournalTicket
import com.mohammadjafari.sortview.core.model.TransferJournalUpdate
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UndoJournalCoordinatorTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `two thousand file round batches prepared records and stays within time and byte budgets`() {
        val filesDir = tmp.newFolder("performance-files")
        val store = UndoJournalStore(filesDir, nowMillis = { 1_000L })
        val coordinator = UndoJournalCoordinator(store)
        val roundId = "performance-round"
        val count = 2_000
        val destinationDirectory = "/destination"
        val prepared = (0 until count).map { index ->
            val ticket = TransferJournalTicket(roundId, "entry-$index")
            val sourcePath = "/source/file-$index.bin"
            update(ticket, TransferJournalMilestone.PREPARED, sourcePath, destinationDirectory)
        }

        val started = System.nanoTime()
        coordinator.recordBatch(prepared)
        val preparedStats = store.ioStats()
        assertEquals("all PREPARED entries share one synced append", 1L, preparedStats.appendWrites)

        val fingerprint = TransferFileFingerprint(size = 128L, mtime = 1_000L)
        (0 until count).forEach { index ->
            val ticket = prepared[index].ticket
            val sourcePath = prepared[index].sourcePath
            val destinationPath = File(destinationDirectory, File(sourcePath).name).absolutePath
            coordinator.record(
                update(
                    ticket,
                    TransferJournalMilestone.RENAME_PREPARED,
                    sourcePath,
                    destinationDirectory,
                    destinationPath,
                    sourceFingerprint = fingerprint,
                ),
            )
            // RENAMED and COMMITTED remain in memory until the idle-time batch flush.
            coordinator.record(
                update(
                    ticket,
                    TransferJournalMilestone.RENAMED,
                    sourcePath,
                    destinationDirectory,
                    destinationPath,
                    destinationFingerprint = fingerprint,
                ),
            )
            coordinator.record(
                update(
                    ticket,
                    TransferJournalMilestone.COMMITTED,
                    sourcePath,
                    destinationDirectory,
                    destinationPath,
                ),
            )
        }
        assertEquals("only the safety-critical pre-move checkpoints are durable per file", 1L + count, store.ioStats().appendWrites)
        assertTrue(coordinator.hasPendingCommittedEntries)
        assertEquals(count, coordinator.flushPendingCommittedEntries())
        val elapsedMillis = (System.nanoTime() - started) / 1_000_000L
        val stats = store.ioStats()

        assertTrue("2,000-file journal round took ${elapsedMillis}ms (limit: 5,000ms)", elapsedMillis < 5_000L)
        assertTrue("journal wrote ${stats.totalBytes} bytes (limit: 20,000,000)", stats.totalBytes < 20_000_000L)
        assertEquals("one PREPARED append, one pre-move checkpoint per file, and one batch COMMITTED append", 2L + count, stats.appendWrites)
        assertFalse(coordinator.hasPendingCommittedEntries)
        assertEquals(count, store.findRound(roundId)!!.entries.size)
        assertTrue(store.findRound(roundId)!!.entries.all { it.state == JournalEntryState.COMMITTED })
        val reopened = UndoJournalStore(filesDir, nowMillis = { 1_000L })
        assertTrue(reopened.findRound(roundId)!!.entries.all { it.state == JournalEntryState.COMMITTED })
    }

    @Test
    fun checkpointsPersistPreparedCopyRenameAndCommitPaths() {
        val store = UndoJournalStore(tmp.newFolder("files"), nowMillis = { 1_000L })
        val coordinator = UndoJournalCoordinator(store)
        val destinationDir = File(tmp.root, "destination").absolutePath
        val sourcePath = File(tmp.root, "source/photo.jpg").absolutePath
        val ticket = TransferJournalTicket("round", "copy")
        val sourceFingerprint = TransferFileFingerprint(size = 64L, mtime = 200L)
        val destinationFingerprint = TransferFileFingerprint(size = 64L, mtime = 300L)
        val destination = File(destinationDir, "photo (1).jpg").absolutePath

        coordinator.record(
            update(ticket, TransferJournalMilestone.PREPARED, sourcePath, destinationDir),
        )
        assertEquals(1L, store.ioStats().appendWrites)
        val prepared = store.findRound("round")!!.entries.single()
        assertEquals(JournalEntryState.PREPARED, prepared.state)
        assertEquals(JournalTransferMode.UNDECIDED, prepared.transferMode)

        coordinator.record(
            update(
                ticket,
                TransferJournalMilestone.DESTINATION_RESERVED,
                sourcePath,
                destinationDir,
                destination,
                sourceFingerprint = sourceFingerprint,
            ),
        )
        assertEquals("destination reservation stays in memory", 1L, store.ioStats().appendWrites)
        coordinator.record(
            update(
                ticket,
                TransferJournalMilestone.RENAME_PREPARED,
                sourcePath,
                destinationDir,
                destination,
                sourceFingerprint = sourceFingerprint,
            ),
        )
        val renamePrepared = store.findRound("round")!!.entries.single()
        assertEquals(JournalEntryState.PREPARED, renamePrepared.state)
        assertEquals(JournalTransferMode.RENAME, renamePrepared.transferMode)
        assertEquals(sourceFingerprint.toJournalFingerprint(), renamePrepared.sourceFingerprint)
        assertEquals("RENAME_PREPARED is the durable pre-move checkpoint", 2L, store.ioStats().appendWrites)

        // If both no-copy attempts fail, the same write-ahead entry safely switches to COPY.
        coordinator.record(
            update(ticket, TransferJournalMilestone.COPYING, sourcePath, destinationDir, destination),
        )
        assertEquals(JournalTransferMode.COPY, store.findRound("round")!!.entries.single().transferMode)
        assertEquals("COPYING is an in-memory milestone", 2L, store.ioStats().appendWrites)
        coordinator.record(
            update(
                ticket,
                TransferJournalMilestone.VERIFIED,
                sourcePath,
                destinationDir,
                destination,
                destinationFingerprint = destinationFingerprint,
            ),
        )
        assertEquals("VERIFIED is durably synced before source removal", 3L, store.ioStats().appendWrites)
        coordinator.record(
            update(ticket, TransferJournalMilestone.SOURCE_REMOVED, sourcePath, destinationDir, destination),
        )
        assertEquals("SOURCE_REMOVED stays in memory", 3L, store.ioStats().appendWrites)
        coordinator.record(
            update(ticket, TransferJournalMilestone.COMMITTED, sourcePath, destinationDir, destination),
        )
        assertEquals("COMMITTED stays in memory until the transfer queue is idle", 3L, store.ioStats().appendWrites)
        assertTrue(coordinator.hasPendingCommittedEntries)
        assertEquals(1, coordinator.flushPendingCommittedEntries())
        assertEquals("the batch COMMITTED checkpoint is durable before Undo is offered", 4L, store.ioStats().appendWrites)
        val copy = store.findRound("round")!!.entries.single()
        assertEquals(JournalEntryState.COMMITTED, copy.state)
        assertEquals(JournalTransferMode.COPY, copy.transferMode)
        assertEquals(destinationFingerprint.toJournalFingerprint(), copy.destinationFingerprint)

        val renameTicket = TransferJournalTicket("round", "rename")
        coordinator.record(
            update(renameTicket, TransferJournalMilestone.PREPARED, sourcePath, destinationDir),
        )
        coordinator.record(
            update(
                renameTicket,
                TransferJournalMilestone.DESTINATION_RESERVED,
                sourcePath,
                destinationDir,
                destination,
                sourceFingerprint = sourceFingerprint,
            ),
        )
        coordinator.record(
            update(
                renameTicket,
                TransferJournalMilestone.RENAME_PREPARED,
                sourcePath,
                destinationDir,
                destination,
                sourceFingerprint = sourceFingerprint,
            ),
        )
        coordinator.record(
            update(
                renameTicket,
                TransferJournalMilestone.RENAMED,
                sourcePath,
                destinationDir,
                destination,
                destinationFingerprint = destinationFingerprint,
            ),
        )
        coordinator.record(
            update(renameTicket, TransferJournalMilestone.COMMITTED, sourcePath, destinationDir, destination),
        )

        val entries = store.findRound("round")!!.entries
        val rename = entries.first { it.entryId == "rename" }
        assertEquals(JournalEntryState.COMMITTED, rename.state)
        assertEquals(JournalTransferMode.RENAME, rename.transferMode)
        assertEquals(destinationFingerprint.toJournalFingerprint(), rename.destinationFingerprint)
        assertNotNull(rename.sourceFingerprint)

        val failedTicket = TransferJournalTicket("round", "failed")
        coordinator.record(
            update(failedTicket, TransferJournalMilestone.PREPARED, sourcePath, destinationDir),
        )
        val writesBeforeFailedMilestone = store.ioStats().appendWrites
        coordinator.record(
            update(
                failedTicket,
                TransferJournalMilestone.FAILED,
                sourcePath,
                destinationDir,
                failureReason = "source missing",
            ),
        )
        assertEquals("FAILED is non-destructive and stays in memory", writesBeforeFailedMilestone, store.ioStats().appendWrites)
        val failed = store.findRound("round")!!.entries.first { it.entryId == "failed" }
        assertEquals(JournalEntryState.FAILED, failed.state)
        assertEquals("source missing", failed.failureReason)
    }

    @Test
    fun cancellationDuringCopyRetainsTheDurablePreMoveCheckpointForRecovery() {
        val filesDir = tmp.newFolder("cancel-recovery-files")
        val store = UndoJournalStore(filesDir, nowMillis = { 1_000L })
        val coordinator = UndoJournalCoordinator(store)
        val ticket = TransferJournalTicket("cancel-recovery-round", "cancel-recovery-entry")
        val sourcePath = "/source/photo.jpg"
        val destinationDir = "/destination"
        val destinationPath = "/destination/photo (1).jpg"
        val fingerprint = TransferFileFingerprint(size = 64L, mtime = 200L)

        coordinator.record(update(ticket, TransferJournalMilestone.PREPARED, sourcePath, destinationDir))
        coordinator.record(
            update(
                ticket,
                TransferJournalMilestone.DESTINATION_RESERVED,
                sourcePath,
                destinationDir,
                destinationPath,
                sourceFingerprint = fingerprint,
            ),
        )
        coordinator.record(
            update(
                ticket,
                TransferJournalMilestone.RENAME_PREPARED,
                sourcePath,
                destinationDir,
                destinationPath,
                sourceFingerprint = fingerprint,
            ),
        )
        coordinator.record(
            update(ticket, TransferJournalMilestone.COPYING, sourcePath, destinationDir, destinationPath),
        )
        coordinator.record(
            update(
                ticket,
                TransferJournalMilestone.FAILED,
                sourcePath,
                destinationDir,
                destinationPath,
                failureReason = "Cancelled",
            ),
        )

        val inMemory = store.findEntry(ticket.roundId, ticket.entryId)!!
        assertEquals(JournalEntryState.FAILED, inMemory.state)
        assertEquals(JournalTransferMode.COPY, inMemory.transferMode)
        val recovered = UndoJournalStore(filesDir, nowMillis = { 1_000L })
            .findEntry(ticket.roundId, ticket.entryId)!!
        assertEquals(JournalEntryState.PREPARED, recovered.state)
        assertEquals(JournalTransferMode.RENAME, recovered.transferMode)
        assertEquals(destinationPath, recovered.destinationPath)
        assertEquals(fingerprint.toJournalFingerprint(), recovered.sourceFingerprint)
    }

    private fun update(
        ticket: TransferJournalTicket,
        milestone: TransferJournalMilestone,
        sourcePath: String,
        destinationDirectory: String,
        destinationPath: String? = null,
        sourceFingerprint: TransferFileFingerprint? = null,
        destinationFingerprint: TransferFileFingerprint? = null,
        failureReason: String? = null,
    ) = TransferJournalUpdate(
        ticket = ticket,
        milestone = milestone,
        sourcePath = sourcePath,
        destinationDirectory = destinationDirectory,
        destinationPath = destinationPath,
        sourceFingerprint = sourceFingerprint,
        destinationFingerprint = destinationFingerprint,
        failureReason = failureReason,
    )

    private fun TransferFileFingerprint.toJournalFingerprint() =
        JournalFileFingerprint(size = size, mtime = mtime)
}
