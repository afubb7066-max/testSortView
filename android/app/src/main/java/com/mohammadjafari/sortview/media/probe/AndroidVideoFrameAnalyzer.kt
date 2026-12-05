package com.mohammadjafari.sortview.media.probe

import android.graphics.Bitmap

/** Samples at most a 32×32 grid, so cost stays bounded even for 8K video frames. */
internal fun Bitmap.sampleVideoLuma(): VideoFrameLumaMetrics {
    if (width <= 0 || height <= 0) return VideoFrameLumaMetrics(0, Double.NaN, Double.NaN)
    val gridWidth = minOf(32, width)
    val gridHeight = minOf(32, height)
    var totalLuma = 0.0
    var nearBlack = 0
    var sampled = 0
    for (gy in 0 until gridHeight) {
        val y = (((gy + 0.5) * height) / gridHeight).toInt().coerceIn(0, height - 1)
        for (gx in 0 until gridWidth) {
            val x = (((gx + 0.5) * width) / gridWidth).toInt().coerceIn(0, width - 1)
            val pixel = getPixel(x, y)
            val alpha = (pixel ushr 24) and 0xFF
            val red = (pixel ushr 16) and 0xFF
            val green = (pixel ushr 8) and 0xFF
            val blue = pixel and 0xFF
            val luma = (0.2126 * red + 0.7152 * green + 0.0722 * blue) * alpha / 255.0
            totalLuma += luma
            if (luma <= NEAR_BLACK_LUMA) nearBlack++
            sampled++
        }
    }
    return VideoFrameLumaMetrics(
        sampledPixels = sampled,
        meanLuma = totalLuma / sampled,
        nearBlackFraction = nearBlack.toDouble() / sampled,
    )
}

private const val NEAR_BLACK_LUMA = 12.0
