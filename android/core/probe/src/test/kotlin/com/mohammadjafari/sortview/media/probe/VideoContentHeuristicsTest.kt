package com.mohammadjafari.sortview.media.probe

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoContentHeuristicsTest {

    private fun frame(mean: Double, darkFraction: Double, pixels: Int = 1024) =
        VideoFrameLumaMetrics(pixels, mean, darkFraction)

    @Test
    fun onlySeveralConsistentlyNearBlackFramesAreFlagged() {
        assertTrue(
            allSampledVideoFramesNearBlack(
                listOf(frame(0.8, 1.0), frame(2.0, 0.999), frame(4.0, 0.996)),
            ),
        )
    }

    @Test
    fun brightOrMeaningfullyVariedFramePreventsBlackVideoFlag() {
        assertFalse(
            allSampledVideoFramesNearBlack(
                listOf(frame(1.0, 1.0), frame(2.0, 1.0), frame(24.0, 0.70)),
            ),
        )
        assertFalse(
            allSampledVideoFramesNearBlack(
                listOf(frame(1.0, 1.0), frame(8.1, 0.995), frame(2.0, 1.0)),
            ),
        )
    }

    @Test
    fun insufficientOrInvalidSamplesDoNotTrigger() {
        assertFalse(allSampledVideoFramesNearBlack(listOf(frame(0.0, 1.0))))
        assertFalse(allSampledVideoFramesNearBlack(listOf(frame(0.0, 1.0, pixels = 8), frame(0.0, 1.0))))
        assertFalse(allSampledVideoFramesNearBlack(listOf(frame(Double.NaN, 1.0), frame(0.0, 1.0))))
    }
}
