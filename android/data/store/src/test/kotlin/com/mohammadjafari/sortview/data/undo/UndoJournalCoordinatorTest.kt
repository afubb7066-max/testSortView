package com.mohammadjafari.sortview.data.undo

import com.mohammadjafari.sortview.core.model.TransferFileFingerprint
import com.mohammadjafari.sortview.core.model.TransferJournalMilestone
import com.mohammadjafari.sortview.core.model.TransferJournalTicket
import com.mohammadjafari.sortview.core.model.TransferJournalUpdate
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UndoJournalCoordinatorTest {

    @get:Rule
    val tmp = TemporaryFolder()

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

        // If both no-copy attempts fail, the same write-ahead entry safely switches to COPY.
        coordinator.record(
            update(ticket, TransferJournalMilestone.COPYING, sourcePath, destinationDir, destination),
        )
        assertEquals(JournalTransferMode.COPY, store.findRound("round")!!.entries.single().transferMode)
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
        coordinator.record(
            update(ticket, TransferJournalMilestone.SOURCE_REMOVED, sourcePath, destinationDir, destination),
        )
        coordinator.record(
            update(ticket, TransferJournalMilestone.COMMITTED, sourcePath, destinationDir, destination),
        )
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
        coordinator.record(
            update(
                failedTicket,
                TransferJournalMilestone.FAILED,
                sourcePath,
                destinationDir,
                failureReason = "source missing",
            ),
        )
        val failed = store.findRound("round")!!.entries.first { it.entryId == "failed" }
        assertEquals(JournalEntryState.FAILED, failed.state)
        assertEquals("source missing", failed.failureReason)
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
