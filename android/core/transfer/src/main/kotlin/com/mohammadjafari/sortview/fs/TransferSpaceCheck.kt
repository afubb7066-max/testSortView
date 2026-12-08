package com.mohammadjafari.sortview.fs

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * S15 — transfer-method-dependent free-space pre-check (TODOLIST S15, part 1).
 *
 * The engine already picks the strategy per file: same storage volume gets the
 * instant rename(2) path, cross-volume pairs get the verified copy+delete path.
 * The pre-check mirrors that split:
 *
 *  - Same volume  -> rename(2) allocates nothing new; no space check at all.
 *  - Cross volume -> the destination volume must hold the sum of the source
 *    sizes plus a safety margin, or the batch is refused BEFORE any file is
 *    touched (the acceptance criterion "انتقال به SD با فضای ناکافی ← خطای شفاف").
 *  - A failed / unavailable free-space read never blocks: the per-file size
 *    verification inside the engine stays the last line of defense, so a
 *    spurious 0 from FUSE cannot false-block a legitimate transfer.
 *
 * Pure JVM: [check] takes explicit sizes and does no I/O; the suspend [ensure]
 * wrapper stats the files on the injected IO dispatcher (rule R5 — no stat on
 * the Main thread). Batches always come from one displayed folder (feed or
 * grid), so the source volume is represented by the first file's parent.
 */
class TransferSpaceCheck(
    private val freeBytes: (File) -> Long = { it.usableSpace },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val marginBytes: Long = DEFAULT_MARGIN_BYTES,
) {

    /** Outcome of one pre-check; the UI maps it to a localized message. */
    sealed interface Result {
        /** Same storage volume: rename(2) needs no additional space. */
        data object Rename : Result

        /** Cross-volume copy with enough room: [neededBytes] includes the margin. */
        data class Copy(val neededBytes: Long, val freeBytes: Long) : Result

        /** Cross-volume copy refused: destination volume is too small. */
        data class Insufficient(val neededBytes: Long, val freeBytes: Long) : Result

        /** Free space could not be read; never blocks a transfer. */
        data object Unknown : Result
    }

    /** Sum of the given byte sizes; the caller adds [marginBytes] for copies. */
    fun requiredBytes(sizes: List<Long>): Long = sizes.fold(0L) { acc, s -> acc + maxOf(s, 0L) }

    /**
     * Pure decision over explicit sizes. [srcAnchor] is any file inside the
     * source volume; [dstDir] is the destination folder itself.
     */
    fun check(sizes: List<Long>, srcAnchor: File, dstDir: File): Result {
        if (Paths.sameStorageVolume(srcAnchor, dstDir)) return Result.Rename
        val free = try {
            freeBytes(dstDir)
        } catch (_: Exception) {
            return Result.Unknown
        }
        // usableSpace reports 0 when the volume cannot be stat'ed at all
        // (vanished SD card, restricted FUSE view) — treat as unknown, not
        // as "0 bytes free", to avoid a false block.
        if (free <= 0L) return Result.Unknown
        val needed = requiredBytes(sizes) + marginBytes
        return if (free >= needed) Result.Copy(needed, free) else Result.Insufficient(needed, free)
    }

    /**
     * Stats [paths] on IO and runs [check] against [dstDir]. Missing or
     * unreadable sources are skipped here — the engine reports them per
     * file with its own clear error — so the check only ever reflects the
     * bytes that would actually be copied.
     */
    suspend fun ensure(paths: List<String>, dstDir: String): Result = withContext(ioDispatcher) {
        val dst = File(dstDir)
        val sizes = mutableListOf<Long>()
        var anchor: File? = null
        for (path in paths) {
            val f = File(path)
            val size = try {
                if (f.isFile) f.length() else -1L
            } catch (_: Exception) {
                -1L
            }
            if (size < 0) continue
            sizes += size
            if (anchor == null) anchor = f.parentFile
        }
        check(sizes, anchor ?: dst, dst)
    }

    companion object {
        /**
         * Head-room beyond the exact byte sum: filesystem metadata, the
         * MediaStore index the refresh touches, and rounding drift on
         * FAT/exFAT volume reporting.
         */
        const val DEFAULT_MARGIN_BYTES: Long = 16L * 1024 * 1024
    }
}
