package com.mohammadjafari.sortview.media.probe

/**
 * Integrity verdict for one probed file (TODOLIST S19, phase 2 v1.7.0).
 *
 * The five values encode the anti-false-positive rules of R7 exactly:
 *  - [OK]: the probe found a structurally sound file.
 *  - [DEFINITELY_CORRUPT]: structural proof of damage (zero-byte media,
 *    all-zero mandatory header, impossible container math, truncated
 *    mandatory trailer). Decoder failures alone NEVER land here.
 *  - [SUSPECT]: strong hint of damage a safe verdict cannot confirm
 *    (PNG chunk CRC mismatch in Deep, impossible value at the tail).
 *    Never auto-transferred; the user decides in the "suspect" tab.
 *  - [WRONG_EXTENSION]: the bytes are a healthy file of a DIFFERENT known
 *    format than the extension claims (PNG named .jpg). Healthy by
 *    definition — reported as an annotation, never as corruption.
 *  - [UNSUPPORTED]: the format (or its decoder availability on this
 *    device) is outside the probe's jurisdiction — encrypted PDF, HEIC
 *    without a compatible decoder, RAR/7z deep checks. Never corruption.
 */
enum class IntegrityStatus {
    OK,
    DEFINITELY_CORRUPT,
    SUSPECT,
    WRONG_EXTENSION,
    UNSUPPORTED,
}

/**
 * Probe depth (TODOLIST format table). [QUICK] reads only signatures and
 * mandatory container headers — cheap enough to run automatically after a
 * folder scan (S28). [DEEP] additionally walks chunks/streams and CRCs —
 * manual trigger only, with explicit budgets (zip-bomb guard, R7).
 */
enum class ProbeDepth { QUICK, DEEP }

/**
 * Probe-relevant file buckets. Names mirror the MediaGroup values so the
 * S29 result filter (image/video/audio/doc/archive) maps 1:1; [UNKNOWN]
 * covers files without a probeable mandatory structure (text, code,
 * subtitles, unknown extensions) — they are never probed for corruption.
 */
enum class ProbeKind { IMAGE, VIDEO, AUDIO, DOC, ARCHIVE, OTHER, UNKNOWN }

/** Probe-wide constants; [PROBE_VERSION] keys the ProbeCache (S20). */
object ProbeContract {
    /**
     * Bump whenever probe logic, thresholds or verdict rules change, so
     * cached ProbeResults from older logic invalidate automatically.
     */
    const val PROBE_VERSION: Int = 1
}

/**
 * The result of probing ONE file. Deliberately carries NO size/mtime —
 * those live in ScanCache (S32 promotes them to FileMeta) so a probe
 * never re-stats a file the scanner already measured (R5).
 *
 * [reasonKey] is a stable, non-localized key ("zero_byte", "all_zero_4k",
 * "decoder_failed", "wrong_extension", "png_crc_mismatch", ...) that S29
 * maps to en/fa strings (R8). The invariant OK <=> no reasonKey is
 * enforced here so every future producer stays honest.
 */
data class ProbeResult(
    val kind: ProbeKind,
    val width: Int? = null,
    val height: Int? = null,
    val durationMs: Long? = null,
    val integrity: IntegrityStatus,
    val reasonKey: String? = null,
    val probeVersion: Int = ProbeContract.PROBE_VERSION,
) {
    init {
        require(width == null || width > 0) { "width must be positive (was $width)" }
        require(height == null || height > 0) { "height must be positive (was $height)" }
        require(durationMs == null || durationMs >= 0) { "durationMs must be >= 0 (was $durationMs)" }
        require(probeVersion > 0) { "probeVersion must be positive (was $probeVersion)" }
        if (integrity == IntegrityStatus.OK) {
            require(reasonKey == null) { "OK results carry no reasonKey (was $reasonKey)" }
        } else {
            require(!reasonKey.isNullOrBlank()) { "non-OK results need a reasonKey" }
        }
    }
}
