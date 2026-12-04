package com.mohammadjafari.sortview.media.probe

import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.min

/**
 * Random-access read-only source abstraction for structural walkers (S19).
 *
 * Walkers depend on [ProbeSource] rather than [File] directly so JVM tests
 * can run instantly against in-memory [ByteArrayProbeSource] fixtures and
 * future SAF / ParcelFileDescriptor sources plug in cleanly.
 */
interface ProbeSource : Closeable {
    val length: Long

    /**
     * Reads up to [len] bytes starting at [offset] into [buffer] at [dstOffset].
     * Returns the number of bytes actually read, or 0 at/past EOF.
     */
    fun readAt(offset: Long, buffer: ByteArray, dstOffset: Int = 0, len: Int = buffer.size - dstOffset): Int
}

/** Convenience helper reading up to [maxLen] bytes at [offset] into a freshly sized array. */
fun ProbeSource.readBytesAt(offset: Long, maxLen: Int): ByteArray {
    if (offset < 0L || offset >= length || maxLen <= 0) return ByteArray(0)
    val toRead = min(maxLen.toLong(), length - offset).toInt()
    val buf = ByteArray(toRead)
    var total = 0
    while (total < toRead) {
        val n = readAt(offset + total, buf, total, toRead - total)
        if (n <= 0) break
        total += n
    }
    return if (total == toRead) buf else buf.copyOf(total)
}

/** Reads an unsigned 16-bit big-endian integer from [b] at [off]. */
internal fun u16be(b: ByteArray, off: Int): Int =
    ((b[off].toInt() and 0xFF) shl 8) or (b[off + 1].toInt() and 0xFF)

/** Reads an unsigned 32-bit big-endian integer as Long from [b] at [off]. */
internal fun u32be(b: ByteArray, off: Int): Long =
    ((b[off].toLong() and 0xFF) shl 24) or
        ((b[off + 1].toLong() and 0xFF) shl 16) or
        ((b[off + 2].toLong() and 0xFF) shl 8) or
        (b[off + 3].toLong() and 0xFF)

/** Reads an unsigned 16-bit little-endian integer from [b] at [off]. */
internal fun u16le(b: ByteArray, off: Int): Int =
    (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8)

/** Reads an unsigned 32-bit little-endian integer as Long from [b] at [off]. */
internal fun u32le(b: ByteArray, off: Int): Long =
    (b[off].toLong() and 0xFF) or
        ((b[off + 1].toLong() and 0xFF) shl 8) or
        ((b[off + 2].toLong() and 0xFF) shl 16) or
        ((b[off + 3].toLong() and 0xFF) shl 24)

/** Reads a signed 32-bit little-endian integer from [b] at [off]. */
internal fun i32le(b: ByteArray, off: Int): Int =
    (b[off].toInt() and 0xFF) or
        ((b[off + 1].toInt() and 0xFF) shl 8) or
        ((b[off + 2].toInt() and 0xFF) shl 16) or
        ((b[off + 3].toInt() and 0xFF) shl 24)

/** Reads a 64-bit big-endian integer from [b] at [off]. */
internal fun i64be(b: ByteArray, off: Int): Long =
    (u32be(b, off) shl 32) or u32be(b, off + 4)

/** [ProbeSource] backed by a local [File] via [RandomAccessFile]. */
class FileProbeSource(file: File) : ProbeSource {
    private val raf = RandomAccessFile(file, "r")
    override val length: Long = raf.length()

    override fun readAt(offset: Long, buffer: ByteArray, dstOffset: Int, len: Int): Int {
        if (offset < 0L || offset >= length || len <= 0) return 0
        raf.seek(offset)
        val n = raf.read(buffer, dstOffset, len)
        return if (n < 0) 0 else n
    }

    override fun close() {
        raf.close()
    }
}

/** Pure in-memory [ProbeSource] for deterministic JVM tests. */
class ByteArrayProbeSource(private val data: ByteArray) : ProbeSource {
    override val length: Long = data.size.toLong()

    override fun readAt(offset: Long, buffer: ByteArray, dstOffset: Int, len: Int): Int {
        if (offset < 0L || offset >= length || len <= 0) return 0
        val count = min(len.toLong(), length - offset).toInt()
        System.arraycopy(data, offset.toInt(), buffer, dstOffset, count)
        return count
    }

    override fun close() {
        // Nothing to close.
    }
}
