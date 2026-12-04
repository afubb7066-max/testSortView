package com.mohammadjafari.sortview.media.probe

import com.mohammadjafari.sortview.media.MediaGroup

/**
 * Pure JVM magic-byte sniffer & pre-check rules (S21, rule R7).
 *
 * Distinguishes:
 * - Zero-byte / all-zero binary files -> DEFINITELY_CORRUPT (only for known
 *   structured extensions; unknown extensions & .nomedia stay UNSUPPORTED).
 * - HTML / JSON / plain-text saved under a binary extension -> DEFINITELY_CORRUPT.
 * - Valid DIFFERENT binary format (e.g. PNG/WebP saved as .jpg) -> WRONG_EXTENSION
 *   (healthy + note, NEVER corrupt).
 */
object Sniffer {

    /** Extensions with mandatory binary headers where 0 bytes or all-zero header is impossible. */
    val KNOWN_STRUCTURED_EXTS: Set<String> = setOf(
        "jpg", "jpeg", "png", "webp", "bmp", "gif",
        "heic", "heif", "avif",
        "mp4", "m4v", "mov", "3gp", "mkv", "webm",
        "mp3", "m4a", "aac", "ogg", "wav", "flac",
        "pdf",
        "zip", "docx", "xlsx", "pptx", "epub", "apk",
    )

    /** Media/archive extensions where deep validation is not done or codec may be missing. */
    val UNSUPPORTED_OR_TYPE_ONLY_EXTS: Set<String> = setOf(
        "raw", "dng", "cr2", "nef", "arw",
        "avi", "wmv", "flv", "rmvb", "wma",
        "rar", "7z", "tar", "gz", "tgz",
    )

    private val ZIP_BASED_EXTS = setOf("zip", "docx", "xlsx", "pptx", "epub", "apk")
    private val MP4_FAMILY_EXTS = setOf("mp4", "m4v", "mov", "3gp", "m4a")
    private val HEIF_BRANDS = setOf("heic", "heix", "hevc", "hevx", "mif1", "msf1", "avif", "avis")

    /**
     * Identifies the real container/format from the leading bytes of a file.
     * Returns a canonical lowercase format tag ("jpeg", "png", "webp", "gif",
     * "bmp", "wav", "avi", "mp4", "heic", "mkv", "pdf", "zip", "ole", "mp3", "ogg",
     * "flac", "rar", "7z", "gz", "text_error") or null if unrecognized.
     */
    fun detectFormat(head: ByteArray): String? {
        if (head.size >= 3 && b(head, 0) == 0xFF && b(head, 1) == 0xD8 && b(head, 2) == 0xFF) return "jpeg"
        if (head.size >= 8 &&
            b(head, 0) == 0x89 && b(head, 1) == 0x50 && b(head, 2) == 0x4E && b(head, 3) == 0x47 &&
            b(head, 4) == 0x0D && b(head, 5) == 0x0A && b(head, 6) == 0x1A && b(head, 7) == 0x0A
        ) return "png"
        if (head.size >= 6) {
            val s6 = ascii(head, 0, 6)
            if (s6 == "GIF87a" || s6 == "GIF89a") return "gif"
        }
        if (head.size >= 12 && ascii(head, 0, 4) == "RF64" && ascii(head, 8, 4) == "WAVE") {
            return "wav"
        }
        if (head.size >= 12 && ascii(head, 0, 4) == "RIFF") {
            return when (ascii(head, 8, 4)) {
                "WEBP" -> "webp"
                "WAVE" -> "wav"
                "AVI " -> "avi"
                else -> "riff"
            }
        }
        if (head.size >= 2 && b(head, 0) == 0x42 && b(head, 1) == 0x4D) return "bmp"
        if (head.size >= 12 && ascii(head, 4, 4) == "ftyp") {
            val brand = ascii(head, 8, 4).lowercase()
            return if (brand in HEIF_BRANDS) "heic" else "mp4"
        }
        if (head.size >= 4 && b(head, 0) == 0x1A && b(head, 1) == 0x45 && b(head, 2) == 0xDF && b(head, 3) == 0xA3) {
            return "mkv"
        }
        if (head.size >= 5 && ascii(head, 0, 5) == "%PDF-") return "pdf"
        if (head.size >= 4 && b(head, 0) == 0x50 && b(head, 1) == 0x4B &&
            ((b(head, 2) == 0x03 && b(head, 3) == 0x04) || (b(head, 2) == 0x05 && b(head, 3) == 0x06))
        ) return "zip"
        // OLE2 Compound Binary (encrypted OOXML .docx/.xlsx/.pptx & legacy .doc/.xls/.ppt).
        if (head.size >= 8 &&
            b(head, 0) == 0xD0 && b(head, 1) == 0xCF && b(head, 2) == 0x11 && b(head, 3) == 0xE0 &&
            b(head, 4) == 0xA1 && b(head, 5) == 0xB1 && b(head, 6) == 0x1A && b(head, 7) == 0xE1
        ) return "ole"
        if (head.size >= 4 && ascii(head, 0, 4) == "OggS") return "ogg"
        if (head.size >= 4 && ascii(head, 0, 4) == "fLaC") return "flac"
        if (head.size >= 3 && ascii(head, 0, 3) == "ID3") return "mp3"
        if (head.size >= 2 && b(head, 0) == 0xFF && (b(head, 1) and 0xE0) == 0xE0) return "mp3"
        if (head.size >= 6 && ascii(head, 0, 4) == "Rar!") return "rar"
        if (head.size >= 6 && b(head, 0) == 0x37 && b(head, 1) == 0x7A && b(head, 2) == 0xBC &&
            b(head, 3) == 0xAF && b(head, 4) == 0x27 && b(head, 5) == 0x1C
        ) return "7z"
        if (head.size >= 2 && b(head, 0) == 0x1F && b(head, 1) == 0x8B) return "gz"
        // PDF 1.7 spec allows %PDF- anywhere within the first 1024 bytes (leading BOM/prefix bytes).
        if (head.size >= 5) {
            val pdfWindow = String(head, 0, minOf(head.size, 1024), Charsets.ISO_8859_1)
            if (pdfWindow.contains("%PDF-")) return "pdf"
        }
        if (looksLikeHtmlOrErrorText(head)) return "text_error"
        return null
    }

    /**
     * Runs universal R7 pre-checks (0 bytes, all-zero 4KB header, HTML/text
     * inside binary extension, and valid format mismatch). Returns a terminal
     * [ProbeResult] when decided, or null to proceed to format-specific walkers.
     */
    fun preCheck(extRaw: String, kind: MediaGroup, totalLength: Long, head: ByteArray): ProbeResult? {
        val ext = extRaw.lowercase()
        val isKnownStructured = ext in KNOWN_STRUCTURED_EXTS
        val isTypeOnly = ext in UNSUPPORTED_OR_TYPE_ONLY_EXTS

        // 1. Zero-byte check: DEFINITELY_CORRUPT only for known media/doc/archive formats.
        if (totalLength == 0L) {
            return if (isKnownStructured || isTypeOnly) {
                ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.ZERO_BYTES)
            } else {
                ProbeResult(kind, IntegrityStatus.UNSUPPORTED, ProbeReason.UNSUPPORTED_FORMAT)
            }
        }

        // 2. All-zero leading 4KB (or full file if <4KB): DEFINITELY_CORRUPT only for known structured formats.
        if (head.isNotEmpty() && isAllZero(head)) {
            return if (isKnownStructured) {
                ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.ALL_ZERO_HEADER)
            } else {
                ProbeResult(kind, IntegrityStatus.UNSUPPORTED, ProbeReason.UNSUPPORTED_FORMAT)
            }
        }

        val detected = detectFormat(head)

        // 3. HTML / JSON / plain-text saved under a binary structured extension (e.g. 404 page saved as .jpg / .mp4).
        // Never applied to text/vector formats like .svg or unsupported extensions (R7).
        if (detected == "text_error" && isKnownStructured) {
            return ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.HTML_OR_TEXT_IN_BINARY)
        }

        // 3b. Encrypted OOXML (.docx/.xlsx/.pptx) & legacy OLE2 containers use OLE2 magic
        // instead of ZIP headers; never classify them as corrupt ZIPs (rule R7).
        if (detected == "ole" && ext in ZIP_BASED_EXTS) {
            return ProbeResult(
                kind = kind,
                status = IntegrityStatus.UNSUPPORTED,
                reason = ProbeReason.UNSUPPORTED_FORMAT,
                detectedFormat = "ole",
            )
        }

        // 4. Valid DIFFERENT binary format -> WRONG_EXTENSION (healthy, never corrupt!).
        if (detected != null && detected != "text_error" && isKnownStructured && !matchesExtension(ext, detected)) {
            return ProbeResult(
                kind = kind,
                status = IntegrityStatus.WRONG_EXTENSION,
                reason = ProbeReason.WRONG_EXTENSION_DETECTED,
                detectedFormat = detected,
            )
        }

        // 5. Type-only / unsupported codec extensions (HEIC, RAW, AVI, RAR, 7z, ...).
        if (isTypeOnly || !isKnownStructured) {
            return ProbeResult(
                kind = kind,
                status = IntegrityStatus.UNSUPPORTED,
                reason = ProbeReason.UNSUPPORTED_FORMAT,
                detectedFormat = detected,
            )
        }

        return null
    }

    /** True when the detected magic format is legitimately expected for [ext]. */
    fun matchesExtension(ext: String, detected: String): Boolean = when (ext) {
        "jpg", "jpeg" -> detected == "jpeg"
        "png" -> detected == "png"
        "webp" -> detected == "webp"
        "gif" -> detected == "gif"
        "bmp" -> detected == "bmp"
        "heic", "heif", "avif" -> detected == "heic"
        "wav" -> detected == "wav"
        "pdf" -> detected == "pdf"
        "mkv", "webm" -> detected == "mkv"
        "ogg" -> detected == "ogg"
        "flac" -> detected == "flac"
        "mp3", "aac" -> detected == "mp3"
        in ZIP_BASED_EXTS -> detected == "zip"
        in MP4_FAMILY_EXTS -> detected == "mp4"
        else -> true
    }

    private fun isAllZero(bytes: ByteArray): Boolean {
        for (v in bytes) if (v.toInt() != 0) return false
        return true
    }

    private fun looksLikeHtmlOrErrorText(head: ByteArray): Boolean {
        val sampleLen = minOf(head.size, 512)
        if (sampleLen < 4) return false
        val trimmed = ascii(head, 0, sampleLen).trimStart()
        val lower = trimmed.lowercase()
        if (lower.startsWith("<!doctype") || lower.startsWith("<html") ||
            lower.startsWith("<?xml") || lower.startsWith("<head") ||
            lower.startsWith("http/1.") || lower.startsWith("http/2")
        ) return true
        // JSON error body (e.g. {"error": ...}) or pure ASCII error message
        if ((trimmed.startsWith("{") || trimmed.startsWith("[")) && isPrintableText(head, sampleLen)) {
            return true
        }
        return false
    }

    private fun isPrintableText(head: ByteArray, len: Int): Boolean {
        var printable = 0
        for (i in 0 until len) {
            val c = b(head, i)
            if (c == 0) return false
            if (c in 0x20..0x7E || c == 0x09 || c == 0x0A || c == 0x0D) printable++
        }
        return printable * 100 >= len * 95
    }

    private fun b(arr: ByteArray, i: Int): Int = arr[i].toInt() and 0xFF

    private fun ascii(arr: ByteArray, off: Int, len: Int): String =
        String(arr, off, minOf(len, arr.size - off), Charsets.US_ASCII)
}
