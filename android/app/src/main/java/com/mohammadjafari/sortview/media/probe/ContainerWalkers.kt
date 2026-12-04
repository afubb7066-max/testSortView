package com.mohammadjafari.sortview.media.probe

import com.mohammadjafari.sortview.media.MediaGroup
import java.io.File
import java.util.zip.ZipException
import java.util.zip.ZipFile
import kotlin.math.min

/**
 * Pure JVM structural container walkers (S22):
 * - [RiffWalker]: WebP & WAV RIFF chunk header/length validation.
 * - [Mp4AtomWalker]: top-level ISO BMFF box walk (32-bit, 64-bit largesize,
 *   size==0 to EOF); requires a `moov` box (handles moov at start/end and
 *   fragmented moov+moof MP4s).
 * - [ZipTailReader]: Quick EOCD + Central Directory check; Deep ZipFile CRC
 *   verification with strict Zip-bomb guards (max entries, max uncompressed
 *   bytes, max compression ratio, max elapsed time).
 * - [PdfStructureWalker]: `%PDF-` header check (missing -> DEFINITELY_CORRUPT)
 *   and `%%EOF` tail check (missing -> SUSPECT per R7).
 */
object RiffWalker {

    fun verify(src: ProbeSource, kind: MediaGroup, expectedForm: String): ProbeResult {
        val len = src.length
        if (len < 12L) {
            return ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.INVALID_RIFF_STRUCTURE)
        }
        val hdr = src.readBytesAt(0L, 12)
        if (hdr.size < 12) {
            return ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.INVALID_RIFF_STRUCTURE)
        }
        val tag = String(hdr, 0, 4, Charsets.US_ASCII)
        val riffSize = u32le(hdr, 4)
        val form = String(hdr, 8, 4, Charsets.US_ASCII)
        if (tag != "RIFF" || form != expectedForm || riffSize < 4L) {
            return ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.INVALID_RIFF_STRUCTURE)
        }
        // Truncated RIFF container: declared size extends beyond actual file length (allow 1-byte pad).
        if (riffSize + 8L > len + 1L) {
            return ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.INVALID_RIFF_STRUCTURE)
        }
        return ProbeResult(kind, IntegrityStatus.OK, ProbeReason.OK)
    }
}

object Mp4AtomWalker {

    private const val MAX_TOP_LEVEL_ATOMS = 10_000

    fun verify(src: ProbeSource, kind: MediaGroup): ProbeResult {
        val len = src.length
        if (len < 16L) {
            return ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.MP4_INVALID_ATOM)
        }
        var pos = 0L
        val hdr = ByteArray(16)
        var hasMoov = false
        var hasFtyp = false
        var atomCount = 0

        while (pos < len && atomCount < MAX_TOP_LEVEL_ATOMS) {
            if (pos + 8L > len) {
                // Allow harmless trailing zero-padding (<8 bytes) ONLY if we already saw valid moov.
                return if (hasMoov) {
                    ProbeResult(kind, IntegrityStatus.OK, ProbeReason.OK)
                } else {
                    ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.MP4_INVALID_ATOM)
                }
            }
            val n = src.readAt(pos, hdr, 0, min(16L, len - pos).toInt())
            if (n < 8) {
                return ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.MP4_INVALID_ATOM)
            }
            val size32 = u32be(hdr, 0)
            val boxType = String(hdr, 4, 4, Charsets.US_ASCII)
            val boxSize: Long = when {
                size32 == 0L -> len - pos // extends to EOF
                size32 == 1L -> {
                    if (n < 16) {
                        return ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.MP4_INVALID_ATOM)
                    }
                    val large = i64be(hdr, 8)
                    if (large < 16L) {
                        return ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.MP4_INVALID_ATOM)
                    }
                    large
                }
                size32 < 8L -> {
                    return ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.MP4_INVALID_ATOM)
                }
                else -> size32
            }

            if (pos + boxSize > len || pos + boxSize < pos) {
                return ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.MP4_INVALID_ATOM)
            }
            if (boxType == "ftyp") hasFtyp = true
            if (boxType == "moov") hasMoov = true

            pos += boxSize
            atomCount++
        }

        if (!hasFtyp && !hasMoov) {
            return ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.MP4_INVALID_ATOM)
        }
        if (!hasMoov) {
            return ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.MP4_MISSING_MOOV)
        }
        return ProbeResult(kind, IntegrityStatus.OK, ProbeReason.OK)
    }
}

object ZipTailReader {

    private const val EOCD_MIN_SIZE = 22
    private const val MAX_TAIL_WINDOW = 65_557 // 22 + 65535 max comment
    private const val MAX_DEEP_ENTRIES = 5_000
    private const val MAX_DEEP_UNCOMPRESSED_BYTES = 256L * 1024 * 1024
    private const val MAX_DEEP_RATIO = 100.0
    private const val MAX_DEEP_ELAPSED_MS = 10_000L
    private const val COPY_BUF_SIZE = 16 * 1024

    fun verify(src: ProbeSource, file: File?, kind: MediaGroup, depth: ProbeDepth): ProbeResult {
        val len = src.length
        if (len < EOCD_MIN_SIZE.toLong()) {
            return ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.ZIP_INVALID_STRUCTURE)
        }

        // 1. Quick: locate End Of Central Directory (PK\x05\x06) inside the tail window.
        val tailLen = min(len, MAX_TAIL_WINDOW.toLong()).toInt()
        val tailStart = len - tailLen
        val tail = src.readBytesAt(tailStart, tailLen)
        val eocdIdx = findEocdIndex(tail)
        if (eocdIdx < 0) {
            return ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.ZIP_INVALID_STRUCTURE)
        }
        val eocdOffset = tailStart + eocdIdx
        val totalEntries = ((tail[eocdIdx + 10].toInt() and 0xFF)) or
            ((tail[eocdIdx + 11].toInt() and 0xFF) shl 8)
        val cdSize = u32le(tail, eocdIdx + 12)
        val cdOffset = u32le(tail, eocdIdx + 16)

        // Allow ZIP64 sentinel values (0xFFFF / 0xFFFFFFFF) without false positives.
        val isZip64 = cdSize == 0xFFFFFFFFL || cdOffset == 0xFFFFFFFFL || totalEntries == 0xFFFF
        if (!isZip64) {
            if (cdOffset + cdSize > eocdOffset) {
                return ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.ZIP_INVALID_STRUCTURE)
            }
            if (totalEntries > 0) {
                val cdSig = src.readBytesAt(cdOffset, 4)
                if (cdSig.size < 4 ||
                    cdSig[0].toInt() != 0x50 || cdSig[1].toInt() != 0x4B ||
                    cdSig[2].toInt() != 0x01 || cdSig[3].toInt() != 0x02
                ) {
                    return ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.ZIP_INVALID_STRUCTURE)
                }
            }
        }

        if (depth == ProbeDepth.QUICK || file == null) {
            return ProbeResult(kind, IntegrityStatus.OK, ProbeReason.OK)
        }

        // 2. Deep: verify entries via ZipFile with strict Zip-bomb guards.
        return verifyDeepZip(file, kind)
    }

    private fun verifyDeepZip(file: File, kind: MediaGroup): ProbeResult {
        val startMs = System.currentTimeMillis()
        var entriesSeen = 0
        var totalUncompressed = 0L
        val buf = ByteArray(COPY_BUF_SIZE)
        try {
            ZipFile(file).use { zf ->
                val entries = zf.entries()
                while (entries.hasMoreElements()) {
                    entriesSeen++
                    if (entriesSeen > MAX_DEEP_ENTRIES) {
                        return ProbeResult(kind, IntegrityStatus.SUSPECT, ProbeReason.ZIP_BOMB_LIMIT)
                    }
                    if (System.currentTimeMillis() - startMs > MAX_DEEP_ELAPSED_MS) {
                        return ProbeResult(kind, IntegrityStatus.SUSPECT, ProbeReason.ZIP_BOMB_LIMIT)
                    }
                    val entry = entries.nextElement()
                    if (entry.isDirectory) continue
                    val compSize = entry.compressedSize
                    var entryBytes = 0L
                    zf.getInputStream(entry).use { input ->
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            entryBytes += n
                            totalUncompressed += n
                            if (totalUncompressed > MAX_DEEP_UNCOMPRESSED_BYTES) {
                                return ProbeResult(kind, IntegrityStatus.SUSPECT, ProbeReason.ZIP_BOMB_LIMIT)
                            }
                            if (compSize > 0L && entryBytes > 64L * 1024 &&
                                entryBytes.toDouble() / compSize.toDouble() > MAX_DEEP_RATIO
                            ) {
                                return ProbeResult(kind, IntegrityStatus.SUSPECT, ProbeReason.ZIP_BOMB_LIMIT)
                            }
                        }
                    }
                }
            }
            return ProbeResult(kind, IntegrityStatus.OK, ProbeReason.OK)
        } catch (_: ZipException) {
            return ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.ZIP_CRC_MISMATCH)
        } catch (_: Exception) {
            return ProbeResult(kind, IntegrityStatus.SUSPECT, ProbeReason.ZIP_CRC_MISMATCH)
        }
    }

    private fun findEocdIndex(tail: ByteArray): Int {
        var i = tail.size - EOCD_MIN_SIZE
        while (i >= 0) {
            if (tail[i].toInt() == 0x50 &&
                tail[i + 1].toInt() == 0x4B &&
                tail[i + 2].toInt() == 0x05 &&
                tail[i + 3].toInt() == 0x06
            ) {
                val commentLen = (tail[i + 20].toInt() and 0xFF) or
                    ((tail[i + 21].toInt() and 0xFF) shl 8)
                if (i + EOCD_MIN_SIZE + commentLen == tail.size) return i
            }
            i--
        }
        return -1
    }
}

object PdfStructureWalker {

    private const val TAIL_SCAN_BYTES = 2048

    fun verify(src: ProbeSource): ProbeResult {
        val len = src.length
        if (len < 8L) {
            return ProbeResult(MediaGroup.DOC, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.PDF_MISSING_HEADER)
        }
        val head = src.readBytesAt(0L, 16)
        val headStr = String(head, Charsets.US_ASCII)
        if (!headStr.startsWith("%PDF-")) {
            return ProbeResult(MediaGroup.DOC, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.PDF_MISSING_HEADER)
        }
        val tailLen = min(len, TAIL_SCAN_BYTES.toLong()).toInt()
        val tail = src.readBytesAt(len - tailLen, tailLen)
        val tailStr = String(tail, Charsets.ISO_8859_1)
        return if (tailStr.contains("%%EOF")) {
            ProbeResult(MediaGroup.DOC, IntegrityStatus.OK, ProbeReason.OK)
        } else {
            // Missing %%EOF alone is SUSPECT (some generators omit trailing marker or append bytes).
            ProbeResult(MediaGroup.DOC, IntegrityStatus.SUSPECT, ProbeReason.PDF_MISSING_EOF)
        }
    }
}
