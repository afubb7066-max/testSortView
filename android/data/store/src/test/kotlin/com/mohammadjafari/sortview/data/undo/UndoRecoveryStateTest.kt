package com.mohammadjafari.sortview.data.undo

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

class UndoRecoveryStateTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun sourceRemovedCopyIsFinalizedOnlyForItsMarkedDestination() {
        val filesDir = tmp.newFolder("store-source-removed")
        val source = File(tmp.newFolder("source-source-removed"), "copy.bin").apply { writeText("payload") }
        val destination = File(tmp.newFolder("destination-source-removed"), "copy.bin").apply {
            writeText("payload")
            setLastModified(source.lastModified())
        }
        val expected = fingerprint(destination)
        val marker = TransferRecoveryMarkerCodec.markerFile(destination, "entry-source-removed")
        marker.writeBytes(marker("round-source-removed", "entry-source-removed", destination))
        val store = UndoJournalStore(filesDir, nowMillis = { 10_000L })
        store.recordPrepared(
            "round-source-removed",
            JournalEntry(
                entryId = "entry-source-removed",
                sourcePath = source.absolutePath,
                destinationPath = destination.absolutePath,
                transferMode = JournalTransferMode.COPY,
                sourceFingerprint = expected,
                recoveryMarkerPath = marker.absolutePath,
            ),
        )
        store.transitionEntry("round-source-removed", "entry-source-removed", JournalEntryState.COPYING)
        store.transitionEntry(
            "round-source-removed",
            "entry-source-removed",
            JournalEntryState.VERIFIED,
            destinationFingerprint = expected,
        )
        assertTrue(source.delete())
        store.transitionEntry("round-source-removed", "entry-source-removed", JournalEntryState.SOURCE_REMOVED)

        val reopened = UndoJournalStore(filesDir, nowMillis = { 10_000L })
        val report = UndoRecovery(reopened).recover()

        assertEquals(JournalEntryState.COMMITTED, reopened.findEntry("round-source-removed", "entry-source-removed")?.state)
        assertTrue(destination.isFile)
        assertFalse(marker.exists())
        assertEquals(1, report.finalizedTransfers)
        assertEquals(1, report.undoBatches.single().moves.size)
    }

    @Test
    fun renamedCheckpointIsFinalizedAfterRestart() {
        val filesDir = tmp.newFolder("store-renamed")
        val source = File(tmp.newFolder("source-renamed"), "move.bin")
        val destination = File(tmp.newFolder("destination-renamed"), "move.bin").apply { writeText("moved") }
        val expected = fingerprint(destination)
        val marker = TransferRecoveryMarkerCodec.markerFile(destination, "entry-renamed")
        marker.writeBytes(marker("round-renamed", "entry-renamed", destination, fileKey(destination)))
        val store = UndoJournalStore(filesDir, nowMillis = { 10_000L })
        store.recordPrepared(
            "round-renamed",
            JournalEntry(
                entryId = "entry-renamed",
                sourcePath = source.absolutePath,
                destinationPath = destination.absolutePath,
                transferMode = JournalTransferMode.RENAME,
                sourceFingerprint = expected,
                recoveryMarkerPath = marker.absolutePath,
            ),
        )
        store.transitionEntry(
            "round-renamed",
            "entry-renamed",
            JournalEntryState.RENAMED,
            destinationFingerprint = expected,
        )

        val reopened = UndoJournalStore(filesDir, nowMillis = { 10_000L })
        val report = UndoRecovery(reopened).recover()

        assertEquals(JournalEntryState.COMMITTED, reopened.findEntry("round-renamed", "entry-renamed")?.state)
        assertFalse(source.exists())
        assertFalse(marker.exists())
        assertEquals(1, report.finalizedTransfers)
        assertEquals(1, report.undoBatches.single().moves.size)
    }

    @Test
    fun failedCopyCleanupRemovesOnlyTheOwnedPartial() {
        val filesDir = tmp.newFolder("store-failed")
        val source = File(tmp.newFolder("source-failed"), "partial.bin").apply { writeText("complete") }
        val destination = File(tmp.newFolder("destination-failed"), "partial.bin").apply { writeText("part") }
        val marker = TransferRecoveryMarkerCodec.markerFile(destination, "entry-failed")
        marker.writeBytes(marker("round-failed", "entry-failed", destination))
        val store = UndoJournalStore(filesDir, nowMillis = { 10_000L })
        store.recordPrepared(
            "round-failed",
            JournalEntry(
                entryId = "entry-failed",
                sourcePath = source.absolutePath,
                destinationPath = destination.absolutePath,
                transferMode = JournalTransferMode.COPY,
                sourceFingerprint = fingerprint(source),
                recoveryMarkerPath = marker.absolutePath,
            ),
        )
        store.transitionEntry("round-failed", "entry-failed", JournalEntryState.COPYING)
        store.transitionEntry(
            "round-failed",
            "entry-failed",
            JournalEntryState.FAILED,
            failureReason = "copy failed",
        )

        val reopened = UndoJournalStore(filesDir, nowMillis = { 10_000L })
        val report = UndoRecovery(reopened).recover()

        assertTrue(source.isFile)
        assertFalse(destination.exists())
        assertFalse(marker.exists())
        assertEquals(JournalEntryState.FAILED, reopened.findEntry("round-failed", "entry-failed")?.state)
        assertEquals(1, report.cleanedPartialFiles)
    }

    @Test
    fun recoveryDeletesOnlyRecordedEmptyCreatedDirectories() {
        val filesDir = tmp.newFolder("store-created-dirs")
        val createdEmpty = File(tmp.root, "created-empty").apply { mkdir() }
        val preExistingEmpty = File(tmp.root, "pre-existing-empty").apply { mkdir() }
        val createdNonEmpty = File(tmp.root, "created-nonempty").apply { mkdir() }
        val keptFile = File(createdNonEmpty, "keep.txt").apply { writeText("keep") }
        val store = UndoJournalStore(filesDir, nowMillis = { 10_000L })
        store.beginRound(
            roundId = "round-created-dirs",
            createdDirs = listOf(createdEmpty.absolutePath, createdNonEmpty.absolutePath),
        )

        val report = UndoRecovery(UndoJournalStore(filesDir, nowMillis = { 10_000L })).recover()

        assertFalse(createdEmpty.exists())
        assertTrue(preExistingEmpty.isDirectory)
        assertTrue(createdNonEmpty.isDirectory)
        assertTrue(keptFile.isFile)
        assertEquals(0, report.unresolvedEntries)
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
