package com.mohammadjafari.sortview.data.undo

import com.mohammadjafari.sortview.core.model.TransferFileFingerprint
import com.mohammadjafari.sortview.core.model.TransferJournalMilestone
import com.mohammadjafari.sortview.core.model.TransferJournalPort
import com.mohammadjafari.sortview.core.model.TransferJournalTicket
import com.mohammadjafari.sortview.core.model.TransferJournalUpdate
import com.mohammadjafari.sortview.core.model.TransferRecoveryMarkerCodec
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.attribute.BasicFileAttributes
import java.util.UUID

/** Bridges transfer checkpoints to the append-only durable per-file journal. */
class UndoJournalCoordinator(
    private val store: UndoJournalStore,
) : TransferJournalPort {

    /** Allocate round/ticket identities without disk IO. */
    fun newRoundId(): String = UUID.randomUUID().toString()

    fun newTicket(roundId: String): TransferJournalTicket =
        TransferJournalTicket(roundId, UUID.randomUUID().toString())

    /** Reconcile durable checkpoints after a process restart; callers must dispatch this off Main. */
    fun recoverAfterCrash(): UndoRecoveryReport = UndoRecovery(store).recover()

    /** Apply the platform's mounted/writable-volume check before interpreting missing paths. */
    fun recoverAfterCrash(isStorageDirectoryAvailable: (File) -> Boolean): UndoRecoveryReport =
        UndoRecovery(store, isStorageDirectoryAvailable).recover()

    fun findEntry(ticket: TransferJournalTicket): JournalEntry? =
        store.findEntry(ticket.roundId, ticket.entryId)

    val hasPendingCommittedEntries: Boolean get() = store.hasPendingCommittedEntries

    /** Flush completed transfer checkpoints in one journal append per round, then clean markers. */
    fun flushPendingCommittedEntries(): Int {
        val flushed = store.flushPendingCommits()
        flushed.forEach { (roundId, entry) -> cleanupCommittedRecoveryMarker(roundId, entry) }
        return flushed.size
    }

    override fun deferRecoveryMarkerCleanupUntilCommitFlush(): Boolean = true

    fun prepareUndo(ticket: TransferJournalTicket, targetPath: String): JournalEntry =
        store.prepareUndo(ticket.roundId, ticket.entryId, targetPath)

    fun completeUndo(ticket: TransferJournalTicket): JournalEntry =
        store.completeUndo(ticket.roundId, ticket.entryId)

    /** Complete one in-app Undo and remove its now-empty, journal-owned directories. */
    fun completeUndoAndCleanupCreatedDirectories(ticket: TransferJournalTicket): JournalEntry {
        val entry = store.completeUndo(ticket.roundId, ticket.entryId)
        cleanupCreatedDirectoriesIfUndone(ticket.roundId)
        return entry
    }

    /** Must run on IO; pre-existing and non-empty directories are never removed. */
    fun cleanupCreatedDirectoriesIfUndone(roundId: String): Int =
        UndoCreatedDirectoryCleanup.cleanup(store.findRound(roundId))

    fun revertUndo(ticket: TransferJournalTicket): JournalEntry =
        store.revertUndo(ticket.roundId, ticket.entryId)

    /** Stop offering Undo after the destination was removed outside the app. */
    fun markUnavailable(ticket: TransferJournalTicket): JournalEntry =
        store.transitionEntry(ticket.roundId, ticket.entryId, JournalEntryState.UNDONE)

    /** PREPARED records for one enqueue batch share a single durable append. */
    override fun recordBatch(updates: List<TransferJournalUpdate>) {
        require(updates.all { it.milestone == TransferJournalMilestone.PREPARED }) {
            "recordBatch accepts PREPARED entries only"
        }
        updates.groupBy { it.ticket.roundId }.forEach { (roundId, batch) ->
            store.recordPreparedBatch(roundId, batch.map(::preparedEntry))
        }
    }

    override fun recordCreatedDirectory(roundId: String, path: String) {
        store.recordCreatedDir(roundId, path)
    }

    override fun record(update: TransferJournalUpdate) {
        when (update.milestone) {
            TransferJournalMilestone.PREPARED -> recordBatch(listOf(update))
            TransferJournalMilestone.DESTINATION_RESERVED -> recordDestination(update)
            TransferJournalMilestone.RENAME_PREPARED -> recordRenamePrepared(update)
            TransferJournalMilestone.COPYING -> recordCopyStarted(update)
            TransferJournalMilestone.VERIFIED -> store.transitionEntry(
                update.ticket.roundId,
                update.ticket.entryId,
                JournalEntryState.VERIFIED,
                destinationFingerprint = update.destinationFingerprint.toJournalFingerprint(),
            )
            TransferJournalMilestone.SOURCE_REMOVED -> store.transitionEntryInMemory(
                update.ticket.roundId,
                update.ticket.entryId,
                JournalEntryState.SOURCE_REMOVED,
            )
            TransferJournalMilestone.RENAMED -> recordRenamed(update)
            TransferJournalMilestone.COMMITTED -> store.markCommittedInMemory(
                update.ticket.roundId,
                update.ticket.entryId,
            )
            TransferJournalMilestone.FAILED -> recordFailed(update)
        }
    }

    private fun preparedEntry(update: TransferJournalUpdate): JournalEntry {
        val destinationDir = requireNotNull(update.destinationDirectory) {
            "PREPARED requires destinationDirectory"
        }
        val source = File(update.sourcePath)
        return JournalEntry(
            entryId = update.ticket.entryId,
            sourcePath = update.sourcePath,
            destinationPath = File(destinationDir, source.name).absolutePath,
            transferMode = JournalTransferMode.UNDECIDED,
        )
    }

    private fun recordDestination(update: TransferJournalUpdate) {
        store.updatePreparedEntryInMemory(
            roundId = update.ticket.roundId,
            entryId = update.ticket.entryId,
            destinationPath = requireNotNull(update.destinationPath) { "destination reservation requires a path" },
            sourceFingerprint = update.sourceFingerprint.toJournalFingerprint(),
        )
    }

    /** Durable immediately before hardlink/rename can remove the source. */
    private fun recordRenamePrepared(update: TransferJournalUpdate) {
        val sourceFingerprint = requireNotNull(update.sourceFingerprint) {
            "RENAME_PREPARED requires a source fingerprint"
        }
        store.updatePreparedEntry(
            roundId = update.ticket.roundId,
            entryId = update.ticket.entryId,
            transferMode = JournalTransferMode.RENAME,
            destinationPath = requireNotNull(update.destinationPath) { "RENAME_PREPARED requires destinationPath" },
            sourceFingerprint = sourceFingerprint.toJournalFingerprint(),
            recoveryMarkerPath = update.recoveryMarkerPath,
        )
    }

    private fun recordCopyStarted(update: TransferJournalUpdate) {
        store.updatePreparedEntryInMemory(
            update.ticket.roundId,
            update.ticket.entryId,
            transferMode = JournalTransferMode.COPY,
        )
        store.transitionEntryInMemory(
            update.ticket.roundId,
            update.ticket.entryId,
            JournalEntryState.COPYING,
        )
    }

    private fun recordRenamed(update: TransferJournalUpdate) {
        store.updatePreparedEntryInMemory(
            roundId = update.ticket.roundId,
            entryId = update.ticket.entryId,
            transferMode = JournalTransferMode.RENAME,
            destinationPath = requireNotNull(update.destinationPath) { "RENAMED requires destinationPath" },
            destinationFingerprint = update.destinationFingerprint.toJournalFingerprint(),
        )
        store.transitionEntryInMemory(
            update.ticket.roundId,
            update.ticket.entryId,
            JournalEntryState.RENAMED,
        )
    }

    private fun recordFailed(update: TransferJournalUpdate) {
        val entry = store.findEntry(update.ticket.roundId, update.ticket.entryId) ?: return
        if (entry.canTransitionTo(JournalEntryState.FAILED)) {
            store.transitionEntryInMemory(
                update.ticket.roundId,
                update.ticket.entryId,
                JournalEntryState.FAILED,
                failureReason = update.failureReason ?: "Transfer failed",
            )
        }
    }

    /** Remove only the marker whose inode identity matches the now-durable committed destination. */
    private fun cleanupCommittedRecoveryMarker(roundId: String, entry: JournalEntry) {
        val markerFile = entry.recoveryMarkerPath?.let(::File) ?: return
        val destination = File(entry.destinationPath)
        val expectedMarker = TransferRecoveryMarkerCodec.markerFile(destination, entry.entryId).absolutePath
        if (markerFile.absolutePath != expectedMarker) return
        try {
            if (!Files.isRegularFile(markerFile.toPath(), LinkOption.NOFOLLOW_LINKS) ||
                markerFile.length() > MAX_MARKER_BYTES
            ) return
            val marker = TransferRecoveryMarkerCodec.decode(markerFile.readBytes()) ?: return
            if (marker.roundId != roundId || marker.entryId != entry.entryId) return
            val destinationKey = fileKey(destination) ?: return
            val stillOwned = when (entry.transferMode) {
                JournalTransferMode.COPY -> marker.fileKey == destinationKey
                JournalTransferMode.RENAME -> marker.movedFileKey == destinationKey
                JournalTransferMode.UNDECIDED -> false
            }
            if (stillOwned) Files.deleteIfExists(markerFile.toPath())
        } catch (_: Exception) {
            // A stale sidecar is harmless; preserving it is safer than deleting an unowned file.
        }
    }

    private fun fileKey(file: File): String? = try {
        Files.readAttributes(file.toPath(), BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
            .fileKey()?.toString()?.takeIf(String::isNotBlank)
    } catch (_: Exception) {
        null
    }

    private fun TransferFileFingerprint?.toJournalFingerprint(): JournalFileFingerprint? =
        this?.let { JournalFileFingerprint(size = it.size, mtime = it.mtime) }

    companion object {
        private const val MAX_MARKER_BYTES = 16 * 1024L
    }
}
