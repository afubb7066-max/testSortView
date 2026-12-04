package com.mohammadjafari.sortview.media.probe

import com.mohammadjafari.sortview.media.MediaGroup
import java.util.zip.CRC32
import kotlin.math.min

/**
 * Pure JVM structural walkers for JPEG and PNG (S22).
 *
 * - [JpegWalker]: walks JPEG marker segments through SOS and verifies an EOI
 *   (FF D9) exists after SOS. **Samsung/Google Motion Photos and MPF images**
 *   that append video/secondary data AFTER EOI are treated as healthy [OK].
 * - [PngWalker]: validates the 8-byte PNG signature, walks every chunk bound
 *   through IEND, and in [ProbeDepth.DEEP] verifies chunk CRC32 values
 *   (mismatch -> [IntegrityStatus.SUSPECT] per rule R7).
 */
/** Detailed JPEG walk verdict separating header corruption from missing-EOI-only files. */
internal data class JpegWalkOutcome(
    val result: ProbeResult,
    val missingEoiOnly: Boolean = false,
)

object JpegWalker {

    private const val SCAN_CHUNK_SIZE = 32 * 1024

    fun verify(src: ProbeSource): ProbeResult = verifyDetailed(src).result

    internal fun verifyDetailed(src: ProbeSource): JpegWalkOutcome {
        val len = src.length
        if (len < 4L) {
            return JpegWalkOutcome(
                ProbeResult(MediaGroup.IMAGE, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.TRUNCATED_JPEG),
            )
        }
        val soi = src.readBytesAt(0L, 2)
        if (soi.size < 2 || (soi[0].toInt() and 0xFF) != 0xFF || (soi[1].toInt() and 0xFF) != 0xD8) {
            return JpegWalkOutcome(
                ProbeResult(MediaGroup.IMAGE, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.TRUNCATED_JPEG),
            )
        }

        // Walk marker segments until SOS (0xDA) or EOI (0xD9).
        var pos = 2L
        val hdr = ByteArray(4)
        var reachedSos = false
        while (pos < len) {
            // Skip any fill 0xFF bytes before marker code.
            val b0 = readByte(src, pos)
            if (b0 != 0xFF) {
                // Corrupt marker alignment before SOS.
                return JpegWalkOutcome(
                    ProbeResult(MediaGroup.IMAGE, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.TRUNCATED_JPEG),
                )
            }
            var markerPos = pos + 1
            var marker = readByte(src, markerPos)
            while (marker == 0xFF && markerPos < len) {
                markerPos++
                marker = readByte(src, markerPos)
            }
            if (marker < 0) {
                return JpegWalkOutcome(
                    ProbeResult(MediaGroup.IMAGE, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.TRUNCATED_JPEG),
                )
            }
            pos = markerPos + 1

            // Standalone markers with no length field (TEM=0x01, RST0..7=0xD0..0xD7, SOI=0xD8, EOI=0xD9).
            if (marker == 0xD9) {
                return JpegWalkOutcome(ProbeResult(MediaGroup.IMAGE, IntegrityStatus.OK, ProbeReason.OK))
            }
            if (marker == 0x01 || marker in 0xD0..0xD8) continue

            // Variable-length segment: 2-byte big-endian length (includes the 2 length bytes).
            if (pos + 2 > len) {
                return JpegWalkOutcome(
                    ProbeResult(MediaGroup.IMAGE, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.TRUNCATED_JPEG),
                )
            }
            if (src.readAt(pos, hdr, 0, 2) < 2) {
                return JpegWalkOutcome(
                    ProbeResult(MediaGroup.IMAGE, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.TRUNCATED_JPEG),
                )
            }
            val segLen = u16be(hdr, 0)
            if (segLen < 2 || pos + segLen > len) {
                return JpegWalkOutcome(
                    ProbeResult(MediaGroup.IMAGE, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.TRUNCATED_JPEG),
                )
            }
            pos += segLen
            if (marker == 0xDA) {
                reachedSos = true
                break
            }
        }

        if (!reachedSos) {
            return JpegWalkOutcome(
                ProbeResult(MediaGroup.IMAGE, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.TRUNCATED_JPEG),
            )
        }

        // Fast-path check: EOI right at the end of the file (most normal JPEGs).
        if (len >= 2L) {
            val tail = src.readBytesAt(len - 2L, 2)
            if (tail.size == 2 && (tail[0].toInt() and 0xFF) == 0xFF && (tail[1].toInt() and 0xFF) == 0xD9) {
                return JpegWalkOutcome(ProbeResult(MediaGroup.IMAGE, IntegrityStatus.OK, ProbeReason.OK))
            }
        }

        // Motion Photo / MPF / trailing padding check: scan entropy-coded data
        // after SOS for an EOI marker (FF D9) anywhere before EOF.
        return if (containsEoiFrom(src, pos)) {
            JpegWalkOutcome(ProbeResult(MediaGroup.IMAGE, IntegrityStatus.OK, ProbeReason.OK))
        } else {
            JpegWalkOutcome(
                result = ProbeResult(MediaGroup.IMAGE, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.TRUNCATED_JPEG),
                missingEoiOnly = true,
            )
        }
    }

    private fun containsEoiFrom(src: ProbeSource, startOffset: Long): Boolean {
        val buf = ByteArray(SCAN_CHUNK_SIZE)
        var offset = startOffset
        var prevWasFF = false
        while (offset < src.length) {
            val n = src.readAt(offset, buf, 0, buf.size)
            if (n <= 0) break
            for (i in 0 until n) {
                val cur = buf[i].toInt() and 0xFF
                if (prevWasFF && cur == 0xD9) return true
                prevWasFF = (cur == 0xFF)
            }
            offset += n
        }
        return false
    }

    private fun readByte(src: ProbeSource, offset: Long): Int {
        if (offset >= src.length) return -1
        val one = ByteArray(1)
        return if (src.readAt(offset, one, 0, 1) == 1) (one[0].toInt() and 0xFF) else -1
    }
}

object PngWalker {

    private val PNG_SIG = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    )
    private const val MAX_CRC_CHUNK_BYTES = 64L * 1024 * 1024
    private const val CRC_BUF_SIZE = 32 * 1024

    fun verify(src: ProbeSource, depth: ProbeDepth): ProbeResult {
        val len = src.length
        if (len < 8L) {
            return ProbeResult(MediaGroup.IMAGE, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.INVALID_PNG_SIGNATURE)
        }
        val sig = src.readBytesAt(0L, 8)
        if (!sig.contentEquals(PNG_SIG)) {
            return ProbeResult(MediaGroup.IMAGE, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.INVALID_PNG_SIGNATURE)
        }

        var pos = 8L
        val chunkHdr = ByteArray(8)
        val crcBytes = ByteArray(4)
        var sawIhdr = false
        var sawIend = false
        var badCrc = false

        while (pos + 12L <= len) {
            if (src.readAt(pos, chunkHdr, 0, 8) < 8) {
                return ProbeResult(MediaGroup.IMAGE, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.MISSING_PNG_IEND)
            }
            val dataLen = u32be(chunkHdr, 0)
            val chunkType = String(chunkHdr, 4, 4, Charsets.US_ASCII)
            val nextPos = pos + 8L + dataLen + 4L
            if (dataLen > 0x7FFFFFFFL || nextPos > len || nextPos < pos) {
                return ProbeResult(MediaGroup.IMAGE, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.MISSING_PNG_IEND)
            }
            if (!sawIhdr) {
                if (chunkType != "IHDR") {
                    return ProbeResult(MediaGroup.IMAGE, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.INVALID_PNG_SIGNATURE)
                }
                sawIhdr = true
            }
            if (depth == ProbeDepth.DEEP && !badCrc && dataLen <= MAX_CRC_CHUNK_BYTES) {
                if (src.readAt(pos + 8L + dataLen, crcBytes, 0, 4) == 4) {
                    val expectedCrc = u32be(crcBytes, 0)
                    val actualCrc = computeChunkCrc(src, chunkHdr, pos + 8L, dataLen)
                    if (actualCrc != expectedCrc) badCrc = true
                }
            }
            pos = nextPos
            if (chunkType == "IEND") {
                sawIend = true
                break
            }
        }

        if (!sawIhdr || !sawIend) {
            return ProbeResult(MediaGroup.IMAGE, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.MISSING_PNG_IEND)
        }
        return if (badCrc) {
            ProbeResult(MediaGroup.IMAGE, IntegrityStatus.SUSPECT, ProbeReason.BAD_PNG_CRC)
        } else {
            ProbeResult(MediaGroup.IMAGE, IntegrityStatus.OK, ProbeReason.OK)
        }
    }

    private fun computeChunkCrc(src: ProbeSource, hdr: ByteArray, dataOffset: Long, dataLen: Long): Long {
        val crc = CRC32()
        crc.update(hdr, 4, 4) // 4-byte chunk type
        val buf = ByteArray(CRC_BUF_SIZE)
        var remaining = dataLen
        var off = dataOffset
        while (remaining > 0L) {
            val toRead = min(buf.size.toLong(), remaining).toInt()
            val n = src.readAt(off, buf, 0, toRead)
            if (n <= 0) break
            crc.update(buf, 0, n)
            off += n
            remaining -= n
        }
        return crc.value
    }
}
