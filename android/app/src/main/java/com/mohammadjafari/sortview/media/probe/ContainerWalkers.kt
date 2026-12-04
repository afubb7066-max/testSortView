package com.mohammadjafari.sortview.media.probe

import com.mohammadjafari.sortview.media.MediaGroup
import kotlin.math.min

/**
 * Pure JVM structural container walkers (S22 / v1.6.2 R7 hardening):
 * - [RiffWalker]: WebP & WAV RIFF chunk header/length validation (allows
 *   streaming/recorder WAV headers with riffSize == 0 or 0xFFFFFFFF).
 * - [Mp4AtomWalker]: top-level ISO BMFF box walk (32-bit, 64-bit largesize,
 *   size==0 to EOF); tolerates trailing data / camera trailers after a
 *   complete `moov` while still flagging truncated `mdat`/`moov`/`moof` boxes.
 * - [PdfStructureWalker]: `%PDF-` header search within the first 1024 bytes
 *   (per PDF 1.7 spec) and `%%EOF` tail check (missing -> SUSPECT per R7).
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
        // EBU Tech 3306 RF64 (>4 GB broadcast WAV) uses "RF64" + 0xFFFFFFFF + "WAVE" (rule R7).
        if (expectedForm == "WAVE" && tag == "RF64" && form == "WAVE") {
            return ProbeResult(kind, IntegrityStatus.OK, ProbeReason.OK)
        }
        if (tag != "RIFF" || form != expectedForm) {
            return ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.INVALID_RIFF_STRUCTURE)
        }
        // Streaming / non-seekable WAV writers (ffmpeg pipe, voice recorders)
        // commonly leave riffSize unset as 0 or 0xFFFFFFFF (rule R7).
        if (expectedForm == "WAVE" && (riffSize == 0L || riffSize == 0xFFFFFFFFL)) {
            return ProbeResult(kind, IntegrityStatus.OK, ProbeReason.OK)
        }
        // Truncated RIFF container: declared size extends beyond actual file length (allow 1-byte pad).
        if (riffSize < 4L || riffSize + 8L > len + 1L) {
            return ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.INVALID_RIFF_STRUCTURE)
        }
        return ProbeResult(kind, IntegrityStatus.OK, ProbeReason.OK)
    }
}

object Mp4AtomWalker {

    private const val MAX_TOP_LEVEL_ATOMS = 10_000
    private val CRITICAL_MEDIA_BOXES = setOf("mdat", "moov", "moof")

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
                // Allow harmless trailing bytes (<8 bytes) once a complete moov was seen.
                return if (hasMoov) {
                    ProbeResult(kind, IntegrityStatus.OK, ProbeReason.OK)
                } else {
                    ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.MP4_INVALID_ATOM)
                }
            }
            val n = src.readAt(pos, hdr, 0, min(16L, len - pos).toInt())
            if (n < 8) {
                return if (hasMoov) {
                    ProbeResult(kind, IntegrityStatus.OK, ProbeReason.OK)
                } else {
                    ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.MP4_INVALID_ATOM)
                }
            }

            val validFourCc = isPrintableFourCc(hdr, 4)
            if (!validFourCc) {
                // Non-ASCII fourcc after a complete moov is trailing metadata/trailer (e.g. Samsung SEFT / random pad).
                return if (hasMoov) {
                    ProbeResult(kind, IntegrityStatus.OK, ProbeReason.OK)
                } else {
                    ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.MP4_INVALID_ATOM)
                }
            }

            val size32 = u32be(hdr, 0)
            val boxType = String(hdr, 4, 4, Charsets.US_ASCII)
            val isCriticalBox = boxType in CRITICAL_MEDIA_BOXES

            val boxSize: Long = when {
                size32 == 0L -> len - pos // extends to EOF
                size32 == 1L -> {
                    if (n < 16) {
                        return trailingOrCorrupt(kind, hasMoov, isCriticalBox)
                    }
                    val large = i64be(hdr, 8)
                    if (large < 16L) {
                        return trailingOrCorrupt(kind, hasMoov, isCriticalBox)
                    }
                    large
                }
                size32 < 8L -> {
                    return trailingOrCorrupt(kind, hasMoov, isCriticalBox)
                }
                else -> size32
            }

            if (pos + boxSize > len || pos + boxSize < pos) {
                // Truncated mdat/moov/moof is ALWAYS DEFINITELY_CORRUPT; unknown trailing trailer after moov -> OK.
                return trailingOrCorrupt(kind, hasMoov, isCriticalBox)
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

    private fun trailingOrCorrupt(
        kind: MediaGroup,
        hasMoov: Boolean,
        isCriticalBox: Boolean,
    ): ProbeResult {
        return if (hasMoov && !isCriticalBox) {
            ProbeResult(kind, IntegrityStatus.OK, ProbeReason.OK)
        } else {
            ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.MP4_INVALID_ATOM)
        }
    }

    private fun isPrintableFourCc(buf: ByteArray, offset: Int): Boolean {
        for (i in offset until offset + 4) {
            val c = buf[i].toInt() and 0xFF
            if (c !in 0x20..0x7E) return false
        }
        return true
    }
}

object PdfStructureWalker {

    private const val HEADER_SCAN_BYTES = 1024
    private const val TAIL_SCAN_BYTES = 2048

    fun verify(src: ProbeSource): ProbeResult {
        val len = src.length
        if (len < 8L) {
            return ProbeResult(MediaGroup.DOC, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.PDF_MISSING_HEADER)
        }
        val headLen = min(len, HEADER_SCAN_BYTES.toLong()).toInt()
        val head = src.readBytesAt(0L, headLen)
        val headStr = String(head, Charsets.ISO_8859_1)
        val pdfIdx = headStr.indexOf("%PDF-")
        if (pdfIdx < 0) {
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
