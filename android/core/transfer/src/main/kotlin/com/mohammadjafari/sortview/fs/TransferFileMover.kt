package com.mohammadjafari.sortview.fs

import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

/** One accepted queue entry; its PREPARED checkpoint is persisted before it reaches the worker pool. */
internal data class TransferSpec(
    val src: String,
    val dstDir: String,
    val generation: Int,
    val journal: TransferJournalCheckpoint?,
    var preparationFailure: Exception? = null,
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
    private val reservationLock = Any()
    private val reservedDestinations = HashSet<String>()

    fun move(spec: TransferSpec): String {
        if (isCancelled(spec.generation)) throw TransferCancelled(msgCancelled)
        val srcF = File(spec.src)
        val dstDir = File(spec.dstDir)
        if (!srcF.exists() || !srcF.isFile) throw TransferException(msgSourceMissing)
        destinationValidator.requireValidDestination(dstDir, msgInvalidDestination)
        if (Paths.samePath(srcF.parentFile, dstDir)) throw TransferException(msgAlreadyInDestination)
        val dst = reserveDestination(srcF, dstDir)
        try {
            val sourceFingerprint = srcF.journalFingerprint()
            spec.journal?.record(
                milestone = com.mohammadjafari.sortview.core.model.TransferJournalMilestone.DESTINATION_RESERVED,
                destination = dst,
                sourceFingerprint = sourceFingerprint,
            )
            if (isCancelled(spec.generation)) throw TransferCancelled(msgCancelled)
            spec.journal?.record(
                milestone = com.mohammadjafari.sortview.core.model.TransferJournalMilestone.RENAME_PREPARED,
                destination = dst,
                sourceFingerprint = sourceFingerprint,
            )
            if (tryHardlinkThenRemove(srcF, dst, spec.generation) ||
                tryRenameSameVolume(srcF, dst, spec.generation)) {
                spec.journal?.record(
                    milestone = com.mohammadjafari.sortview.core.model.TransferJournalMilestone.RENAMED,
                    destination = dst,
                    destinationFingerprint = dst.journalFingerprint(),
                    bestEffort = true,
                )
            } else {
                copyExclusiveThenRemove(srcF, dst, spec.generation, spec)
            }
            spec.journal?.record(
                milestone = com.mohammadjafari.sortview.core.model.TransferJournalMilestone.COMMITTED,
                destination = dst,
                bestEffort = true,
            )
            return dst.absolutePath
        } finally {
            releaseDestination(dst)
        }
    }

    /** Reserve a unique destination name for src in dstDir (desktop L1597). */
    private fun reserveDestination(src: File, dstDir: File): File {
        dstDir.ensureWritableDestinationDirectory(msgInvalidDestination)
        val wanted = File(dstDir, src.name)
        return synchronized(reservationLock) {
            val dst = Paths.uniqueDestination(wanted, reservedDestinations)
            reservedDestinations.add(dst.absolutePath)
            dst
        }
    }

    private fun releaseDestination(dst: File) {
        synchronized(reservationLock) { reservedDestinations.remove(dst.absolutePath) }
    }

    /** Try the no-copy hardlink path. */
    private fun tryHardlinkThenRemove(srcF: File, dst: File, generation: Int): Boolean {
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
            if (isCancelled(generation)) throw TransferCancelled(msgCancelled)
            Paths.forceUnlink(srcF)
            return true
        } catch (e: Throwable) {
            // Remove the new link; the source file itself is untouched.
            try {
                if (dst.exists()) Paths.forceUnlink(dst)
            } catch (_: Exception) {
            }
            throw e
        }
    }

    /** Try same-volume atomic rename after exclusively reserving its target path. */
    private fun tryRenameSameVolume(srcF: File, dst: File, generation: Int): Boolean {
        if (isCancelled(generation)) throw TransferCancelled(msgCancelled)
        val claimed = try {
            Files.createFile(dst.toPath())
            true
        } catch (_: Exception) {
            false
        }
        if (!claimed) return false
        return try {
            try {
                Files.move(
                    srcF.toPath(), dst.toPath(),
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE,
                )
                true
            } catch (first: Exception) {
                // v1.4.0: AtomicMoveNotSupportedException (and friends) on
                // FUSE/exFAT/FAT32 — retry ONCE without ATOMIC_MOVE for a
                // move INSIDE the same volume. The placeholder belongs to
                // us, so REPLACE_EXISTING never clobbers a foreign file.
                if (Paths.sameStorageVolume(srcF, dst)) {
                    try {
                        Files.move(
                            srcF.toPath(), dst.toPath(),
                            StandardCopyOption.REPLACE_EXISTING,
                        )
                        true
                    } catch (_: Exception) {
                        throw first
                    }
                } else {
                    throw first
                }
            }
        } catch (_: Exception) {
            // Release the claim before falling through to the copy path;
            // a stray placeholder makes CREATE_NEW fail rather than overwrite.
            try {
                Paths.forceUnlink(dst)
            } catch (_: Exception) {
            }
            false
        }
    }

    /** Copy exclusively, verify the destination, then remove the source. */
    private fun copyExclusiveThenRemove(srcF: File, dst: File, generation: Int, spec: TransferSpec): String {
        spec.journal?.record(
            com.mohammadjafari.sortview.core.model.TransferJournalMilestone.COPYING,
            destination = dst,
        )
        val channel: FileChannel = FileChannel.open(
            dst.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE,
        )
        var sourceRemoved = false
        try {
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
            try {
                dst.setLastModified(srcF.lastModified())
            } catch (_: Exception) {
            }
            if (isCancelled(generation)) throw TransferCancelled(msgCancelled)
            if (dst.length() != srcF.length()) throw TransferException(msgSizeMismatch)
            spec.journal?.record(
                milestone = com.mohammadjafari.sortview.core.model.TransferJournalMilestone.VERIFIED,
                destination = dst,
                destinationFingerprint = dst.journalFingerprint(),
            )
            if (isCancelled(generation)) throw TransferCancelled(msgCancelled)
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
            if (!sourceRemoved && srcF.exists()) {
                try {
                    if (dst.exists()) Paths.forceUnlink(dst)
                } catch (_: Exception) {
                }
            }
            throw error
        }
    }
}
