package com.mohammadjafari.sortview.data.undo

import com.mohammadjafari.sortview.core.model.TransferFileFingerprint
import com.mohammadjafari.sortview.core.model.TransferJournalMilestone
import com.mohammadjafari.sortview.core.model.TransferJournalTicket
import com.mohammadjafari.sortview.core.model.TransferJournalUpdate
import com.mohammadjafari.sortview.core.model.TransferRecoveryMarker
import com.mohammadjafari.sortview.core.model.TransferRecoveryMarkerCodec
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UndoRecoveryDeferredCommitTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun preparedRenameWithSourceMissingAndMatchingDestinationBecomesUndoable() {
        val filesDir = tmp.newFolder("files-rename")
        val source = File(tmp.newFolder("source-rename"), "a.bin")
        val destination = File(tmp.newFolder("destination-rename"), "a.bin").apply { writeText("moved") }
        val sourceFingerprint = fingerprint(destination)
        val markerFile = TransferRecoveryMarkerCodec.markerFile(destination, "entry-rename")
        markerFile.writeBytes(marker("round-rename", "entry-rename", destination, movedFileKey = fileKey(destination)))
        val store = UndoJournalStore(filesDir, nowMillis = { 10_000L })
        val entry = JournalEntry(
            entryId = "entry-rename",
            sourcePath = source.absolutePath,
            destinationPath = destination.absolutePath,
            transferMode = JournalTransferMode.RENAME,
            sourceFingerprint = sourceFingerprint,
            recoveryMarkerPath = markerFile.absolutePath,
        )
        store.recordPrepared("round-rename", entry)

        val reopened = UndoJournalStore(filesDir, nowMillis = { 10_000L })
        val report = UndoRecovery(reopened).recover()

        assertEquals(JournalEntryState.COMMITTED, requireNotNull(reopened.findEntry("round-rename", "entry-rename")).state)
        assertEquals(TransferJournalTicket("round-rename", "entry-rename"), report.undoBatches.single().moves.single().journalTicket)
    }

    @Test
    fun deferredCommitKeepsRenameMarkerUntilDurableFlushAndRecoveryCanFinishIt() {
        val filesDir = tmp.newFolder("files-deferred-commit")
        val journal = UndoJournalCoordinator(UndoJournalStore(filesDir, nowMillis = { 10_000L }))
        val roundId = "round-deferred-commit"

        val firstSource = File(tmp.newFolder("deferred-source-first"), "first.bin").apply { writeText("first") }
        val firstDestination = File(tmp.newFolder("deferred-destination-first"), firstSource.name)
        val firstTicket = TransferJournalTicket(roundId, "entry-first")
        val firstMarker = completeRenameInMemory(journal, firstTicket, firstSource, firstDestination)
        assertTrue("the marker must remain the recovery anchor before the commit flush", firstMarker.isFile)
        assertEquals(1, journal.flushPendingCommittedEntries())
        assertFalse("durable COMMITTED state makes the transfer marker redundant", firstMarker.exists())

        val secondSource = File(tmp.newFolder("deferred-source-second"), "second.bin").apply { writeText("second") }
        val secondDestination = File(tmp.newFolder("deferred-destination-second"), secondSource.name)
        val secondTicket = TransferJournalTicket(roundId, "entry-second")
        val secondMarker = completeRenameInMemory(journal, secondTicket, secondSource, secondDestination)
        assertTrue(secondMarker.isFile)

        // Simulate process death before the next idle flush. The durable RENAME_PREPARED
        // checkpoint plus its still-present marker lets startup safely finalize the move.
        val reopened = UndoJournalStore(filesDir, nowMillis = { 10_000L })
        val report = UndoRecovery(reopened).recover()
        assertEquals(JournalEntryState.COMMITTED, reopened.findEntry(roundId, secondTicket.entryId)?.state)
        assertFalse(secondSource.exists())
        assertEquals("second", secondDestination.readText())
        assertFalse(secondMarker.exists())
        assertEquals(1, report.finalizedTransfers)
    }

    @Test
    fun undoIntentIsFinalizedAfterRestoreMovedTheFileBeforeProcessDeath() {
        val filesDir = tmp.newFolder("files-undoing")
        val source = File(tmp.newFolder("source-undoing"), "a.bin").apply { writeText("payload") }
        val destination = File(tmp.newFolder("destination-undoing"), "a.bin")
        val fingerprint = fingerprint(source)
        val store = UndoJournalStore(filesDir, nowMillis = { 10_000L })
        val entry = JournalEntry(
            entryId = "entry-undoing",
            sourcePath = source.absolutePath,
            destinationPath = destination.absolutePath,
            transferMode = JournalTransferMode.RENAME,
            sourceFingerprint = fingerprint,
        )
        store.recordPrepared("round-undoing", entry)
        store.transitionEntry(
            "round-undoing",
            "entry-undoing",
            JournalEntryState.RENAMED,
            destinationFingerprint = fingerprint,
        )
        store.transitionEntry("round-undoing", "entry-undoing", JournalEntryState.COMMITTED)
        store.prepareUndo("round-undoing", "entry-undoing", source.absolutePath)
        val undoMarker = TransferRecoveryMarkerCodec.markerFile(source, "entry-undoing")
        undoMarker.writeBytes(marker("round-undoing", "entry-undoing", source))

        val reopened = UndoJournalStore(filesDir, nowMillis = { 10_000L })
        val report = UndoRecovery(reopened).recover()

        assertEquals(JournalEntryState.UNDONE, requireNotNull(reopened.findEntry("round-undoing", "entry-undoing")).state)
        assertTrue(report.undoBatches.isEmpty())
    }

    private fun completeRenameInMemory(
        journal: UndoJournalCoordinator,
        ticket: TransferJournalTicket,
        source: File,
        destination: File,
    ): File {
        val sourceFingerprint = TransferFileFingerprint(source.length(), source.lastModified())
        val markerFile = TransferRecoveryMarkerCodec.markerFile(destination, ticket.entryId)
        journal.record(
            TransferJournalUpdate(
                ticket = ticket,
                milestone = TransferJournalMilestone.PREPARED,
                sourcePath = source.absolutePath,
                destinationDirectory = requireNotNull(destination.parentFile).absolutePath,
            ),
        )
        Files.createFile(destination.toPath()) // exclusive placeholder reserved by the mover
        val placeholderKey = fileKey(destination)
        val movedFileKey = fileKey(source)
        journal.record(
            TransferJournalUpdate(
                ticket = ticket,
                milestone = TransferJournalMilestone.RENAME_PREPARED,
                sourcePath = source.absolutePath,
                destinationDirectory = requireNotNull(destination.parentFile).absolutePath,
                destinationPath = destination.absolutePath,
                sourceFingerprint = sourceFingerprint,
                recoveryMarkerPath = markerFile.absolutePath,
            ),
        )
        markerFile.writeBytes(
            TransferRecoveryMarkerCodec.encode(
                TransferRecoveryMarker(ticket.roundId, ticket.entryId, placeholderKey, movedFileKey),
            ),
        )
        Files.move(source.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
        val destinationFingerprint = TransferFileFingerprint(destination.length(), destination.lastModified())
        journal.record(
            TransferJournalUpdate(
                ticket = ticket,
                milestone = TransferJournalMilestone.RENAMED,
                sourcePath = source.absolutePath,
                destinationDirectory = requireNotNull(destination.parentFile).absolutePath,
                destinationPath = destination.absolutePath,
                destinationFingerprint = destinationFingerprint,
            ),
        )
        journal.record(
            TransferJournalUpdate(
                ticket = ticket,
                milestone = TransferJournalMilestone.COMMITTED,
                sourcePath = source.absolutePath,
                destinationDirectory = requireNotNull(destination.parentFile).absolutePath,
                destinationPath = destination.absolutePath,
            ),
        )
        return markerFile
    }

    private fun marker(
        roundId: String,
        entryId: String,
        file: File,
        movedFileKey: String? = null,
    ): ByteArray = TransferRecoveryMarkerCodec.encode(
        TransferRecoveryMarker(roundId, entryId, fileKey(file), movedFileKey),
    )

    private fun fileKey(file: File): String = Files
        .readAttributes(file.toPath(), BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        .fileKey()?.toString()?.takeIf(String::isNotBlank)
        ?: error("test filesystem must provide a file key")

    private fun fingerprint(file: File) = JournalFileFingerprint(file.length(), file.lastModified())
}
