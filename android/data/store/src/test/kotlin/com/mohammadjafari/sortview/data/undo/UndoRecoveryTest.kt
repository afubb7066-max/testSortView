package com.mohammadjafari.sortview.data.undo

import com.mohammadjafari.sortview.core.model.TransferJournalTicket
import com.mohammadjafari.sortview.core.model.TransferRecoveryMarker
import com.mohammadjafari.sortview.core.model.TransferRecoveryMarkerCodec
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.attribute.BasicFileAttributes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UndoRecoveryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun interruptedCopyCleansOnlyTheMarkedPartialAndKeepsTheSource() {
        val filesDir = tmp.newFolder("files-copy")
        val source = File(tmp.newFolder("source-copy"), "photo.jpg").apply { writeText("complete-source") }
        val destination = File(tmp.newFolder("destination-copy"), "photo.jpg").apply { writeText("part") }
        val markerFile = TransferRecoveryMarkerCodec.markerFile(destination, "entry-copy")
        markerFile.writeBytes(marker("round-copy", "entry-copy", destination))
        val store = UndoJournalStore(filesDir, nowMillis = { 10_000L })
        prepareCopy(store, "round-copy", "entry-copy", source, destination, markerFile)
        store.transitionEntry("round-copy", "entry-copy", JournalEntryState.COPYING)

        val reopened = UndoJournalStore(filesDir, nowMillis = { 10_000L })
        val report = UndoRecovery(reopened).recover()

        assertEquals("complete-source", source.readText())
        assertFalse(destination.exists())
        assertFalse(markerFile.exists())
        assertEquals(JournalEntryState.FAILED, requireNotNull(reopened.findEntry("round-copy", "entry-copy")).state)
        assertEquals(1, report.cleanedPartialFiles)
    }

    @Test
    fun unmarkedDestinationIsPreservedEvenWhenTheSourceStillExists() {
        val filesDir = tmp.newFolder("files-unmarked")
        val source = File(tmp.newFolder("source-unmarked"), "a.bin").apply { writeText("source") }
        val destination = File(tmp.newFolder("destination-unmarked"), "a.bin").apply { writeText("foreign") }
        val store = UndoJournalStore(filesDir, nowMillis = { 10_000L })
        prepareCopy(store, "round-unmarked", "entry-unmarked", source, destination, markerFile = null)
        store.transitionEntry("round-unmarked", "entry-unmarked", JournalEntryState.COPYING)

        val report = UndoRecovery(UndoJournalStore(filesDir, nowMillis = { 10_000L })).recover()

        assertTrue(source.isFile)
        assertEquals("foreign", destination.readText())
        assertEquals(1, report.unresolvedEntries)
    }

    @Test
    fun verifiedCopyWithBothFilesFinalizesOnlyWhenTheSourceFingerprintStillMatches() {
        val filesDir = tmp.newFolder("files-verified")
        val source = File(tmp.newFolder("source-verified"), "a.bin").apply { writeText("verified-payload") }
        val destination = File(tmp.newFolder("destination-verified"), "a.bin").apply {
            writeText("verified-payload")
            setLastModified(source.lastModified())
        }
        val sourceFingerprint = fingerprint(source)
        val destinationFingerprint = fingerprint(destination)
        val markerFile = TransferRecoveryMarkerCodec.markerFile(destination, "entry-verified")
        markerFile.writeBytes(marker("round-verified", "entry-verified", destination))
        val store = UndoJournalStore(filesDir, nowMillis = { 10_000L })
        prepareCopy(store, "round-verified", "entry-verified", source, destination, markerFile, sourceFingerprint)
        store.transitionEntry("round-verified", "entry-verified", JournalEntryState.COPYING)
        store.transitionEntry(
            "round-verified",
            "entry-verified",
            JournalEntryState.VERIFIED,
            destinationFingerprint = destinationFingerprint,
        )

        val reopened = UndoJournalStore(filesDir, nowMillis = { 10_000L })
        val report = UndoRecovery(reopened).recover()

        assertFalse(source.exists())
        assertTrue(destination.isFile)
        assertEquals(JournalEntryState.COMMITTED, requireNotNull(reopened.findEntry("round-verified", "entry-verified")).state)
        assertEquals(1, report.finalizedTransfers)
        assertEquals(1, report.undoBatches.single().moves.size)
    }

    @Test
    fun verifiedCopyWithChangedSourceKeepsBothFilesAndDoesNotOfferUndo() {
        val filesDir = tmp.newFolder("files-mutated")
        val source = File(tmp.newFolder("source-mutated"), "a.bin").apply { writeText("before") }
        val destination = File(tmp.newFolder("destination-mutated"), "a.bin").apply {
            writeText("before")
            setLastModified(source.lastModified())
        }
        val sourceFingerprint = fingerprint(source)
        val destinationFingerprint = fingerprint(destination)
        val markerFile = TransferRecoveryMarkerCodec.markerFile(destination, "entry-mutated")
        markerFile.writeBytes(marker("round-mutated", "entry-mutated", destination))
        val store = UndoJournalStore(filesDir, nowMillis = { 10_000L })
        prepareCopy(store, "round-mutated", "entry-mutated", source, destination, markerFile, sourceFingerprint)
        store.transitionEntry("round-mutated", "entry-mutated", JournalEntryState.COPYING)
        store.transitionEntry(
            "round-mutated",
            "entry-mutated",
            JournalEntryState.VERIFIED,
            destinationFingerprint = destinationFingerprint,
        )
        source.writeText("changed-source-with-new-size")

        val reopened = UndoJournalStore(filesDir, nowMillis = { 10_000L })
        val report = UndoRecovery(reopened).recover()

        assertEquals("changed-source-with-new-size", source.readText())
        assertEquals("before", destination.readText())
        assertEquals(JournalEntryState.FAILED, requireNotNull(reopened.findEntry("round-mutated", "entry-mutated")).state)
        assertTrue(report.undoBatches.isEmpty())
    }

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

    @Test
    fun preparedRenameWithUnmarkedDestinationIsNotInferredFromFingerprintAlone() {
        val filesDir = tmp.newFolder("files-rename-unmarked")
        val source = File(tmp.newFolder("source-rename-unmarked"), "a.bin")
        val destination = File(tmp.newFolder("destination-rename-unmarked"), "a.bin").apply { writeText("foreign") }
        val store = UndoJournalStore(filesDir, nowMillis = { 10_000L })
        store.recordPrepared(
            "round-rename-unmarked",
            JournalEntry(
                entryId = "entry-rename-unmarked",
                sourcePath = source.absolutePath,
                destinationPath = destination.absolutePath,
                transferMode = JournalTransferMode.RENAME,
                sourceFingerprint = fingerprint(destination),
                recoveryMarkerPath = TransferRecoveryMarkerCodec
                    .markerFile(destination, "entry-rename-unmarked").absolutePath,
            ),
        )

        val reopened = UndoJournalStore(filesDir, nowMillis = { 10_000L })
        val report = UndoRecovery(reopened).recover()

        assertEquals(
            JournalEntryState.PREPARED,
            requireNotNull(reopened.findEntry("round-rename-unmarked", "entry-rename-unmarked")).state,
        )
        assertEquals("foreign", destination.readText())
        assertTrue(report.undoBatches.isEmpty())
        assertEquals(1, report.unresolvedEntries)
    }

    @Test
    fun interruptedUndoKeepsPartialTargetAndReopensTheCommittedUndoRound() {
        val filesDir = tmp.newFolder("files-undo-partial")
        val source = File(tmp.newFolder("source-undo-partial"), "a.bin").apply { writeText("part") }
        val destination = File(tmp.newFolder("destination-undo-partial"), "a.bin").apply { writeText("complete-payload") }
        val expected = fingerprint(destination)
        val ticket = TransferJournalTicket("round-undo-partial", "entry-undo-partial")
        val store = UndoJournalStore(filesDir, nowMillis = { 10_000L })
        store.recordPrepared(
            ticket.roundId,
            JournalEntry(
                entryId = ticket.entryId,
                sourcePath = source.absolutePath,
                destinationPath = destination.absolutePath,
                transferMode = JournalTransferMode.RENAME,
                sourceFingerprint = expected,
            ),
        )
        store.transitionEntry(
            ticket.roundId,
            ticket.entryId,
            JournalEntryState.RENAMED,
            destinationFingerprint = expected,
        )
        store.transitionEntry(ticket.roundId, ticket.entryId, JournalEntryState.COMMITTED)
        store.prepareUndo(ticket.roundId, ticket.entryId, source.absolutePath)
        val markerFile = TransferRecoveryMarkerCodec.markerFile(source, ticket.entryId)
        markerFile.writeBytes(marker(ticket.roundId, ticket.entryId, source))

        val reopened = UndoJournalStore(filesDir, nowMillis = { 10_000L })
        val report = UndoRecovery(reopened).recover()

        assertEquals("part", source.readText())
        assertEquals("complete-payload", destination.readText())
        assertFalse(markerFile.exists())
        assertEquals(JournalEntryState.COMMITTED, requireNotNull(reopened.findEntry(ticket.roundId, ticket.entryId)).state)
        assertEquals(1, report.undoBatches.single().moves.size)
        assertEquals(0, report.unresolvedEntries)
    }

    @Test
    fun completedUndoTargetWithoutItsOwnershipMarkerIsPreservedAsUnresolved() {
        val filesDir = tmp.newFolder("files-undo-unmarked")
        val source = File(tmp.newFolder("source-undo-unmarked"), "a.bin").apply { writeText("payload") }
        val destination = File(tmp.newFolder("destination-undo-unmarked"), "a.bin")
        val expected = fingerprint(source)
        val ticket = TransferJournalTicket("round-undo-unmarked", "entry-undo-unmarked")
        val store = UndoJournalStore(filesDir, nowMillis = { 10_000L })
        store.recordPrepared(
            ticket.roundId,
            JournalEntry(
                entryId = ticket.entryId,
                sourcePath = source.absolutePath,
                destinationPath = destination.absolutePath,
                transferMode = JournalTransferMode.RENAME,
                sourceFingerprint = expected,
            ),
        )
        store.transitionEntry(ticket.roundId, ticket.entryId, JournalEntryState.RENAMED, expected)
        store.transitionEntry(ticket.roundId, ticket.entryId, JournalEntryState.COMMITTED)
        store.prepareUndo(ticket.roundId, ticket.entryId, source.absolutePath)

        val reopened = UndoJournalStore(filesDir, nowMillis = { 10_000L })
        val report = UndoRecovery(reopened).recover()

        assertEquals("payload", source.readText())
        assertFalse(destination.exists())
        assertEquals(JournalEntryState.UNDOING, requireNotNull(reopened.findEntry(ticket.roundId, ticket.entryId)).state)
        assertTrue(report.undoBatches.isEmpty())
        assertEquals(1, report.unresolvedEntries)
    }

    @Test
    fun committedUndoRemainsAvailableWhenItsDestinationVolumeIsUnavailable() {
        val filesDir = tmp.newFolder("files-committed-offline")
        val source = File(tmp.newFolder("source-committed-offline"), "a.bin")
        val destinationDir = tmp.newFolder("destination-committed-offline")
        val destination = File(destinationDir, "a.bin")
        val ticket = TransferJournalTicket("round-committed-offline", "entry-committed-offline")
        val store = UndoJournalStore(filesDir, nowMillis = { 10_000L })
        val fingerprint = JournalFileFingerprint(7L, 1_000L)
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

        val reopened = UndoJournalStore(filesDir, nowMillis = { 10_000L })
        val report = UndoRecovery(reopened) { directory -> directory != destinationDir }.recover()

        assertEquals(JournalEntryState.COMMITTED, reopened.findEntry(ticket.roundId, ticket.entryId)?.state)
        assertEquals(ticket, report.undoBatches.single().moves.single().journalTicket)
        assertEquals(1, report.unresolvedEntries)
    }

    private fun prepareCopy(
        store: UndoJournalStore,
        roundId: String,
        entryId: String,
        source: File,
        destination: File,
        markerFile: File?,
        sourceFingerprint: JournalFileFingerprint = fingerprint(source),
    ) {
        store.recordPrepared(
            roundId,
            JournalEntry(
                entryId = entryId,
                sourcePath = source.absolutePath,
                destinationPath = File(destination.parentFile, "reserved-name.bin").absolutePath,
                transferMode = JournalTransferMode.UNDECIDED,
            ),
        )
        store.updatePreparedEntry(
            roundId = roundId,
            entryId = entryId,
            transferMode = JournalTransferMode.RENAME,
            destinationPath = destination.absolutePath,
            sourceFingerprint = sourceFingerprint,
            recoveryMarkerPath = markerFile?.absolutePath,
        )
        store.updatePreparedEntry(
            roundId = roundId,
            entryId = entryId,
            transferMode = JournalTransferMode.COPY,
        )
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
