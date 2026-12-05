package com.mohammadjafari.sortview.media.probe

import com.mohammadjafari.sortview.media.MediaGroup

/**
 * Classification of a file's structural/media integrity (rule R7).
 *
 * - [OK]: structure (and platform checks, if run) look healthy.
 * - [DEFINITELY_CORRUPT]: proven structural corruption with zero-false-positive
 *   evidence (0-byte media, truncated headers/containers, missing MP4 moov,
 *   HTML error page saved under a binary extension, unreadable ZIP EOCD).
 * - [SUSPECT]: ambiguous issue (decoder failure alone, missing video track or
 *   samples, consistently near-black decoded frames, unsupported/unavailable
 *   video decoder capability in deep mode, PNG CRC mismatch in deep mode, zero
 *   duration on non-empty media, missing PDF %%EOF). Shown unchecked
 *   by default so the user decides.
 * - [WRONG_EXTENSION]: healthy binary file whose real magic bytes belong to a
 *   different format (e.g. PNG/WebP saved as .jpg). Never treated as corrupt.
 * - [UNSUPPORTED]: format without a native verifier/decoder (HEIC without
 *   decoder, RAW/DNG, password-protected PDF, unknown extension, .nomedia).
 */
enum class IntegrityStatus {
    OK,
    DEFINITELY_CORRUPT,
    SUSPECT,
    WRONG_EXTENSION,
    UNSUPPORTED,
}

/** Quick = fast header/tail/container walk; Deep = thorough CRC / decode / sample walk. */
enum class ProbeDepth {
    QUICK,
    DEEP,
}

/** Machine-readable reason mapped to localized UI strings in IntegrityStrings.kt. */
enum class ProbeReason {
    OK,
    ZERO_BYTES,
    ALL_ZERO_HEADER,
    HTML_OR_TEXT_IN_BINARY,
    TRUNCATED_JPEG,
    INVALID_PNG_SIGNATURE,
    MISSING_PNG_IEND,
    BAD_PNG_CRC,
    INVALID_RIFF_STRUCTURE,
    MP4_MISSING_MOOV,
    MP4_INVALID_ATOM,
    ZIP_INVALID_STRUCTURE,
    ZIP_CRC_MISMATCH,
    ZIP_BOMB_LIMIT,
    PDF_MISSING_HEADER,
    PDF_MISSING_EOF,
    PDF_RENDER_FAILED,
    DECODE_FAILED,
    CONTAINER_NO_TRACKS,
    VIDEO_TRACK_MISSING,
    VIDEO_NO_SAMPLES,
    VIDEO_BLACK_FRAMES,
    VIDEO_CODEC_UNSUPPORTED,
    VIDEO_CODEC_CHECK_UNAVAILABLE,
    ZERO_DURATION,
    WRONG_EXTENSION_DETECTED,
    UNSUPPORTED_FORMAT,
    PASSWORD_PROTECTED_PDF,
    UNREADABLE_FILE,
}

/**
 * Unified output of [FileProbe]. Size and lastModified stay in FileMeta /
 * ScanCache (separation of concerns); ProbeResult holds only probed media
 * properties and integrity verdict.
 */
data class ProbeResult(
    val kind: MediaGroup,
    val status: IntegrityStatus,
    val reason: ProbeReason = ProbeReason.OK,
    val width: Int? = null,
    val height: Int? = null,
    val durationMs: Long? = null,
    val detectedFormat: String? = null,
    val probeVersion: Int = PROBE_VERSION,
)

/** Bump whenever structural or platform probe rules change to invalidate stale cache entries. */
const val PROBE_VERSION: Int = 8
