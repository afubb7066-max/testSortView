package com.mohammadjafari.sortview.ui.feed

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedQualityFilterSelectionTest {
    @Test
    fun codecRoundTripsEveryCriterionIncludingExplicitDateSource() {
        val selection = FeedQualityFilterSelection(
            size = FeedSizePreset.OVER_50_MB,
            resolution = FeedResolutionPreset.UHD_4K,
            duration = FeedDurationPreset.OVER_5_MINUTES,
            fromDate = LocalDate.parse("2024-03-01"),
            throughDate = LocalDate.parse("2024-03-15"),
            dateSource = FeedQualityDateSource.MEDIA_RECORDED,
        )

        val serialized = FeedQualityFilterSelectionCodec.encode(selection)

        assertEquals(selection, FeedQualityFilterSelectionCodec.decode(serialized))
        assertTrue(serialized.startsWith("q1;"))
    }

    @Test
    fun presetSpecsUseStrictSizeAndDurationBoundsAndInclusiveResolution() {
        val small = FeedQualityFilterSelection(size = FeedSizePreset.UNDER_100_KB).toSpec()
        val medium = FeedQualityFilterSelection(size = FeedSizePreset.UNDER_1_MB).toSpec()
        val large = FeedQualityFilterSelection(size = FeedSizePreset.OVER_200_MB).toSpec()
        val shortVideo = FeedQualityFilterSelection(duration = FeedDurationPreset.UNDER_5_SECONDS).toSpec()
        val longVideo = FeedQualityFilterSelection(duration = FeedDurationPreset.OVER_5_MINUTES).toSpec()
        val resolution = FeedQualityFilterSelection(resolution = FeedResolutionPreset.FULL_HD_1080).toSpec()

        assertEquals(100L * 1_024L, small.maximumSizeBytesExclusive)
        assertEquals(1L * 1_024L * 1_024L, medium.maximumSizeBytesExclusive)
        assertEquals(200L * 1_024L * 1_024L, large.minimumSizeBytesExclusive)
        assertEquals(5_000L, shortVideo.maximumVideoDurationMsExclusive)
        assertEquals(300_000L, longVideo.minimumVideoDurationMsExclusive)
        assertEquals(1_920, resolution.minimumLongEdgePixelsInclusive)
        assertEquals(1_080, resolution.minimumShortEdgePixelsInclusive)
    }

    @Test
    fun emptyAndUnknownFiltersFailOpenAndReversedDateRangesAreDiscarded() {
        val empty = FeedQualityFilterSelection()
        val restoredUnknown = FeedQualityFilterSelectionCodec.decode("future-version;size=huge")
        val reversed = FeedQualityFilterSelectionCodec.decode(
            "q1;s=under1mb;f=2024-04-02;t=2024-04-01;b=media_recorded",
        )

        assertEquals("", FeedQualityFilterSelectionCodec.encode(empty))
        assertFalse(restoredUnknown.isActive)
        assertNull(reversed.fromDate)
        assertNull(reversed.throughDate)
        assertEquals(FeedSizePreset.UNDER_1_MB, reversed.size)
        assertEquals(FeedQualityDateSource.MEDIA_RECORDED, reversed.dateSource)
    }
}
