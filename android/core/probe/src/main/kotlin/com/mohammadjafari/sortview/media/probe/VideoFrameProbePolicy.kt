package com.mohammadjafari.sortview.media.probe

/**
 * Deep video-frame check decision based on the decoder capabilities reported by
 * the current device. A skipped capability check must not be confused with a
 * successful decode: unsupported or unavailable codec information is surfaced as
 * a manual-review SUSPECT by the Android adapter, never as corruption.
 */
enum class DeepVideoFrameProbeDecision {
    /** Quick mode, HDR, or no readable sample: the frame check is intentionally skipped. */
    SKIP,

    /** The device reports a decoder for this MIME, so Deep may sample frames. */
    SAMPLE_FRAMES,

    /** A readable video sample exists, but the device reports no decoder for its MIME. */
    UNSUPPORTED_CODEC,

    /** The MIME or decoder-capability list could not be determined reliably. */
    CODEC_CHECK_UNAVAILABLE,
}

/** Pure policy used by the Android adapter and JVM regression tests. */
fun deepVideoFrameProbeDecision(
    depth: ProbeDepth,
    hasReadableSample: Boolean,
    videoMime: String?,
    isHdrVideo: Boolean,
    supportedVideoMimes: Set<String>?,
): DeepVideoFrameProbeDecision {
    if (depth != ProbeDepth.DEEP || !hasReadableSample || isHdrVideo) {
        return DeepVideoFrameProbeDecision.SKIP
    }

    val mime = videoMime?.trim()?.lowercase()
    if (mime.isNullOrEmpty() || !mime.startsWith("video/")) {
        return DeepVideoFrameProbeDecision.CODEC_CHECK_UNAVAILABLE
    }

    val supported = supportedVideoMimes
        ?: return DeepVideoFrameProbeDecision.CODEC_CHECK_UNAVAILABLE

    return if (mime in supported) {
        DeepVideoFrameProbeDecision.SAMPLE_FRAMES
    } else {
        DeepVideoFrameProbeDecision.UNSUPPORTED_CODEC
    }
}
