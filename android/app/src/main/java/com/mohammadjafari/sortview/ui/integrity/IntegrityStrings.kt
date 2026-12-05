package com.mohammadjafari.sortview.ui.integrity

import androidx.annotation.StringRes
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.media.probe.ProbeReason
import java.util.Locale

/**
 * Pure mapping helpers between [ProbeReason] / [MediaGroup] / byte counts
 * and localized string resources for [CorruptFilesScreen] (S26).
 */
@StringRes
fun probeReasonStringRes(reason: ProbeReason): Int = when (reason) {
    ProbeReason.OK -> R.string.corrupt_reason_ok
    ProbeReason.ZERO_BYTES -> R.string.corrupt_reason_zero_bytes
    ProbeReason.ALL_ZERO_HEADER -> R.string.corrupt_reason_all_zero
    ProbeReason.HTML_OR_TEXT_IN_BINARY -> R.string.corrupt_reason_html_in_binary
    ProbeReason.TRUNCATED_JPEG -> R.string.corrupt_reason_truncated_jpeg
    ProbeReason.INVALID_PNG_SIGNATURE -> R.string.corrupt_reason_invalid_png
    ProbeReason.MISSING_PNG_IEND -> R.string.corrupt_reason_missing_png_iend
    ProbeReason.BAD_PNG_CRC -> R.string.corrupt_reason_bad_png_crc
    ProbeReason.INVALID_RIFF_STRUCTURE -> R.string.corrupt_reason_invalid_riff
    ProbeReason.MP4_MISSING_MOOV -> R.string.corrupt_reason_mp4_missing_moov
    ProbeReason.MP4_INVALID_ATOM -> R.string.corrupt_reason_mp4_invalid_atom
    ProbeReason.ZIP_INVALID_STRUCTURE -> R.string.corrupt_reason_zip_invalid
    ProbeReason.ZIP_CRC_MISMATCH -> R.string.corrupt_reason_zip_crc
    ProbeReason.ZIP_BOMB_LIMIT -> R.string.corrupt_reason_zip_bomb
    ProbeReason.PDF_MISSING_HEADER -> R.string.corrupt_reason_pdf_header
    ProbeReason.PDF_MISSING_EOF -> R.string.corrupt_reason_pdf_eof
    ProbeReason.PDF_RENDER_FAILED -> R.string.corrupt_reason_pdf_render
    ProbeReason.DECODE_FAILED -> R.string.corrupt_reason_decode_failed
    ProbeReason.CONTAINER_NO_TRACKS -> R.string.corrupt_reason_no_tracks
    ProbeReason.VIDEO_TRACK_MISSING -> R.string.corrupt_reason_video_track_missing
    ProbeReason.VIDEO_NO_SAMPLES -> R.string.corrupt_reason_video_no_samples
    ProbeReason.VIDEO_BLACK_FRAMES -> R.string.corrupt_reason_video_black_frames
    ProbeReason.VIDEO_CODEC_UNSUPPORTED -> R.string.corrupt_reason_video_codec_unsupported
    ProbeReason.VIDEO_CODEC_CHECK_UNAVAILABLE -> R.string.corrupt_reason_video_codec_check_unavailable
    ProbeReason.ZERO_DURATION -> R.string.corrupt_reason_zero_duration
    ProbeReason.WRONG_EXTENSION_DETECTED -> R.string.corrupt_reason_wrong_ext
    ProbeReason.UNSUPPORTED_FORMAT -> R.string.corrupt_reason_unsupported
    ProbeReason.PASSWORD_PROTECTED_PDF -> R.string.corrupt_reason_pdf_protected
    ProbeReason.UNREADABLE_FILE -> R.string.corrupt_reason_unreadable
}

/** Category filter bucket on the Corrupt Files screen. */
enum class IntegrityTypeFilter {
    ALL,
    IMAGE,
    VIDEO,
    AUDIO,
    DOC_ARCHIVE,
}

fun matchesTypeFilter(kind: MediaGroup, filter: IntegrityTypeFilter): Boolean = when (filter) {
    IntegrityTypeFilter.ALL -> true
    IntegrityTypeFilter.IMAGE -> kind == MediaGroup.IMAGE
    IntegrityTypeFilter.VIDEO -> kind == MediaGroup.VIDEO
    IntegrityTypeFilter.AUDIO -> kind == MediaGroup.AUDIO
    IntegrityTypeFilter.DOC_ARCHIVE -> kind == MediaGroup.DOC || kind == MediaGroup.ARCHIVE
}

fun formatByteSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}
