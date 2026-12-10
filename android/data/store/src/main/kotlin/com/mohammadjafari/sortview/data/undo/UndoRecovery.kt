package com.mohammadjafari.sortview.data.undo

import com.mohammadjafari.sortview.core.model.TransferJournalTicket
import com.mohammadjafari.sortview.core.model.TransferRecoveryMarker
import com.mohammadjafari.sortview.core.model.TransferRecoveryMarkerCodec
import com.mohammadjafari.sortview.data.UndoBatch
import com.mohammadjafari.sortview.data.UndoMove
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.attribute.BasicFileAttributes

/** Summary returned to startup wiring after crash reconciliation. */
data class UndoRecoveryReport(
    val undoBatches: List<UndoBatch>,
    val finalizedTransfers: Int,
    val cleanedPartialFiles: Int,
    val unresolvedEntries: Int,
)

/**
 * Reconciles durable journal checkpoints after a process restart. Filesystem work is synchronous;
 * call [recover] on Dispatchers.IO. Ambiguous files are always preserved, never guessed away.
 */
class UndoRecovery(
    private val store: UndoJournalStore,
    private val isStorageDirectoryAvailable: (File) -> Boolean = { directory ->
        try {
            Files.isDirectory(directory.toPath(), LinkOption.NOFOLLOW_LINKS) &&
                !Files.isSymbolicLink(directory.toPath()) &&
                Files.isReadable(directory.toPath()) && Files.isWritable(directory.toPath())
        } catch (_: Exception) {
            false
        }
    },
) {
    private var finalizedTransfers = 0
    private var cleanedPartialFiles = 0
    private var unresolvedEntries = 0

    fun recover(): UndoRecoveryReport {
        store.snapshot().forEach { round ->
            round.entries.forEach { entry ->
                try {
                    recoverEntry(round.roundId, entry)
                } catch (_: Exception) {
                    unresolvedEntries++
                }
            }
            cleanupCreatedDirsIfUndone(round.roundId)
        }
        val undoBatches = store.snapshot().mapNotNull { round ->
            val moves = round.entries
                .filter { it.state == JournalEntryState.COMMITTED }
                .map { entry ->
                    UndoMove(
                        sourcePath = entry.sourcePath,
                        destinationPath = entry.destinationPath,
                        journalTicket = TransferJournalTicket(round.roundId, entry.entryId),
                    )
                }
            if (moves.isEmpty()) null else UndoBatch(moves)
        }
        return UndoRecoveryReport(
            undoBatches = undoBatches,
            finalizedTransfers = finalizedTransfers,
            cleanedPartialFiles = cleanedPartialFiles,
            unresolvedEntries = unresolvedEntries,
        )
    }

    private fun recoverEntry(roundId: String, entry: JournalEntry) {
        val source = File(entry.sourcePath)
        val destination = File(entry.destinationPath)
        val sourceParent = source.absoluteFile.parentFile
        val destinationParent = destination.absoluteFile.parentFile
        if (entry.state != JournalEntryState.UNDONE &&
            (sourceParent == null || destinationParent == null ||
                !isStorageDirectoryAvailable(sourceParent) || !isStorageDirectoryAvailable(destinationParent))
        ) {
            unresolvedEntries++
            return
        }
        when (entry.state) {
            JournalEntryState.PREPARED,
            JournalEntryState.COPYING -> recoverBeforeVerified(roundId, entry, source, destination)
            JournalEntryState.VERIFIED -> recoverVerified(roundId, entry, source, destination)
            JournalEntryState.SOURCE_REMOVED,
            JournalEntryState.RENAMED -> finalizeMovedEntry(roundId, entry, source, destination)
            JournalEntryState.COMMITTED -> recoverCommitted(roundId, entry, destination)
            JournalEntryState.UNDOING -> recoverUndo(roundId, entry, destination)
            JournalEntryState.UNDONE -> {
                removeMarker(entry, roundId)
                entry.undoDestinationPath?.let { targetPath ->
                    val target = File(targetPath)
                    removeUndoMarker(target, roundId, entry.entryId, fileKey(target))
                }
            }
            JournalEntryState.FAILED -> {
                if (sourceFingerprintMatches(entry, source) && removeOwnedPartial(entry, roundId, destination)) {
                    cleanedPartialFiles++
                }
                removeMarker(entry, roundId)
            }
        }
    }

    private fun recoverBeforeVerified(
        roundId: String,
        entry: JournalEntry,
        source: File,
        destination: File,
    ) {
        val sourcePresent = isRegularFile(source)
        val destinationPresent = isRegularFile(destination)
        if (!sourcePresent && !existsNoFollow(source) && entry.transferMode == JournalTransferMode.RENAME &&
            sourceFingerprintMatchesDestination(entry, destination) &&
            isOwnedRenameDestination(entry, roundId, destination)
        ) {
            finalizeRename(roundId, entry, destination)
            return
        }
        if (sourcePresent) {
            val sourceUnchanged = sourceFingerprintMatches(entry, source)
            if (sourceUnchanged && destinationPresent && removeOwnedPartial(entry, roundId, destination)) {
                cleanedPartialFiles++
            } else if (destinationPresent) {
                unresolvedEntries++
            }
            failInterruptedTransfer(roundId, entry)
            return
        }
        // A COPY must have a durable VERIFIED checkpoint before source removal. Without it,
        // a missing source or an unverified destination is ambiguous and must remain untouched.
        unresolvedEntries++
    }

    private fun recoverVerified(
        roundId: String,
        entry: JournalEntry,
        source: File,
        destination: File,
    ) {
        if (!destinationFingerprintMatches(entry, destination) || !isOwnedPartial(entry, roundId, destination)) {
            if (isRegularFile(source)) failInterruptedTransfer(roundId, entry)
            else unresolvedEntries++
            return
        }
        if (isRegularFile(source)) {
            if (!sourceFingerprintMatches(entry, source)) {
                failInterruptedTransfer(roundId, entry)
                return
            }
            Files.delete(source.toPath())
        }
        store.transitionEntry(roundId, entry.entryId, JournalEntryState.SOURCE_REMOVED)
        store.transitionEntry(roundId, entry.entryId, JournalEntryState.COMMITTED)
        removeMarker(entry, roundId)
        finalizedTransfers++
    }

    private fun finalizeMovedEntry(
        roundId: String,
        entry: JournalEntry,
        source: File,
        destination: File,
    ) {
        if (existsNoFollow(source) || !destinationFingerprintMatches(entry, destination) ||
            !isOwnedRecoveryDestination(entry, roundId, destination)
        ) {
            unresolvedEntries++
            return
        }
        store.transitionEntry(roundId, entry.entryId, JournalEntryState.COMMITTED)
        removeMarker(entry, roundId)
        finalizedTransfers++
    }

    private fun finalizeRename(roundId: String, entry: JournalEntry, destination: File) {
        val fingerprint = fingerprint(destination) ?: run {
            unresolvedEntries++
            return
        }
        store.transitionEntry(
            roundId,
            entry.entryId,
            JournalEntryState.RENAMED,
            destinationFingerprint = fingerprint,
        )
        store.transitionEntry(roundId, entry.entryId, JournalEntryState.COMMITTED)
        removeMarker(entry, roundId)
        finalizedTransfers++
    }

    private fun recoverCommitted(
        roundId: String,
        entry: JournalEntry,
        destination: File,
    ) {
        removeMarker(entry, roundId)
        if (isRegularFile(destination)) return
        if (existsNoFollow(destination)) {
            unresolvedEntries++
            return
        }
        // The previous process may have finished Undo just before it died. If not, this item
        // disappeared and can no longer be restored; stop offering a stale Undo action.
        store.transitionEntry(roundId, entry.entryId, JournalEntryState.UNDONE)
    }

    private fun recoverUndo(
        roundId: String,
        entry: JournalEntry,
        destination: File,
    ) {
        val undoTarget = entry.undoDestinationPath?.let(::File)
        if (undoTarget == null) {
            unresolvedEntries++
            return
        }
        val targetMatches = destinationFingerprintMatches(entry, undoTarget)
        val originalMatches = destinationFingerprintMatches(entry, destination)
        val targetExists = existsNoFollow(undoTarget)
        val originalExists = existsNoFollow(destination)
        val targetOwned = isOwnedUndoTarget(undoTarget, roundId, entry.entryId)
        when {
            targetMatches && !originalExists && targetOwned -> {
                store.completeUndo(roundId, entry.entryId)
                removeUndoMarker(undoTarget, roundId, entry.entryId, fileKey(undoTarget))
                cleanupCreatedDirsIfUndone(roundId)
            }
            targetMatches && originalMatches && targetOwned -> {
                Files.delete(destination.toPath())
                store.completeUndo(roundId, entry.entryId)
                removeUndoMarker(undoTarget, roundId, entry.entryId, fileKey(undoTarget))
                cleanupCreatedDirsIfUndone(roundId)
            }
            !targetMatches && originalMatches && !targetExists -> {
                // Undo intent was persisted but the restore has not created a target yet.
                if (removeUndoMarker(undoTarget, roundId, entry.entryId, fileKey(destination))) {
                    store.revertUndo(roundId, entry.entryId)
                } else {
                    unresolvedEntries++
                }
            }
            !targetMatches && originalMatches && targetExists && targetOwned -> {
                // Keep an incomplete or changed target, but remove only our sidecar marker so a
                // later retry can choose a fresh unique name without deleting user-visible data.
                if (removeUndoMarker(undoTarget, roundId, entry.entryId, fileKey(undoTarget))) {
                    store.revertUndo(roundId, entry.entryId)
                } else {
                    unresolvedEntries++
                }
            }
            else -> {
                // Changed data, an unowned collision, or unavailable storage: preserve both paths.
                unresolvedEntries++
            }
        }
    }

    private fun failInterruptedTransfer(roundId: String, entry: JournalEntry) {
        if (entry.canTransitionTo(JournalEntryState.FAILED)) {
            store.transitionEntry(
                roundId,
                entry.entryId,
                JournalEntryState.FAILED,
                failureReason = "Interrupted before a durable verification checkpoint",
            )
            removeMarker(entry, roundId)
        }
    }
    private fun removeOwnedPartial(entry: JournalEntry, roundId: String, destination: File): Boolean {
        if (!isOwnedPartial(entry, roundId, destination)) return false
        Files.delete(destination.toPath())
        removeMarker(entry, roundId)
        return true
    }
    private fun isOwnedPartial(entry: JournalEntry, roundId: String, destination: File): Boolean {
        val marker = entryMarker(entry, roundId, destination) ?: return false
        if (!isRegularFile(destination)) return false
        return fileKey(destination) == marker.fileKey
    }
    private fun isOwnedRenameDestination(entry: JournalEntry, roundId: String, destination: File): Boolean {
        val marker = entryMarker(entry, roundId, destination) ?: return false
        if (!isRegularFile(destination)) return false
        val destinationKey = fileKey(destination) ?: return false
        return marker.movedFileKey != null && destinationKey == marker.movedFileKey
    }
    private fun isOwnedRecoveryDestination(entry: JournalEntry, roundId: String, destination: File): Boolean =
        when (entry.transferMode) {
            JournalTransferMode.COPY -> isOwnedPartial(entry, roundId, destination)
            JournalTransferMode.RENAME -> isOwnedRenameDestination(entry, roundId, destination)
            JournalTransferMode.UNDECIDED -> false
        }
    private fun entryMarker(entry: JournalEntry, roundId: String, destination: File): TransferRecoveryMarker? {
        val expectedPath = TransferRecoveryMarkerCodec.markerFile(destination, entry.entryId).absolutePath
        val markerFile = entry.recoveryMarkerPath?.let(::File) ?: return null
        if (markerFile.absolutePath != expectedPath || !isRegularFile(markerFile) ||
            markerFile.length() > MAX_MARKER_BYTES
        ) return null
        val marker = TransferRecoveryMarkerCodec.decode(markerFile.readBytes()) ?: return null
        return marker.takeIf { it.roundId == roundId && it.entryId == entry.entryId }
    }
    private fun removeMarker(entry: JournalEntry, roundId: String) {
        val markerFile = entry.recoveryMarkerPath?.let(::File) ?: return
        val expectedPath = TransferRecoveryMarkerCodec.markerFile(File(entry.destinationPath), entry.entryId).absolutePath
        if (markerFile.absolutePath != expectedPath) return
        try {
            if (!isRegularFile(markerFile) || markerFile.length() > MAX_MARKER_BYTES) return
            val marker = TransferRecoveryMarkerCodec.decode(markerFile.readBytes()) ?: return
            if (marker.roundId == roundId && marker.entryId == entry.entryId) {
                Files.deleteIfExists(markerFile.toPath())
            }
        } catch (_: Exception) {
        }
    }
    private fun isOwnedUndoTarget(target: File, roundId: String, entryId: String): Boolean {
        if (!isRegularFile(target)) return false
        val marker = undoMarker(target, roundId, entryId) ?: return false
        val targetKey = fileKey(target) ?: return false
        return marker.fileKey == targetKey
    }
    private fun undoMarker(target: File, roundId: String, entryId: String): TransferRecoveryMarker? {
        val markerFile = TransferRecoveryMarkerCodec.markerFile(target, entryId)
        if (!isRegularFile(markerFile) || markerFile.length() > MAX_MARKER_BYTES) return null
        val marker = TransferRecoveryMarkerCodec.decode(markerFile.readBytes()) ?: return null
        return marker.takeIf { it.roundId == roundId && it.entryId == entryId }
    }

    private fun removeUndoMarker(
        target: File,
        roundId: String,
        entryId: String,
        expectedFileKey: String?,
    ): Boolean {
        if (expectedFileKey == null) return false
        val markerFile = TransferRecoveryMarkerCodec.markerFile(target, entryId)
        if (!existsNoFollow(markerFile)) return true
        return try {
            val marker = undoMarker(target, roundId, entryId) ?: return false
            if (marker.fileKey != expectedFileKey) return false
            Files.deleteIfExists(markerFile.toPath())
        } catch (_: Exception) {
            false
        }
    }

    private fun cleanupCreatedDirsIfUndone(roundId: String) {
        val round = store.findRound(roundId) ?: return
        if (round.entries.any { it.state !in setOf(JournalEntryState.UNDONE, JournalEntryState.FAILED) }) return
        round.createdDirs.asReversed().forEach { path ->
            try {
                val dir = File(path)
                if (!isStorageDirectoryAvailable(dir) ||
                    !Files.isDirectory(dir.toPath(), LinkOption.NOFOLLOW_LINKS)
                ) return@forEach
                if (dir.list()?.isEmpty() == true) Files.deleteIfExists(dir.toPath())
            } catch (_: Exception) {
            }
        }
    }

    private fun sourceFingerprintMatches(entry: JournalEntry, file: File): Boolean =
        entry.sourceFingerprint != null && fingerprint(file) == entry.sourceFingerprint

    private fun sourceFingerprintMatchesDestination(entry: JournalEntry, file: File): Boolean =
        entry.sourceFingerprint != null && fingerprint(file) == entry.sourceFingerprint

    private fun destinationFingerprintMatches(entry: JournalEntry, file: File): Boolean =
        entry.destinationFingerprint != null && fingerprint(file) == entry.destinationFingerprint

    private fun fingerprint(file: File): JournalFileFingerprint? {
        if (!isRegularFile(file)) return null
        return JournalFileFingerprint(file.length(), file.lastModified())
    }

    private fun isRegularFile(file: File): Boolean = try {
        Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS)
    } catch (_: Exception) {
        false
    }

    private fun existsNoFollow(file: File): Boolean = try {
        Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS)
    } catch (_: Exception) {
        false
    }

    private fun fileKey(file: File): String? = try {
        Files.readAttributes(file.toPath(), BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
            .fileKey()?.toString()
    } catch (_: Exception) {
        null
    }

    companion object {
        private const val MAX_MARKER_BYTES = 16 * 1024L
    }
}
