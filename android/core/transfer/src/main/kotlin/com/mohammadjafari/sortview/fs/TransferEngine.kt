package com.mohammadjafari.sortview.fs

import com.mohammadjafari.sortview.core.model.NoOpTransferJournalPort
import com.mohammadjafari.sortview.core.model.TransferJournalMilestone
import com.mohammadjafari.sortview.core.model.TransferJournalPort
import com.mohammadjafari.sortview.core.model.TransferJournalTicket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

/**
 * JVM-only, two-worker file mover with unique destination reservation and no-overwrite behavior.
 * It tries hardlink, same-volume rename, then exclusive verified copy; the source is removed only
 * after a successful fast path or a verified copy. [TransferJournalPort] checkpoints are synchronous
 * worker callbacks so durable PREPARED/COPYING/VERIFIED state precedes destructive steps.
 */
class TransferEngine(
    private val scope: CoroutineScope,
    msgCancelled: String,
    msgSourceMissing: String,
    msgAlreadyInDestination: String,
    msgSizeMismatch: String,
    private val msgInvalidDestination: String = "Invalid or unavailable destination folder",
    private val destinationValidator: DestinationPathValidator = AbsoluteDestinationPathValidator,
    private val journalPort: TransferJournalPort = NoOpTransferJournalPort,
) {

    private val _events = kotlinx.coroutines.flow.MutableSharedFlow<TransferEvent>(
        extraBufferCapacity = 4096,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )
    val events: kotlinx.coroutines.flow.SharedFlow<TransferEvent> = _events

    private val _queueState = kotlinx.coroutines.flow.MutableStateFlow(QueueState(0, 0, 0))
    val queueState: kotlinx.coroutines.flow.StateFlow<QueueState> = _queueState

    private val msgCancelled: String = msgCancelled
    private val msgSourceMissing: String = msgSourceMissing
    private val msgAlreadyInDestination: String = msgAlreadyInDestination
    private val msgSizeMismatch: String = msgSizeMismatch

    private data class Spec(
        val src: String,
        val dstDir: String,
        val generation: Int,
        val journal: TransferJournalCheckpoint?,
    )

    private val lock = Any()
    private val knownSources = HashSet<String>()
    private val reservedDestinations = HashSet<String>()
    private val channel = Channel<Spec>(Channel.UNLIMITED)
    private var cancelGeneration = 0
    private var pendingCount = 0
    private var activeCount = 0

    /** Exact per-batch enqueue count — the notification progress denominator. */
    private var batchEnqueued = 0

    private var workersStarted = false

    private fun startWorkers() {
        synchronized(lock) {
            if (workersStarted) return
            workersStarted = true
        }
        repeat(WORKERS) {
            scope.launch(Dispatchers.IO) {
                for (spec in channel) runItem(spec)
            }
        }
    }

    /**
     * Queue a move. Returns false when the source is already queued or in
     * flight (dedup — desktop enqueue L1493).
     */
    fun enqueue(
        src: String,
        dstDir: String,
        journalTicket: TransferJournalTicket? = null,
    ): Boolean {
        startWorkers()
        val journal = journalTicket?.let {
            TransferJournalCheckpoint(journalPort, it, src, dstDir)
        }
        synchronized(lock) {
            if (src in knownSources) return false
            knownSources.add(src)
            pendingCount++
            batchEnqueued++
            channel.trySend(Spec(src, dstDir, cancelGeneration, journal))
        }
        publishQueueState()
        return true
    }

    /**
     * Drop every queued (not yet started) job and cancel the active ones at
     * the next step boundary. Returns the number of dropped jobs — the
     * caller must not wait for them (desktop cancel_all L1505).
     */
    fun cancelAll(): Int {
        val dropped = synchronized(lock) {
            var d = 0
            while (true) {
                val r = channel.tryReceive()
                if (!r.isSuccess) break
                knownSources.remove(r.getOrThrow().src)
                pendingCount--
                d++
            }
            cancelGeneration++
            d
        }
        publishQueueState()
        return dropped
    }

    /** True when nothing is queued and nothing is running (desktop is_idle L1529). */
    fun isIdle(): Boolean = synchronized(lock) { pendingCount == 0 && activeCount == 0 }

    private suspend fun runItem(spec: Spec) {
        synchronized(lock) {
            pendingCount--
            activeCount++
        }
        publishQueueState()
        _events.tryEmit(TransferEvent.Started(spec.src, spec.dstDir))
        // Emit the outcome before an idle update can seal the undo batch.
        val result = try {
            spec.journal?.record(TransferJournalMilestone.PREPARED)
            Result.success(doMove(spec))
        } catch (e: Exception) {
            Result.failure(e)
        }
        if (result.isFailure) {
            spec.journal?.record(
                milestone = TransferJournalMilestone.FAILED,
                failureReason = result.exceptionOrNull()?.message ?: "Transfer failed",
                bestEffort = true,
            )
        }
        when {
            result.isSuccess -> _events.tryEmit(TransferEvent.Finished(spec.src, result.getOrThrow()))
            else -> _events.tryEmit(result.exceptionOrNull().asTransferError(spec.src))
        }
        synchronized(lock) {
            activeCount--
            knownSources.remove(spec.src)
        }
        publishQueueState()
    }

    /** Synchronous, lossless queue publish (replaces QueueUpdated events). */
    private fun publishQueueState() {
        val state = synchronized(lock) {
            if (pendingCount == 0 && activeCount == 0) {
                // Idle: the batch denominator resets for the next batch.
                batchEnqueued = 0
            }
            QueueState(pendingCount, activeCount, batchEnqueued)
        }
        _queueState.value = state
    }

    private fun isCancelled(generation: Int): Boolean =
        synchronized(lock) { generation != cancelGeneration }

    /** Reserve a unique destination name for src in dstDir (desktop L1597). */
    private fun reserveDestination(src: File, dstDir: File): File {
        dstDir.ensureWritableDestinationDirectory(msgInvalidDestination)
        val wanted = File(dstDir, src.name)
        return synchronized(lock) {
            val dst = Paths.uniqueDestination(wanted, reservedDestinations)
            reservedDestinations.add(dst.absolutePath)
            dst
        }
    }

    private fun releaseDestination(dst: File) {
        synchronized(lock) { reservedDestinations.remove(dst.absolutePath) }
    }

    private fun doMove(spec: Spec): String {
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
                milestone = TransferJournalMilestone.DESTINATION_RESERVED,
                destination = dst,
                sourceFingerprint = sourceFingerprint,
            )
            if (isCancelled(spec.generation)) throw TransferCancelled(msgCancelled)
            spec.journal?.record(
                milestone = TransferJournalMilestone.RENAME_PREPARED,
                destination = dst,
                sourceFingerprint = sourceFingerprint,
            )
            if (tryHardlinkThenRemove(srcF, dst, spec.generation) ||
                tryRenameSameVolume(srcF, dst, spec.generation)) {
                spec.journal?.record(
                    milestone = TransferJournalMilestone.RENAMED,
                    destination = dst,
                    destinationFingerprint = dst.journalFingerprint(),
                    bestEffort = true,
                )
            } else {
                copyExclusiveThenRemove(srcF, dst, spec.generation, spec)
            }
            spec.journal?.record(
                milestone = TransferJournalMilestone.COMMITTED,
                destination = dst,
                bestEffort = true,
            )
            return dst.absolutePath
        } finally {
            releaseDestination(dst)
        }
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
            // if even the delete fails, the copy path's CREATE_NEW fails on
            // the stray placeholder and the transfer errors with the source
            // intact — never an overwrite.
            try {
                Paths.forceUnlink(dst)
            } catch (_: Exception) {
            }
            false
        }
    }

    /** Copy exclusively, verify the destination, then remove the source. */
    private fun copyExclusiveThenRemove(srcF: File, dst: File, generation: Int, spec: Spec): String {
        spec.journal?.record(TransferJournalMilestone.COPYING, destination = dst)
        val ch: FileChannel = FileChannel.open(dst.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
        var sourceRemoved = false
        try {
            FileInputStream(srcF).use { input ->
                val buf = ByteArray(Paths.TRANSFER_CHUNK_SIZE)
                while (true) {
                    if (isCancelled(generation)) throw TransferCancelled(msgCancelled)
                    val n = input.read(buf)
                    if (n < 0) break
                    if (n > 0) {
                        val bb = ByteBuffer.wrap(buf, 0, n)
                        while (bb.hasRemaining()) ch.write(bb)
                    }
                }
            }
            try {
                ch.force(true)
            } catch (_: Exception) {
            }
            ch.close()
            // Best-effort attribute copy (shutil.copystat equivalent).
            try {
                dst.setLastModified(srcF.lastModified())
            } catch (_: Exception) {
            }
            if (isCancelled(generation)) throw TransferCancelled(msgCancelled)
            // Verify the copy is complete (size) before destroying the
            // source; on a mismatch the cleanup below removes the partial
            // destination and the source survives (desktop L1634-1638).
            if (dst.length() != srcF.length()) throw TransferException(msgSizeMismatch)
            spec.journal?.record(
                milestone = TransferJournalMilestone.VERIFIED,
                destination = dst,
                destinationFingerprint = dst.journalFingerprint(),
            )
            Paths.forceUnlink(srcF)
            sourceRemoved = true
            spec.journal?.record(
                milestone = TransferJournalMilestone.SOURCE_REMOVED,
                destination = dst,
                bestEffort = true,
            )
            return dst.absolutePath
        } catch (e: Throwable) {
            try {
                ch.close()
            } catch (_: Exception) {
            }
            if (!sourceRemoved && srcF.exists()) {
                try {
                    if (dst.exists()) Paths.forceUnlink(dst)
                } catch (_: Exception) {
                }
            }
            throw e
        }
    }

    companion object {
        /** The desktop main window runs TransferManager(max_workers=2) (L2052). */
        const val WORKERS = 2
    }
}
