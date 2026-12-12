package com.mohammadjafari.sortview.fs

import com.mohammadjafari.sortview.core.model.TransferRecoveryMarker
import com.mohammadjafari.sortview.core.model.TransferRecoveryMarkerCodec
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.BasicFileAttributes

/** One accepted queue entry; its PREPARED checkpoint is persisted before it reaches the worker pool. */
internal data class TransferSpec(
    val src: String,
    val dstDir: String,
    val generation: Int,
    val journal: TransferJournalCheckpoint?,
    var preparationFailure: Exception? = null,
    var recoveryMarker: TransferRecoveryMarker? = null,
    var recoveryMarkerFile: File? = null,
)

/** Filesystem mutation policy, separated from queue scheduling and batch journaling. */
internal class TransferFileMover(
    private val msgCancelled: String,
    private val msgSourceMissing: String,
    private val msgAlreadyInDestination: String,
    private val msgSizeMismatch: String,
    private val msgInvalidDestination: String,
    private val destinationValidator: DestinationPathValidator,
    private val isCancelled: (Int) -> Boolean,
) {
    private val destinationReservations = TransferDestinationReservations()
    private val destinationValidation = TransferDestinationValidationCache(destinationValidator, msgInvalidDestination)

    fun move(spec: TransferSpec): String {
        if (isCancelled(spec.generation)) throw TransferCancelled(msgCancelled)
        val srcF = File(spec.src)
        val dstDir = File(spec.dstDir)
        try {
            if (!srcF.exists() || !srcF.isFile) throw TransferException(msgSourceMissing)
            destinationValidation.ensureReady(dstDir, spec.journal)
            if (Paths.samePath(srcF.parentFile, dstDir)) throw TransferException(msgAlreadyInDestination)
            val dst = destinationReservations.reserve(srcF, dstDir)
            try {
                val sourceFingerprint = srcF.journalFingerprint()
                spec.journal?.record(
                    milestone = com.mohammadjafari.sortview.core.model.TransferJournalMilestone.DESTINATION_RESERVED,
                    destination = dst,
                    sourceFingerprint = sourceFingerprint,
                )
                if (isCancelled(spec.generation)) throw TransferCancelled(msgCancelled)
                spec.journal?.let { journal ->
                    journal.record(
                        milestone = com.mohammadjafari.sortview.core.model.TransferJournalMilestone.RENAME_PREPARED,
                        destination = dst,
                        sourceFingerprint = sourceFingerprint,
                        recoveryMarkerPath = journal.recoveryMarkerPath(dst),
                    )
                }
                if (tryHardlinkThenRemove(srcF, dst, spec.generation, spec, sourceFingerprint) ||
                    tryRenameSameVolume(srcF, dst, spec.generation, spec, sourceFingerprint)) {
                    spec.journal?.record(
                        milestone = com.mohammadjafari.sortview.core.model.TransferJournalMilestone.RENAMED,
                        destination = dst,
                        destinationFingerprint = dst.journalFingerprint(),
                        bestEffort = true,
                    )
                } else {
                    copyExclusiveThenRemove(srcF, dst, spec.generation, spec, sourceFingerprint)
                }
                val committed = spec.journal?.record(
                    milestone = com.mohammadjafari.sortview.core.model.TransferJournalMilestone.COMMITTED,
                    destination = dst,
                    bestEffort = true,
                ) ?: true
                if (committed && spec.journal?.deferRecoveryMarkerCleanupUntilCommitFlush() != true) {
                    cleanupRecoveryMarker(spec)
                }
                return dst.absolutePath
            } finally {
                destinationReservations.release(dst)
            }
        } catch (error: Exception) {
            if (error !is TransferCancelled) destinationValidation.invalidate(dstDir)
            throw error
        }
    }

    /** Try the no-copy hardlink path. */
    private fun tryHardlinkThenRemove(
        srcF: File,
        dst: File,
        generation: Int,
        spec: TransferSpec,
        expectedSourceFingerprint: com.mohammadjafari.sortview.core.model.TransferFileFingerprint,
    ): Boolean {
        if (isCancelled(generation)) throw TransferCancelled(msgCancelled)
        val linked = try {
            Files.createLink(dst.toPath(), srcF.toPath())
            true
        } catch (_: Exception) {
            false
        }
        if (!linked) return false
        try {
            if (isCancelled(generation)) throw TransferCancelled(msgCancelled)
            // Same inode; retain the size check as a safety guard.
            if (dst.length() != srcF.length()) throw TransferException(msgSizeMismatch)
            val sourceKey = fileKey(srcF)
            if (spec.journal != null && sourceKey == null) {
                throw TransferException("Could not verify source identity for recovery")
            }
            createRecoveryMarker(dst, spec, movedFileKey = sourceKey)
            if (isCancelled(generation)) throw TransferCancelled(msgCancelled)
            if (srcF.journalFingerprint() != expectedSourceFingerprint) {
                throw TransferException("Source changed during transfer")
            }
            Paths.forceUnlink(srcF)
            return true
        } catch (e: Throwable) {
            val movedKey = spec.recoveryMarker?.movedFileKey
            if ((spec.journal == null || (spec.recoveryMarker != null && movedKey != null)) &&
                !Files.exists(srcF.toPath(), LinkOption.NOFOLLOW_LINKS) &&
                Files.isRegularFile(dst.toPath(), LinkOption.NOFOLLOW_LINKS) &&
                (movedKey == null || fileKey(dst) == movedKey) &&
                dst.journalFingerprint() == expectedSourceFingerprint
            ) {
                return true
            }
            // Remove the new link; the source file itself is untouched.
            cleanupRecoveryMarker(spec)
            try {
                if (srcF.exists() && dst.exists() && Files.isSameFile(srcF.toPath(), dst.toPath())) {
                    Files.deleteIfExists(dst.toPath())
                }
            } catch (_: Exception) {
            }
            throw e
        }
    }

    /** Try same-volume atomic rename after exclusively reserving its target path. */
    private fun tryRenameSameVolume(
        srcF: File,
        dst: File,
        generation: Int,
        spec: TransferSpec,
        expectedSourceFingerprint: com.mohammadjafari.sortview.core.model.TransferFileFingerprint,
    ): Boolean {
        if (isCancelled(generation)) throw TransferCancelled(msgCancelled)
        val claimed = try {
            Files.createFile(dst.toPath())
            true
        } catch (_: Exception) {
            false
        }
        if (!claimed) return false
        val placeholderKey = fileKey(dst)
        val movedFileKey = fileKey(srcF)
        try {
            if (spec.journal != null && movedFileKey == null) {
                throw TransferException("Could not verify source identity for recovery")
            }
            createRecoveryMarker(dst, spec, movedFileKey)
        } catch (error: Exception) {
            if (placeholderKey != null && fileKey(dst) == placeholderKey) deleteOwnedFile(dst)
            throw error
        }
        return try {
            if (srcF.journalFingerprint() != expectedSourceFingerprint) {
                throw TransferException("Source changed during transfer")
            }
            if (isCancelled(generation)) throw TransferCancelled(msgCancelled)
            try {
                Files.move(
                    srcF.toPath(), dst.toPath(),
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE,
                )
                true
            } catch (first: Exception) {
                // FUSE/exFAT may reject ATOMIC_MOVE; the exclusively created placeholder
                // means this non-atomic same-volume retry cannot clobber an existing file.
                if (Paths.sameStorageVolume(srcF, dst)) {
                    try {
                        Files.move(srcF.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING)
                        true
                    } catch (_: Exception) {
                        throw first
                    }
                } else {
                    throw first
                }
            }
        } catch (error: Exception) {
            if (error is TransferCancelled) {
                if (placeholderKey != null && fileKey(dst) == placeholderKey) deleteOwnedFile(dst)
                cleanupRecoveryMarker(spec)
                throw error
            }
            val movedSuccessfully = !Files.exists(srcF.toPath(), LinkOption.NOFOLLOW_LINKS) &&
                Files.isRegularFile(dst.toPath(), LinkOption.NOFOLLOW_LINKS) &&
                fileKey(dst) == movedFileKey && dst.journalFingerprint() == expectedSourceFingerprint
            if (movedSuccessfully) return true
            // Only remove the placeholder if its inode still matches the one we created.
            if (placeholderKey != null && fileKey(dst) == placeholderKey) deleteOwnedFile(dst)
            cleanupRecoveryMarker(spec)
            false
        }
    }

    /** Copy exclusively, verify the destination, then remove the source. */
    private fun createRecoveryMarker(
        destination: File,
        spec: TransferSpec,
        movedFileKey: String? = null,
    ): TransferRecoveryMarker? {
        val checkpoint = spec.journal ?: return null
        val key = fileKey(destination)
            ?: throw TransferException("Could not verify destination ownership for recovery")
        val marker = TransferRecoveryMarker(
            roundId = checkpoint.ticket.roundId,
            entryId = checkpoint.ticket.entryId,
            fileKey = key,
            movedFileKey = movedFileKey,
        )
        val markerFile = File(checkpoint.recoveryMarkerPath(destination))
        try {
            FileChannel.open(markerFile.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE).use { channel ->
                val buffer = ByteBuffer.wrap(TransferRecoveryMarkerCodec.encode(marker))
                while (buffer.hasRemaining()) channel.write(buffer)
                channel.force(true)
            }
        } catch (error: Exception) {
            try {
                if (readRecoveryMarker(markerFile) == marker) {
                    Files.deleteIfExists(markerFile.toPath())
                }
            } catch (_: Exception) {
            }
            throw error
        }
        spec.recoveryMarker = marker
        spec.recoveryMarkerFile = markerFile
        return marker
    }

    private fun cleanupRecoveryMarker(spec: TransferSpec) {
        val expected = spec.recoveryMarker ?: return
        val markerFile = spec.recoveryMarkerFile ?: return
        try {
            if (readRecoveryMarker(markerFile) == expected) {
                Files.deleteIfExists(markerFile.toPath())
            }
        } catch (_: Exception) {
        } finally {
            spec.recoveryMarker = null
            spec.recoveryMarkerFile = null
        }
    }

    private fun readRecoveryMarker(file: File): TransferRecoveryMarker? = try {
        if (!Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS) || file.length() > MAX_MARKER_BYTES) {
            null
        } else {
            TransferRecoveryMarkerCodec.decode(file.readBytes())
        }
    } catch (_: Exception) {
        null
    }

    private fun fileKey(file: File): String? = try {
        Files.readAttributes(file.toPath(), BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
            .fileKey()?.toString()?.takeIf(String::isNotBlank)
    } catch (_: Exception) {
        null
    }

    private fun deleteOwnedFile(file: File) {
        try {
            Files.deleteIfExists(file.toPath())
        } catch (_: Exception) {
        }
    }

    private fun copyExclusiveThenRemove(
        srcF: File,
        dst: File,
        generation: Int,
        spec: TransferSpec,
        expectedSourceFingerprint: com.mohammadjafari.sortview.core.model.TransferFileFingerprint,
    ): String {
        spec.journal?.record(
            com.mohammadjafari.sortview.core.model.TransferJournalMilestone.COPYING,
            destination = dst,
        )
        val channel: FileChannel = FileChannel.open(
            dst.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE,
        )
        val createdFileKey = fileKey(dst)
        try {
            createRecoveryMarker(dst, spec)
        } catch (error: Exception) {
            try {
                channel.close()
            } catch (_: Exception) {
            }
            if (createdFileKey != null && fileKey(dst) == createdFileKey) deleteOwnedFile(dst)
            throw error
        }
        var sourceRemoved = false
        try {
            if (srcF.journalFingerprint() != expectedSourceFingerprint) {
                throw TransferException("Source changed during transfer")
            }
            FileInputStream(srcF).use { input ->
                val buffer = ByteArray(Paths.TRANSFER_CHUNK_SIZE)
                while (true) {
                    if (isCancelled(generation)) throw TransferCancelled(msgCancelled)
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (count > 0) {
                        val bytes = ByteBuffer.wrap(buffer, 0, count)
                        while (bytes.hasRemaining()) channel.write(bytes)
                    }
                }
            }
            try {
                channel.force(true)
            } catch (_: Exception) {
            }
            channel.close()
            if (srcF.journalFingerprint() != expectedSourceFingerprint) {
                throw TransferException("Source changed during transfer")
            }
            try {
                dst.setLastModified(expectedSourceFingerprint.mtime)
            } catch (_: Exception) {
            }
            if (isCancelled(generation)) throw TransferCancelled(msgCancelled)
            if (dst.length() != expectedSourceFingerprint.size || srcF.length() != expectedSourceFingerprint.size) {
                throw TransferException(msgSizeMismatch)
            }
            spec.journal?.record(
                milestone = com.mohammadjafari.sortview.core.model.TransferJournalMilestone.VERIFIED,
                destination = dst,
                destinationFingerprint = dst.journalFingerprint(),
            )
            if (isCancelled(generation)) throw TransferCancelled(msgCancelled)
            if (srcF.journalFingerprint() != expectedSourceFingerprint) {
                throw TransferException("Source changed after verification")
            }
            Paths.forceUnlink(srcF)
            sourceRemoved = true
            spec.journal?.record(
                milestone = com.mohammadjafari.sortview.core.model.TransferJournalMilestone.SOURCE_REMOVED,
                destination = dst,
                bestEffort = true,
            )
            return dst.absolutePath
        } catch (error: Throwable) {
            try {
                channel.close()
            } catch (_: Exception) {
            }
            if (!sourceRemoved && srcF.exists() && createdFileKey != null && fileKey(dst) == createdFileKey) {
                deleteOwnedFile(dst)
            }
            cleanupRecoveryMarker(spec)
            throw error
        }
    }

    companion object {
        private const val MAX_MARKER_BYTES = 16 * 1024L
    }
}
