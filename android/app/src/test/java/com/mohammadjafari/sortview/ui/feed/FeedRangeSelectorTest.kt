package com.mohammadjafari.sortview.ui.feed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FeedRangeSelectorTest {

    private val paths = listOf("/feed/a.jpg", "/feed/b.jpg", "/feed/c.jpg", "/feed/d.jpg")

    @Test
    fun `from beginning includes first and current item`() {
        assertEquals(paths.take(3), FeedRangeSelector.fromBeginning(paths, currentIndex = 2))
    }

    @Test
    fun `through end includes current and last item`() {
        assertEquals(paths.drop(1), FeedRangeSelector.throughEnd(paths, currentIndex = 1))
    }

    @Test
    fun `anchored selection keeps feed order in either direction`() {
        val anchor = requireNotNull(FeedRangeSelector.beginAnchor(paths, anchorIndex = 1))

        assertEquals(
            FeedRangeSelectionResult.Selected(paths.subList(1, 4)),
            FeedRangeSelector.selectTo(anchor, paths, currentIndex = 3),
        )
        assertEquals(
            FeedRangeSelectionResult.Selected(paths.subList(0, 2)),
            FeedRangeSelector.selectTo(anchor, paths, currentIndex = 0),
        )
    }

    @Test
    fun `sort or filter change cancels anchored range`() {
        val anchor = requireNotNull(FeedRangeSelector.beginAnchor(paths, anchorIndex = 1))
        val reordered = paths.reversed()
        val filtered = paths.filterNot { it == paths[2] }

        assertEquals(
            FeedRangeSelectionResult.Cancelled(FeedRangeCancelReason.FEED_CHANGED),
            FeedRangeSelector.selectTo(anchor, reordered, currentIndex = 2),
        )
        assertEquals(
            FeedRangeSelectionResult.Cancelled(FeedRangeCancelReason.FEED_CHANGED),
            FeedRangeSelector.selectTo(anchor, filtered, currentIndex = 1),
        )
    }

    @Test
    fun `anchor snapshots mutable source paths`() {
        val mutablePaths = paths.toMutableList()
        val anchor = requireNotNull(FeedRangeSelector.beginAnchor(mutablePaths, anchorIndex = 0))
        mutablePaths[0] = "/feed/replaced.jpg"

        assertEquals(paths, anchor.pathSnapshot)
        assertEquals(
            FeedRangeSelectionResult.Cancelled(FeedRangeCancelReason.FEED_CHANGED),
            FeedRangeSelector.selectTo(anchor, mutablePaths, currentIndex = 1),
        )
    }

    @Test
    fun `pager target is the next surviving item or the previous item at the end`() {
        assertEquals(paths[3], nextFeedPathAfterRange(paths, paths.take(3)))
        assertEquals(paths[0], nextFeedPathAfterRange(paths, paths.drop(1)))
        assertNull(nextFeedPathAfterRange(paths, paths))
    }

    @Test
    fun `range send omits paths already hidden or in a transfer`() {
        assertEquals(
            listOf(paths[2]),
            FeedRangeSelector.pathsToSend(
                selectedPaths = paths.take(3) + paths[2],
                currentPaths = paths.drop(1),
                hiddenPaths = setOf(paths[0]),
                pendingTransferPaths = setOf(paths[1]),
            ),
        )
    }

    @Test
    fun `range containing only in flight paths is a no op`() {
        assertEquals(
            emptyList<String>(),
            FeedRangeSelector.pathsToSend(
                selectedPaths = paths.take(2),
                currentPaths = emptyList(),
                hiddenPaths = setOf(paths[0]),
                pendingTransferPaths = setOf(paths[1]),
            ),
        )
    }

    @Test
    fun `range with unrelated feed changes is cancelled`() {
        assertNull(
            FeedRangeSelector.pathsToSend(
                selectedPaths = paths.take(2),
                currentPaths = paths.drop(1),
                hiddenPaths = emptySet(),
                pendingTransferPaths = emptySet(),
            ),
        )
    }

    @Test
    fun `invalid indexes produce no range or a cancellation`() {
        val anchor = requireNotNull(FeedRangeSelector.beginAnchor(paths, anchorIndex = 0))

        assertNull(FeedRangeSelector.beginAnchor(paths, anchorIndex = paths.size))
        assertEquals(emptyList<String>(), FeedRangeSelector.fromBeginning(paths, -1))
        assertEquals(emptyList<String>(), FeedRangeSelector.throughEnd(paths, paths.size))
        assertEquals(
            FeedRangeSelectionResult.Cancelled(FeedRangeCancelReason.INVALID_INDEX),
            FeedRangeSelector.selectTo(anchor, paths, currentIndex = paths.size),
        )
    }
}
