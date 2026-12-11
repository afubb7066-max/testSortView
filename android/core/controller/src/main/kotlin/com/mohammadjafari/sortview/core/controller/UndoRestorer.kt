package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.FeedRestoreMerger
import com.mohammadjafari.sortview.data.undo.JournalFileFingerprint
import com.mohammadjafari.sortview.core.model.MsgKey
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.model.TransferJournalTicket
import com.mohammadjafari.sortview.core.model.TransferRecoveryMarker
import com.mohammadjafari.sortview.core.model.TransferRecoveryMarkerCodec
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
import java.nio.file.attribute.BasicFileAttributes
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
        state.update { it.copy(status = statusOf(MsgKey.MSG_UNDOING_LAST_MOVE)) }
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
                if (!isRegularFile(destination)) {
                    if (existsNoFollow(destination) ||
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
                val target = if (existsNoFollow(source)) Paths.uniqueDestination(source) else source
                if (existsNoFollow(target)) {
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
                            cleanupUndoMarker(target, ticket, fileKey(target))
                        } catch (_: Exception) {
                        }
                    }
                    restored.add(move.sourcePath to target.path)
                } catch (_: Exception) {
                    if (ticket != null && expected != null && fingerprint(destination) == expected) {
                        val targetExists = existsNoFollow(target)
                        val targetKey = fileKey(target)
                        val targetOwned = targetKey != null && isOwnedUndoTarget(target, ticket)
                        val canRevert = when {
                            !targetExists -> cleanupUndoMarker(target, ticket, fileKey(destination))
                            targetOwned && fingerprint(target) != expected ->
                                cleanupUndoMarker(target, ticket, targetKey)
                            !targetOwned -> cleanupUndoMarker(target, ticket, fileKey(destination))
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
                    null -> isRegularFile(File(move.destinationPath))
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
        val sourceKey = fileKey(source)
        if (ticket != null && sourceKey == null) throw IOException("Could not verify undo source identity")
        if (Paths.sameStorageVolume(source, target)) {
            if (ticket != null) writeUndoMarker(target, ticket, requireNotNull(sourceKey))
            try {
                // No REPLACE_EXISTING / ATOMIC_MOVE: an external collision must never be clobbered.
                Files.move(source.toPath(), target.toPath())
                return
            } catch (error: Exception) {
                val renameCompleted = !existsNoFollow(source) && isRegularFile(target) &&
                    (expected == null || fingerprint(target) == expected) &&
                    (ticket == null || isOwnedUndoTarget(target, ticket))
                if (renameCompleted) return
                if (existsNoFollow(target)) {
                    cleanupUndoMarker(target, ticket, sourceKey)
                    throw IOException("undo target appeared during rename", error)
                }
                cleanupUndoMarker(target, ticket, sourceKey)
            }
        }

        val channel = FileChannel.open(target.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
        val createdTargetKey = fileKey(target)
        try {
            if (ticket != null && createdTargetKey == null) {
                throw IOException("Could not verify undo destination identity")
            }
            if (ticket != null) writeUndoMarker(target, ticket, requireNotNull(createdTargetKey))
        } catch (error: Exception) {
            try {
                channel.close()
            } catch (_: Exception) {
            }
            if (createdTargetKey != null && fileKey(target) == createdTargetKey) {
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
            if (sourceKey != null && fileKey(source) != sourceKey) throw IOException("undo source was replaced during copy")
            if (createdTargetKey != null && fileKey(target) != createdTargetKey) {
                throw IOException("undo destination was replaced during copy")
            }
            if (ticket != null && !isOwnedUndoTarget(target, ticket)) {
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
        refreshUndoState()

        val after = scan.statusAfterRescan
        scan.statusAfterRescan = null
        val st = state.value
        val extensions = Filters.parseExtensionFilter(st.filterText)
        val mode = if (st.sortByName) Filters.Mode.NAME else Filters.Mode.TYPE
        val added = restored.mapNotNull { (_, target) ->
            val file = File(target)
            if (!isRegularFile(file)) return@mapNotNull null
            if (!Paths.isInsideFolder(File(st.candidateFolder), file, st.includeSubfolders)) return@mapNotNull null
            if (extensions.isNotEmpty() && Filters.suffixOf(file.name) !in extensions) return@mapNotNull null
            scan.fileToSortFile(file)
        }
        if (added.isEmpty()) {
            state.update { it.copy(status = after ?: it.status) }
            scan.updateFolderFingerprint()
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
    private fun fingerprint(file: File): JournalFileFingerprint? =
        if (isRegularFile(file)) JournalFileFingerprint(file.length(), file.lastModified()) else null
    private fun fileKey(file: File): String? = try {
        Files.readAttributes(file.toPath(), BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
            .fileKey()?.toString()?.takeIf(String::isNotBlank)
    } catch (_: Exception) {
        null
    }
    private fun writeUndoMarker(target: File, ticket: TransferJournalTicket?, expectedFileKey: String) {
        if (ticket == null) return
        if (expectedFileKey.isBlank()) throw IOException("Could not verify undo destination identity")
        val marker = TransferRecoveryMarker(ticket.roundId, ticket.entryId, expectedFileKey)
        val markerFile = TransferRecoveryMarkerCodec.markerFile(target, ticket.entryId)
        try {
            FileChannel.open(markerFile.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE).use { channel ->
                val bytes = ByteBuffer.wrap(TransferRecoveryMarkerCodec.encode(marker))
                while (bytes.hasRemaining()) channel.write(bytes)
                channel.force(true)
            }
        } catch (error: Exception) {
            try {
                val written = readUndoMarker(target, ticket)
                if (written == marker) Files.deleteIfExists(markerFile.toPath())
            } catch (_: Exception) {
            }
            throw error
        }
    }
    private fun isOwnedUndoTarget(target: File, ticket: TransferJournalTicket): Boolean {
        if (!isRegularFile(target)) return false
        val targetKey = fileKey(target) ?: return false
        return readUndoMarker(target, ticket)?.fileKey == targetKey
    }
    private fun readUndoMarker(target: File, ticket: TransferJournalTicket): TransferRecoveryMarker? {
        val markerFile = TransferRecoveryMarkerCodec.markerFile(target, ticket.entryId)
        if (!isRegularFile(markerFile) || markerFile.length() > MAX_MARKER_BYTES) return null
        val marker = TransferRecoveryMarkerCodec.decode(markerFile.readBytes()) ?: return null
        return marker.takeIf { it.roundId == ticket.roundId && it.entryId == ticket.entryId }
    }

    private fun cleanupUndoMarker(
        target: File,
        ticket: TransferJournalTicket?,
        expectedFileKey: String?,
    ): Boolean {
        if (ticket == null) return true
        val markerFile = TransferRecoveryMarkerCodec.markerFile(target, ticket.entryId)
        if (!existsNoFollow(markerFile)) return true
        return try {
            val marker = readUndoMarker(target, ticket) ?: return false
            if (expectedFileKey == null || marker.fileKey != expectedFileKey) return false
            Files.deleteIfExists(markerFile.toPath())
        } catch (_: Exception) {
            false
        }
    }
    private fun scanMedia(paths: List<String>) {
        if (paths.isEmpty()) return
        try {
            scanMediaPaths(paths)
        } catch (_: Exception) {
        }
    }
    private fun refreshUndoState() {
        state.update { it.copy(canUndo = undo.hasRounds && !undo.isActive) }
    }

    companion object {
        private const val MAX_MARKER_BYTES = 16 * 1024L
    }
}
