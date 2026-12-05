package com.mohammadjafari.sortview.media.probe

/** Luma summary for a bounded pixel sample from one decoded video frame. */
data class VideoFrameLumaMetrics(
    val sampledPixels: Int,
    val meanLuma: Double,
    val nearBlackFraction: Double,
)

/**
 * Returns true only when several decoded samples are consistently almost black.
 * This is a manual-review signal, never proof of corruption: intentionally dark
 * or blank videos remain possible and must stay in the SUSPECT bucket.
 */
fun allSampledVideoFramesNearBlack(frames: List<VideoFrameLumaMetrics>): Boolean {
    if (frames.size < MIN_BLACK_FRAME_SAMPLES) return false
    return frames.all { frame ->
        frame.sampledPixels >= MIN_FRAME_PIXELS &&
            frame.meanLuma.isFinite() && frame.meanLuma <= MAX_MEAN_LUMA &&
            frame.nearBlackFraction.isFinite() && frame.nearBlackFraction >= MIN_NEAR_BLACK_FRACTION
    }
}

private const val MIN_BLACK_FRAME_SAMPLES = 2
private const val MIN_FRAME_PIXELS = 64
private const val MAX_MEAN_LUMA = 8.0
private const val MIN_NEAR_BLACK_FRACTION = 0.995
