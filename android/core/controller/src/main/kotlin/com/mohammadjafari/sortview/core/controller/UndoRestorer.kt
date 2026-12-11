package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.FeedRestoreMerger
import com.mohammadjafari.sortview.data.undo.JournalFileFingerprint
import com.mohammadjafari.sortview.core.model.MsgKey
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.model.TransferJournalTicket
import com.mohammadjafari.sortview.core.model.statusOf
import com.mohammadjafari.sortview.data.UndoBatch
import com.mohammadjafari.sortview.data.UndoCoordinator
import com.mohammadjafari.sortview.data.UndoMove
import com.mohammadjafari.sortview.data.undo.JournalEntryState
import com.mohammadjafari.sortview.data.undo.UndoJournalCoordinator
import com.mohammadjafari.sortview.fs.DestinationPathValidator
import com.mohammadjafari.sortview.fs.Filters
import com.mohammadjafari.sortview.fs.Paths
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardOpenOption
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Filesystem restoration and UI-state reconciliation for completed undo rounds. */
internal class UndoRestorer(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<SortUiState>,
    private val scan: ScanPort,
    private val undo: UndoCoordinator,
    private val scanMediaPaths: (List<String>) -> Unit,
    private val mainDispatcher: CoroutineDispatcher,
    private val journal: UndoJournalCoordinator? = null,
    private val destinationValidator: DestinationPathValidator,
) {
    fun run(batch: UndoBatch) {
        undo.setBusy(true)
        refreshUndoState()
        state.update {
            it.copy(
                undoActive = true,
                status = statusOf(MsgKey.MSG_UNDOING_LAST_MOVE),
            )
        }
        scope.launch(Dispatchers.IO) {
            val restored = mutableListOf<Pair<String, String>>()
            val failed = mutableListOf<UndoMove>()
            val gone = mutableListOf<UndoMove>()
            val unsafe = mutableListOf<UndoMove>()
            for (move in batch.moves) {
                val source = File(move.sourcePath)
                val destination = File(move.destinationPath)
                val ticket = move.journalTicket
                val entry = try {
                    if (ticket == null) null else journal?.findEntry(ticket)
                } catch (_: Exception) {
                    failed.add(move)
                    continue
                }
                if (ticket != null && (journal == null || entry == null || entry.state != JournalEntryState.COMMITTED)) {
                    failed.add(move)
                    continue
                }
                if (!UndoRecoveryMarkerOps.isRegularFile(destination)) {
                    if (UndoRecoveryMarkerOps.existsNoFollow(destination) ||
                        (ticket != null && !destinationStorageAvailable(destination))
                    ) {
                        unsafe.add(move)
                        continue
                    }
                    if (ticket != null) {
                        try {
                            journal?.markUnavailable(ticket)
                        } catch (_: Exception) {
                            failed.add(move)
                            continue
                        }
                    }
                    gone.add(move)
                    continue
                }
                if (ticket != null && !destinationStorageAvailable(destination)) {
                    unsafe.add(move)
                    continue
                }
                val expected = entry?.destinationFingerprint
                if (ticket != null && expected == null) {
                    unsafe.add(move)
                    continue
                }
                if (expected != null && fingerprint(destination) != expected) {
                    unsafe.add(move)
                    continue
                }
                if (!sourceParentWritable(source)) {
                    unsafe.add(move)
                    continue
                }
                val target = if (UndoRecoveryMarkerOps.existsNoFollow(source)) Paths.uniqueDestination(source) else source
                if (UndoRecoveryMarkerOps.existsNoFollow(target)) {
                    unsafe.add(move)
                    continue
                }
                if (ticket != null) {
                    try {
                        journal?.prepareUndo(ticket, target.absolutePath)
                    } catch (_: Exception) {
                        failed.add(move)
                        continue
                    }
                }
                try {
                    restoreMove(destination, target, expected, ticket)
                    // If the final journal append fails, startup recovery can recognize the
                    // durable UNDOING intent and finish it without moving the file twice.
                    if (ticket != null) {
                        try {
                            journal?.completeUndoAndCleanupCreatedDirectories(ticket)
                            UndoRecoveryMarkerOps.cleanupUndoMarker(target, ticket, UndoRecoveryMarkerOps.fileKey(target))
                        } catch (_: Exception) {
                        }
                    }
                    restored.add(move.sourcePath to target.path)
                } catch (_: Exception) {
                    if (ticket != null && expected != null && fingerprint(destination) == expected) {
                        val targetExists = UndoRecoveryMarkerOps.existsNoFollow(target)
                        val targetKey = UndoRecoveryMarkerOps.fileKey(target)
                        val targetOwned = targetKey != null && UndoRecoveryMarkerOps.isOwnedUndoTarget(target, ticket)
                        val canRevert = when {
                            !targetExists -> UndoRecoveryMarkerOps.cleanupUndoMarker(target, ticket, UndoRecoveryMarkerOps.fileKey(destination))
                            targetOwned && fingerprint(target) != expected ->
                                UndoRecoveryMarkerOps.cleanupUndoMarker(target, ticket, targetKey)
                            !targetOwned -> UndoRecoveryMarkerOps.cleanupUndoMarker(target, ticket, UndoRecoveryMarkerOps.fileKey(destination))
                            else -> false
                        }
                        if (canRevert) {
                            try {
                                journal?.revertUndo(ticket)
                            } catch (_: Exception) {
                            }
                        }
                    }
                    failed.add(move)
                }
            }
            val retryable = (failed + unsafe).filter { move ->
                when (val ticket = move.journalTicket) {
                    null -> UndoRecoveryMarkerOps.isRegularFile(File(move.destinationPath))
                    else -> try {
                        journal?.findEntry(ticket)?.state == JournalEntryState.COMMITTED
                    } catch (_: Exception) {
                        false
                    }
                }
            }
            withContext(mainDispatcher) { finish(restored, failed, gone, unsafe, retryable) }
        }
    }

    private fun restoreMove(
        source: File,
        target: File,
        expected: JournalFileFingerprint?,
        ticket: TransferJournalTicket?,
    ) {
        if (expected != null && fingerprint(source) != expected) throw IOException("undo source changed")
        val sourceKey = UndoRecoveryMarkerOps.fileKey(source)
        if (ticket != null && sourceKey == null) throw IOException("Could not verify undo source identity")
        if (Paths.sameStorageVolume(source, target)) {
            if (ticket != null) UndoRecoveryMarkerOps.writeUndoMarker(target, ticket, requireNotNull(sourceKey))
            try {
                // No REPLACE_EXISTING / ATOMIC_MOVE: an external collision must never be clobbered.
                Files.move(source.toPath(), target.toPath())
                return
            } catch (error: Exception) {
                val renameCompleted = !UndoRecoveryMarkerOps.existsNoFollow(source) && UndoRecoveryMarkerOps.isRegularFile(target) &&
                    (expected == null || fingerprint(target) == expected) &&
                    (ticket == null || UndoRecoveryMarkerOps.isOwnedUndoTarget(target, ticket))
                if (renameCompleted) return
                if (UndoRecoveryMarkerOps.existsNoFollow(target)) {
                    UndoRecoveryMarkerOps.cleanupUndoMarker(target, ticket, sourceKey)
                    throw IOException("undo target appeared during rename", error)
                }
                UndoRecoveryMarkerOps.cleanupUndoMarker(target, ticket, sourceKey)
            }
        }

        val channel = FileChannel.open(target.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
        val createdTargetKey = UndoRecoveryMarkerOps.fileKey(target)
        try {
            if (ticket != null && createdTargetKey == null) {
                throw IOException("Could not verify undo destination identity")
            }
            if (ticket != null) UndoRecoveryMarkerOps.writeUndoMarker(target, ticket, requireNotNull(createdTargetKey))
        } catch (error: Exception) {
            try {
                channel.close()
            } catch (_: Exception) {
            }
            if (createdTargetKey != null && UndoRecoveryMarkerOps.fileKey(target) == createdTargetKey) {
                try {
                    Files.deleteIfExists(target.toPath())
                } catch (_: Exception) {
                }
            }
            throw error
        }
        try {
            channel.use { output ->
                FileInputStream(source).use { input ->
                    val buffer = ByteArray(Paths.TRANSFER_CHUNK_SIZE)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        val bytes = ByteBuffer.wrap(buffer, 0, count)
                        while (bytes.hasRemaining()) output.write(bytes)
                    }
                }
                output.force(true)
            }
            if (target.length() != source.length()) throw IOException("undo copy size mismatch")
            if (!target.setLastModified(source.lastModified())) throw IOException("could not preserve undo file timestamp")
            if (expected != null && fingerprint(target) != expected) throw IOException("undo copy fingerprint mismatch")
            if (expected != null && fingerprint(source) != expected) throw IOException("undo source changed during copy")
            if (sourceKey != null && UndoRecoveryMarkerOps.fileKey(source) != sourceKey) throw IOException("undo source was replaced during copy")
            if (createdTargetKey != null && UndoRecoveryMarkerOps.fileKey(target) != createdTargetKey) {
                throw IOException("undo destination was replaced during copy")
            }
            if (ticket != null && !UndoRecoveryMarkerOps.isOwnedUndoTarget(target, ticket)) {
                throw IOException("undo destination ownership marker changed")
            }
            Paths.forceUnlink(source)
        } catch (error: Throwable) {
            try {
                channel.close()
            } catch (_: Exception) {
            }
            throw error
        }
    }
    private fun finish(
        restored: List<Pair<String, String>>,
        failed: List<UndoMove>,
        gone: List<UndoMove>,
        unsafe: List<UndoMove>,
        retryable: List<UndoMove>,
    ) {
        undo.setBusy(false)
        if (retryable.isNotEmpty()) undo.requeueRetry(UndoBatch(retryable))
        scan.statusAfterRescan = when {
            restored.isNotEmpty() && unsafe.isNotEmpty() -> statusOf(MsgKey.MSG_UNDO_NOT_SAFE)
            restored.isNotEmpty() && failed.isNotEmpty() -> statusOf(
                MsgKey.MSG_UNDONE_RESTORED_KEPT, "n" to restored.size, "m" to failed.size,
            )
            restored.isNotEmpty() && gone.isNotEmpty() -> statusOf(
                MsgKey.MSG_UNDONE_BACK_MOVED, "n" to restored.size, "m" to gone.size,
            )
            restored.isNotEmpty() -> statusOf(MsgKey.MSG_UNDONE_BACK_N, "n" to restored.size)
            unsafe.isNotEmpty() -> statusOf(MsgKey.MSG_UNDO_NOT_SAFE)
            failed.isNotEmpty() -> statusOf(MsgKey.MSG_NOTHING_STILL_IN_CATEGORY)
            gone.isNotEmpty() -> statusOf(MsgKey.MSG_NOTHING_NO_LONGER_IN_CATEGORY)
            else -> null
        }
        scanMedia((restored + retryable.map { it.sourcePath to it.destinationPath } + gone.map { it.sourcePath to it.destinationPath })
            .flatMap { listOf(it.first, it.second) })

        val after = scan.statusAfterRescan
        scan.statusAfterRescan = null
        val st = state.value
        val extensions = Filters.parseExtensionFilter(st.filterText)
        val mode = if (st.sortByName) Filters.Mode.NAME else Filters.Mode.TYPE
        val added = restored.mapNotNull { (_, target) ->
            val file = File(target)
            if (!UndoRecoveryMarkerOps.isRegularFile(file)) return@mapNotNull null
            if (!Paths.isInsideFolder(File(st.candidateFolder), file, st.includeSubfolders)) return@mapNotNull null
            if (extensions.isNotEmpty() && Filters.suffixOf(file.name) !in extensions) return@mapNotNull null
            scan.fileToSortFile(file)
        }
        if (added.isEmpty()) {
            state.update { it.copy(status = after ?: it.status) }
            scan.updateFolderFingerprint()
            refreshUndoState()
            return
        }
        state.update {
            it.copy(
                files = FeedRestoreMerger.merge(it.files, added, mode),
                thumbGeneration = it.thumbGeneration + 1,
            )
        }
        state.update { it.copy(status = after ?: statusOf(MsgKey.MSG_READY)) }
        scan.updateFolderFingerprint()
        refreshUndoState()
    }
    private fun destinationStorageAvailable(destination: File): Boolean {
        val parent = destination.absoluteFile.parentFile ?: return false
        return try {
            Files.isDirectory(parent.toPath(), LinkOption.NOFOLLOW_LINKS) &&
                !Files.isSymbolicLink(parent.toPath()) && Files.isReadable(parent.toPath()) &&
                destinationValidator.isValidDestination(parent)
        } catch (_: Exception) {
            false
        }
    }
    private fun sourceParentWritable(source: File): Boolean {
        val parent = source.absoluteFile.parentFile ?: return false
        return try {
            Files.isDirectory(parent.toPath(), LinkOption.NOFOLLOW_LINKS) &&
                !Files.isSymbolicLink(parent.toPath()) && Files.isWritable(parent.toPath())
        } catch (_: Exception) {
            false
        }
    }
    private fun fingerprint(file: File): JournalFileFingerprint? =
        if (UndoRecoveryMarkerOps.isRegularFile(file)) JournalFileFingerprint(file.length(), file.lastModified()) else null

    private fun scanMedia(paths: List<String>) {
        if (paths.isEmpty()) return
        try {
            scanMediaPaths(paths)
        } catch (_: Exception) {
        }
    }
    private fun refreshUndoState() {
        state.update {
            it.copy(
                canUndo = undo.hasRounds && !undo.isActive,
                undoActive = undo.isActive,
            )
        }
    }

}
