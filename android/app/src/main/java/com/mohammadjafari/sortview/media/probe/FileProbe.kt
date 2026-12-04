package com.mohammadjafari.sortview.media.probe

import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.media.groupForExtension
import java.io.File

/**
 * Unified single-file integrity & media probe (S23).
 *
 * Pipeline (strict R7 zero-false-positive policy):
 *  1. Optional [ProbeCache] lookup using (volumeId, canonicalPath, size, mtime, depth).
 *  2. Universal pre-checks via [Sniffer] (0-byte, all-zero header, HTML/text
 *     in binary extension, wrong extension).
 *  3. Pure structural walkers (JPEG, PNG, WebP/WAV RIFF, MP4/MOV/M4A atoms,
 *     ZIP/DOCX/XLSX/PPTX/EPUB/APK EOCD+CD/+Deep CRC, PDF header+%%EOF).
 *  4. Platform checks via [PlatformProbeDelegate] — decoder failures alone
 *     NEVER produce DEFINITELY_CORRUPT; they produce SUSPECT (or UNSUPPORTED
 *     for password-protected PDFs).
 *  5. Freshness re-check (`beforeSize == afterSize && beforeMtime == afterMtime`)
 *     before writing to [ProbeCache] so files modified mid-probe are never cached.
 */
class FileProbe(
    private val platform: PlatformProbeDelegate = DefaultAndroidProbeDelegate,
    private val cache: ProbeCache? = null,
) {
    fun probe(
        file: File,
        depth: ProbeDepth = ProbeDepth.QUICK,
        volumeId: String = "default",
    ): ProbeResult {
        val ext = file.extension.lowercase()
        val kind = groupForExtension(ext)
        if (!file.exists() || !file.isFile || !file.canRead()) {
            return ProbeResult(kind, IntegrityStatus.SUSPECT, ProbeReason.UNREADABLE_FILE)
        }

        val beforeSize = file.length()
        val beforeMtime = file.lastModified()
        val canonical = runCatching { file.canonicalPath }.getOrElse { file.absolutePath }
        val cacheKey = cache?.keyFor(volumeId, canonical, beforeSize, beforeMtime, depth)
        if (cacheKey != null) {
            cache.get(cacheKey)?.let { return it }
        }

        val result = try {
            FileProbeSource(file).use { src ->
                probeSource(src, ext, kind, depth, file)
            }
        } catch (_: Throwable) {
            ProbeResult(kind, IntegrityStatus.SUSPECT, ProbeReason.UNREADABLE_FILE)
        }

        // Freshness guard (S20): cache ONLY if file size & mtime did not change during probe.
        if (cacheKey != null && file.length() == beforeSize && file.lastModified() == beforeMtime) {
            cache.put(cacheKey, result)
        }
        return result
    }

    /** Pure source-level probe usable in JVM tests without touching the filesystem. */
    fun probeSource(
        src: ProbeSource,
        extRaw: String,
        kind: MediaGroup = groupForExtension(extRaw),
        depth: ProbeDepth = ProbeDepth.QUICK,
        file: File? = null,
    ): ProbeResult {
        val ext = extRaw.lowercase().removePrefix(".")
        val head = src.readBytesAt(0L, HEAD_PEEK_BYTES)

        // Step 1: Universal Sniffer pre-checks.
        Sniffer.preCheck(ext, kind, src.length, head)?.let { return it }

        // Step 2: Format-specific structural walkers.
        if (ext == "jpg" || ext == "jpeg") {
            val walk = JpegWalker.verifyDetailed(src)
            if (walk.missingEoiOnly && file != null) {
                // Rare valid JPEGs omit trailing FF D9 (EOI). On API 28+ (ImageDecoder with
                // OnPartialImageListener), confirm with a real downscaled decode before deciding:
                // - Complete non-partial decode -> downgrade to SUSPECT (never auto-selected).
                // - Partial/failed decode, or API 26-27 (checkedCompleteDecode == false) -> DEFINITELY_CORRUPT.
                val decoded = platform.probeImage(file, ProbeDepth.DEEP)
                return if (decoded.checkedCompleteDecode && decoded.ok && !decoded.partialOrFailed) {
                    ProbeResult(
                        kind = MediaGroup.IMAGE,
                        status = IntegrityStatus.SUSPECT,
                        reason = ProbeReason.TRUNCATED_JPEG,
                        width = decoded.width,
                        height = decoded.height,
                    )
                } else {
                    walk.result
                }
            }
            if (walk.result.status == IntegrityStatus.DEFINITELY_CORRUPT) return walk.result
            return if (file == null) walk.result else runPlatformStage(file, ext, kind, depth, walk.result)
        }

        val structural = when (ext) {
            "png" -> PngWalker.verify(src, depth)
            "webp" -> RiffWalker.verify(src, MediaGroup.IMAGE, "WEBP")
            "heic", "heif", "avif" -> HeifAtomWalker.verify(src)
            "wav" -> RiffWalker.verify(src, MediaGroup.AUDIO, "WAVE")
            "mp4", "m4v", "mov", "3gp", "m4a" -> Mp4AtomWalker.verify(src, kind)
            "zip", "docx", "xlsx", "pptx", "epub", "apk" -> ZipTailReader.verify(src, file, kind, depth)
            "pdf" -> PdfStructureWalker.verify(src)
            "gif" -> verifyGif(src)
            "bmp" -> verifyBmp(src)
            "mkv", "webm" -> verifyEbmlHead(head, kind)
            "ogg" -> verifyMagicHead(head, "OggS", kind)
            "flac" -> verifyMagicHead(head, "fLaC", kind)
            "mp3", "aac" -> verifyMp3OrAac(head, kind)
            else -> ProbeResult(kind, IntegrityStatus.UNSUPPORTED, ProbeReason.UNSUPPORTED_FORMAT)
        }

        if (structural.status == IntegrityStatus.DEFINITELY_CORRUPT ||
            structural.status == IntegrityStatus.UNSUPPORTED ||
            structural.status == IntegrityStatus.WRONG_EXTENSION
        ) {
            return structural
        }

        // Step 3: Optional Android framework verification when a File is available.
        if (file == null) return structural
        return runPlatformStage(file, ext, kind, depth, structural)
    }

    private fun runPlatformStage(
        file: File,
        ext: String,
        kind: MediaGroup,
        depth: ProbeDepth,
        structural: ProbeResult,
    ): ProbeResult {
        return when {
            ext in setOf("jpg", "jpeg", "png", "webp", "bmp", "gif", "heic", "heif", "avif") -> {
                val img = platform.probeImage(file, depth)
                if (img.ok) {
                    structural.copy(width = img.width, height = img.height)
                } else {
                    // Decoder failure alone NEVER upgrades to DEFINITELY_CORRUPT (R7).
                    ProbeResult(
                        kind = MediaGroup.IMAGE,
                        status = IntegrityStatus.SUSPECT,
                        reason = ProbeReason.DECODE_FAILED,
                        width = img.width,
                        height = img.height,
                    )
                }
            }
            ext in setOf("mp4", "m4v", "mov", "3gp", "mkv", "webm") -> {
                val vid = platform.probeVideo(file, depth)
                if (vid.ok) {
                    structural.copy(width = vid.width, height = vid.height, durationMs = vid.durationMs)
                } else {
                    ProbeResult(
                        kind = MediaGroup.VIDEO,
                        status = IntegrityStatus.SUSPECT,
                        reason = vid.reason,
                        width = vid.width,
                        height = vid.height,
                        durationMs = vid.durationMs,
                    )
                }
            }
            ext in setOf("mp3", "m4a", "aac", "ogg", "wav", "flac") -> {
                val aud = platform.probeAudio(file)
                if (aud.ok) {
                    structural.copy(durationMs = aud.durationMs)
                } else {
                    ProbeResult(
                        kind = MediaGroup.AUDIO,
                        status = IntegrityStatus.SUSPECT,
                        reason = aud.reason,
                        durationMs = aud.durationMs,
                    )
                }
            }
            ext == "pdf" -> {
                when (platform.probePdf(file, depth)) {
                    PdfPlatformOutcome.OK -> structural
                    PdfPlatformOutcome.PASSWORD_PROTECTED ->
                        ProbeResult(MediaGroup.DOC, IntegrityStatus.UNSUPPORTED, ProbeReason.PASSWORD_PROTECTED_PDF)
                    PdfPlatformOutcome.RENDER_FAILED ->
                        ProbeResult(MediaGroup.DOC, IntegrityStatus.SUSPECT, ProbeReason.PDF_RENDER_FAILED)
                }
            }
            else -> structural
        }
    }

    private fun verifyGif(src: ProbeSource): ProbeResult {
        if (src.length < 14L) {
            return ProbeResult(MediaGroup.IMAGE, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.DECODE_FAILED)
        }
        val hdr = src.readBytesAt(0L, 13)
        if (hdr.size < 13) {
            return ProbeResult(MediaGroup.IMAGE, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.DECODE_FAILED)
        }
        val sig = String(hdr, 0, 6, Charsets.US_ASCII)
        if (sig != "GIF87a" && sig != "GIF89a") {
            return ProbeResult(MediaGroup.IMAGE, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.DECODE_FAILED)
        }
        val width = u16le(hdr, 6)
        val height = u16le(hdr, 8)
        if (width == 0 || height == 0) {
            return ProbeResult(MediaGroup.IMAGE, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.DECODE_FAILED)
        }
        val packed = hdr[10].toInt() and 0xFF
        val hasGct = (packed and 0x80) != 0
        val gctBytes = if (hasGct) 3L * (1L shl ((packed and 0x07) + 1)) else 0L
        if (13L + gctBytes >= src.length) {
            return ProbeResult(MediaGroup.IMAGE, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.DECODE_FAILED)
        }
        // Check last 64 bytes for GIF trailer (0x3B); missing trailer alone is SUSPECT (not DEFINITELY_CORRUPT, R7).
        val tailLen = minOf(src.length - (13L + gctBytes), 64L).toInt()
        val tail = src.readBytesAt(src.length - tailLen, tailLen)
        val hasTrailer = tail.any { (it.toInt() and 0xFF) == 0x3B }
        return if (hasTrailer) {
            ProbeResult(MediaGroup.IMAGE, IntegrityStatus.OK, ProbeReason.OK)
        } else {
            ProbeResult(MediaGroup.IMAGE, IntegrityStatus.SUSPECT, ProbeReason.DECODE_FAILED)
        }
    }

    private fun verifyBmp(src: ProbeSource): ProbeResult {
        if (src.length < 26L) {
            return ProbeResult(MediaGroup.IMAGE, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.DECODE_FAILED)
        }
        val hdr = src.readBytesAt(0L, 54)
        if (hdr.size < 26 || hdr[0] != 0x42.toByte() || hdr[1] != 0x4D.toByte()) {
            return ProbeResult(MediaGroup.IMAGE, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.DECODE_FAILED)
        }
        // Ignore bfSize (offset 2..5) because many valid BMP writers leave it 0 or inaccurate (R7).
        val bfOffBits = u32le(hdr, 10)
        val dibSize = u32le(hdr, 14)
        if (dibSize < 12L || dibSize > 256L || 14L + dibSize > src.length) {
            return ProbeResult(MediaGroup.IMAGE, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.DECODE_FAILED)
        }
        if (bfOffBits > src.length) {
            return ProbeResult(MediaGroup.IMAGE, IntegrityStatus.SUSPECT, ProbeReason.DECODE_FAILED)
        }
        if (dibSize >= 40L && hdr.size >= 34) {
            val width = i32le(hdr, 18)
            val height = i32le(hdr, 22)
            val bitCount = u16le(hdr, 28)
            val compression = u32le(hdr, 30)
            if (width <= 0 || height == 0) {
                return ProbeResult(MediaGroup.IMAGE, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.DECODE_FAILED)
            }
            if (compression == 0L && bitCount in setOf(1, 4, 8, 16, 24, 32)) {
                val rowBytes = ((width.toLong() * bitCount.toLong() + 31L) / 32L) * 4L
                val absH = kotlin.math.abs(height.toLong())
                if (rowBytes > 0L && absH <= Long.MAX_VALUE / rowBytes) {
                    val expectedPixels = rowBytes * absH
                    val pixelStart = if (bfOffBits in (14L + dibSize)..src.length) bfOffBits else 14L + dibSize
                    if (pixelStart + expectedPixels > src.length) {
                        return ProbeResult(MediaGroup.IMAGE, IntegrityStatus.SUSPECT, ProbeReason.DECODE_FAILED)
                    }
                }
            }
        } else if (dibSize == 12L) {
            val width = u16le(hdr, 18)
            val height = u16le(hdr, 20)
            if (width == 0 || height == 0) {
                return ProbeResult(MediaGroup.IMAGE, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.DECODE_FAILED)
            }
        }
        return ProbeResult(MediaGroup.IMAGE, IntegrityStatus.OK, ProbeReason.OK)
    }

    private fun verifyEbmlHead(head: ByteArray, kind: MediaGroup): ProbeResult {
        val valid = head.size >= 4 &&
            (head[0].toInt() and 0xFF) == 0x1A &&
            (head[1].toInt() and 0xFF) == 0x45 &&
            (head[2].toInt() and 0xFF) == 0xDF &&
            (head[3].toInt() and 0xFF) == 0xA3
        return if (valid) {
            ProbeResult(kind, IntegrityStatus.OK, ProbeReason.OK)
        } else {
            ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.MP4_INVALID_ATOM)
        }
    }

    private fun verifyMagicHead(head: ByteArray, expected: String, kind: MediaGroup): ProbeResult {
        val ok = head.size >= expected.length &&
            String(head, 0, expected.length, Charsets.US_ASCII) == expected
        return if (ok) {
            ProbeResult(kind, IntegrityStatus.OK, ProbeReason.OK)
        } else {
            ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.DECODE_FAILED)
        }
    }

    private fun verifyMp3OrAac(head: ByteArray, kind: MediaGroup): ProbeResult {
        val hasId3 = head.size >= 3 && String(head, 0, 3, Charsets.US_ASCII) == "ID3"
        val hasSync = head.size >= 2 && (head[0].toInt() and 0xFF) == 0xFF &&
            ((head[1].toInt() and 0xE0) == 0xE0)
        return if (hasId3 || hasSync) {
            ProbeResult(kind, IntegrityStatus.OK, ProbeReason.OK)
        } else {
            // MP3 streams occasionally begin with leading padding/tags; mark SUSPECT rather than DEFINITELY_CORRUPT.
            ProbeResult(kind, IntegrityStatus.SUSPECT, ProbeReason.DECODE_FAILED)
        }
    }

    companion object {
        private const val HEAD_PEEK_BYTES = 4096
    }
}
