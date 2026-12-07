package com.mohammadjafari.sortview.data.session

import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64
import java.util.LinkedHashMap
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Fingerprint captured when the user marks one file as reviewed. */
private data class ReviewedEntry(
    val path: String,
    val size: Long,
    val mtime: Long,
)

/**
 * Per-folder reviewed-file set. This deliberately does not share a file or
 * lifecycle with [FolderSessionStore]. Methods that may load or write the
 * TSV, including [isReviewed], must be called on an IO dispatcher.
 *
 * Paths are keys in an access-ordered map, so lookup is O(1). Reading a page
 * compares its current size/mtime with the saved fingerprint; a mismatch
 * lazily removes the stale mark. Mutations are coalesced and atomically
 * written to `filesDir/reviewed/<folderKey>.tsv` after a quiet interval.
 */
class ReviewedStore(
    filesDir: File,
    folderPath: String,
    volumeId: String,
    private val scope: CoroutineScope,
    private val maxEntries: Int = MAX_ENTRIES,
    private val debounceMillis: Long = DEBOUNCE_MS,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val file = File(
        File(filesDir, REVIEWED_DIRECTORY),
        "${FolderSessionStore.folderKey(volumeId, folderPath)}.tsv",
    )
    private val lock = ReentrantLock()
    private val diskLock = ReentrantLock()
    private val records = LinkedHashMap<String, ReviewedEntry>(16, 0.75f, true)
    private val flushSignals = Channel<Unit>(Channel.CONFLATED)

    private var loaded = false
    private var revision = 0L
    private var persistedRevision = 0L
    private var flushWorker: Job? = null

    init {
        require(maxEntries > 0) { "maxEntries must be positive" }
        require(debounceMillis > 0L) { "debounceMillis must be positive" }
    }

    /** Add or refresh a reviewed mark with the file's current fingerprint. */
    fun mark(path: String, size: Long, mtime: Long) {
        require(path.isNotBlank()) { "path must not be blank" }
        require(size >= 0L && mtime >= 0L) { "file fingerprint must be non-negative" }
        lock.withLock {
            ensureLoadedLocked()
            records[path] = ReviewedEntry(path, size, mtime)
            trimToCapacityLocked()
            markDirtyLocked()
        }
    }

    /** Remove a reviewed mark; callers use this for Undo. */
    fun unmark(path: String) {
        if (path.isBlank()) return
        lock.withLock {
            ensureLoadedLocked()
            if (records.remove(path) != null) markDirtyLocked()
        }
    }

    /**
     * Check one visible file against its current fingerprint. Stale entries
     * are removed here, not during ordinary folder scanning.
     */
    fun isReviewed(path: String, size: Long, mtime: Long): Boolean {
        if (path.isBlank() || size < 0L || mtime < 0L) return false
        return lock.withLock {
            ensureLoadedLocked()
            val saved = records[path] ?: return@withLock false
            if (saved.size != size || saved.mtime != mtime) {
                records.remove(path)
                markDirtyLocked()
                false
            } else {
                // The access-order lookup above moves this page to the newest position.
                markDirtyLocked()
                true
            }
        }
    }

    /** Remove records absent from a completed scan; do not call for partial scans. */
    fun pruneMissing(presentPaths: Set<String>): Int {
        val present = presentPaths.toHashSet()
        return lock.withLock {
            ensureLoadedLocked()
            var removed = 0
            val iterator = records.keys.iterator()
            while (iterator.hasNext()) {
                if (iterator.next() !in present) {
                    iterator.remove()
                    removed++
                }
            }
            if (removed > 0) markDirtyLocked()
            removed
        }
    }

    /** Remove every mark for this folder. */
    fun clear() {
        lock.withLock {
            ensureLoadedLocked()
            if (records.isNotEmpty()) {
                records.clear()
                markDirtyLocked()
            }
        }
    }

    /** Number of currently valid records, without changing their LRU order. */
    fun count(): Int = lock.withLock {
        ensureLoadedLocked()
        records.size
    }

    /** Snapshot marked paths without validating fingerprints or changing LRU order. */
    fun reviewedPaths(): Set<String> = lock.withLock {
        ensureLoadedLocked()
        records.keys.toSet()
    }

    /** Synchronously persist the latest snapshot. Returns false on an I/O error. */
    fun flush(): Boolean {
        while (true) {
            val snapshot = try {
                lock.withLock {
                    ensureLoadedLocked()
                    if (revision == persistedRevision) return true
                    Snapshot(revision, records.values.toList())
                }
            } catch (_: Exception) {
                return false
            }
            if (!persistSnapshot(snapshot)) return false
            if (lock.withLock { revision == persistedRevision }) return true
            // A concurrent page lookup or user action changed state while disk was written.
            // Loop so flush still guarantees the latest state is on disk when it returns.
        }
    }

    private fun ensureLoadedLocked() {
        if (loaded) return
        var needsRewrite = false
        if (file.isFile) {
            // TSV row order is LRU order (oldest first), so the on-disk record
            // remains exactly {path, size, mtime} while preserving recency.
            val decoded = LinkedHashMap<String, ReviewedEntry>(16, 0.75f, true)
            file.bufferedReader(StandardCharsets.UTF_8).useLines { lines ->
                lines.forEach { line ->
                    if (line.isBlank()) {
                        needsRewrite = true
                        return@forEach
                    }
                    val entry = decodeLine(line)
                    if (entry == null) {
                        needsRewrite = true
                    } else {
                        if (decoded.put(entry.path, entry) != null) needsRewrite = true
                        if (decoded.size > maxEntries) {
                            val eldest = decoded.entries.iterator()
                            eldest.next()
                            eldest.remove()
                            needsRewrite = true
                        }
                    }
                }
            }
            decoded.values.forEach { records[it.path] = it }
        }
        loaded = true
        if (needsRewrite) {
            revision++
            scheduleFlushLocked()
        }
    }

    private fun decodeLine(line: String): ReviewedEntry? {
        val fields = line.split('\t')
        if (fields.size != TSV_COLUMNS) return null
        return try {
            val path = String(Base64.getUrlDecoder().decode(fields[0]), StandardCharsets.UTF_8)
            val size = fields[1].toLongOrNull() ?: return null
            val mtime = fields[2].toLongOrNull() ?: return null
            if (path.isBlank() || size < 0L || mtime < 0L) return null
            ReviewedEntry(path, size, mtime)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun markDirtyLocked() {
        revision++
        scheduleFlushLocked()
    }

    /** One conflated worker resets its quiet-period timer instead of launching per-file jobs. */
    private fun scheduleFlushLocked() {
        flushSignals.trySend(Unit)
        if (flushWorker?.isActive == true) return
        flushWorker = scope.launch(ioDispatcher) {
            for (ignored in flushSignals) {
                while (withTimeoutOrNull(debounceMillis) { flushSignals.receive() } != null) {
                    // A new mutation arrived; restart the debounce interval.
                }
                flush()
            }
        }
    }

    private fun persistSnapshot(snapshot: Snapshot): Boolean = try {
        diskLock.withLock {
            val isCurrent = lock.withLock {
                snapshot.revision == revision && snapshot.revision != persistedRevision
            }
            if (isCurrent) {
                writeSnapshot(snapshot.entries)
                lock.withLock {
                    if (revision == snapshot.revision) persistedRevision = snapshot.revision
                }
            }
        }
        true
    } catch (_: Exception) {
        false
    }

    private fun writeSnapshot(entries: List<ReviewedEntry>) {
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, file.name + TEMP_SUFFIX)
        val output = FileOutputStream(temp)
        val writer = BufferedWriter(OutputStreamWriter(output, StandardCharsets.UTF_8))
        try {
            entries.forEach { entry ->
                val encodedPath = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(entry.path.toByteArray(StandardCharsets.UTF_8))
                writer.append(encodedPath)
                    .append('\t').append(entry.size.toString())
                    .append('\t').append(entry.mtime.toString())
                    .append('\n')
            }
            writer.flush()
            output.fd.sync()
        } finally {
            writer.close()
        }
        try {
            Files.move(
                temp.toPath(),
                file.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun trimToCapacityLocked() {
        while (records.size > maxEntries) {
            val eldest = records.entries.iterator()
            if (!eldest.hasNext()) return
            eldest.next()
            eldest.remove()
        }
    }

    private data class Snapshot(val revision: Long, val entries: List<ReviewedEntry>)

    companion object {
        const val MAX_ENTRIES = 50_000
        const val DEFAULT_DEBOUNCE_MS = 500L
        const val REVIEWED_DIRECTORY = "reviewed"
        private const val DEBOUNCE_MS = DEFAULT_DEBOUNCE_MS
        private const val TSV_COLUMNS = 3
        private const val TEMP_SUFFIX = ".tmp"
    }
}
