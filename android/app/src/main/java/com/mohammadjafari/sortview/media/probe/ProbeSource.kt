package com.mohammadjafari.sortview.media.probe

import java.io.File
import java.io.RandomAccessFile

/**
 * Random-access reader over ONE file's bytes — the single I/O seam every
 * sniffer and walker (S21-S24) works through. Probe logic stays backend
 * independent: java.io.File today, a SAF/ContentResolver descriptor later,
 * and plain in-memory bytes for fast JVM tests.
 *
 * readAt contract (both implementations, asserted by ProbeSourceTest):
 *  - offset < 0, len <= 0 or buf.size < len  -> IllegalArgumentException
 *  - offset >= length()                      -> -1 (nothing read, not an error)
 *  - otherwise fills buf[0, n) with the bytes at offset and returns n in
 *    1..len; n may be < len near EOF or on a short OS read, so callers
 *    loop until filled
 *  - no position is shared between calls: reads at different offsets
 *    never interfere
 *
 * Implementations are deliberately NOT thread-safe — one probe worker owns
 * one source; global parallelism is capped by the scanner's Semaphore(2)
 * (S27). If the file shrinks WHILE being probed, readAt may surface -1 or
 * a short count; the post-probe size/mtime re-check (S20/S26) discards the
 * result instead of caching it (R7).
 */
interface ProbeSource : AutoCloseable {

    /** Total byte length of the source at the moment of the call. */
    fun length(): Long

    /**
     * Reads up to [len] bytes starting at [offset] into [buf] at index 0.
     * Returns the number of bytes read (1..len) or -1 at/beyond EOF.
     */
    fun readAt(offset: Long, buf: ByteArray, len: Int): Int

    /** No-op by default so byte-backed sources need no cleanup. */
    override fun close() {}
}

/** Shared argument validation for every ProbeSource implementation. */
private fun validateReadArgs(offset: Long, buf: ByteArray, len: Int) {
    require(offset >= 0) { "offset must be >= 0 (was $offset)" }
    require(len > 0) { "len must be > 0 (was $len)" }
    require(buf.size >= len) { "buf.size (${buf.size}) must be >= len ($len)" }
}

/**
 * Looping read helper over [ProbeSource.readAt]: returns EXACTLY what the
 * source holds from [offset] up to [count] bytes, trimmed — a shorter
 * array near EOF, an empty one at/beyond EOF. Sniffers use it for one-shot
 * header peeks; walkers loop themselves to stay allocation-free.
 */
fun ProbeSource.readBytesAt(offset: Long, count: Int): ByteArray {
    require(count >= 0) { "count must be >= 0 (was $count)" }
    if (count == 0) return ByteArray(0)
    val buf = ByteArray(count)
    var filled = 0
    while (filled < count) {
        val n = readAt(offset + filled, buf, count - filled)
        if (n < 0) break
        filled += n
    }
    return if (filled == count) buf else buf.copyOf(filled)
}

/**
 * File-backed [ProbeSource]. Opens the file read-only immediately so a
 * missing path fails fast as an I/O error — probe callers surface that as
 * "could not probe", never as a corruption verdict (R7).
 */
class FileProbeSource(private val file: File) : ProbeSource {

    private val raf = RandomAccessFile(file, "r")
    private var closed = false

    @Synchronized
    override fun length(): Long {
        ensureOpen()
        return raf.length()
    }

    @Synchronized
    override fun readAt(offset: Long, buf: ByteArray, len: Int): Int {
        validateReadArgs(offset, buf, len)
        ensureOpen()
        if (offset >= raf.length()) return -1
        raf.seek(offset)
        return raf.read(buf, 0, len)
    }

    /** Idempotent; any use after the first close throws IllegalStateException. */
    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        raf.close()
    }

    private fun ensureOpen() {
        check(!closed) { "ProbeSource is closed: $file" }
    }
}

/**
 * In-memory [ProbeSource] — same contract as [FileProbeSource] at zero I/O
 * cost. This is what keeps the S21-S24 walker test suites pure-JVM fast.
 * [close] is an inherited no-op; the source stays usable afterwards.
 */
class ByteArrayProbeSource(private val bytes: ByteArray) : ProbeSource {

    override fun length(): Long = bytes.size.toLong()

    override fun readAt(offset: Long, buf: ByteArray, len: Int): Int {
        validateReadArgs(offset, buf, len)
        if (offset >= bytes.size) return -1
        // Safe downcast: offset < bytes.size <= Int.MAX_VALUE.
        val n = minOf(len.toLong(), bytes.size - offset).toInt()
        System.arraycopy(bytes, offset.toInt(), buf, 0, n)
        return n
    }
}
