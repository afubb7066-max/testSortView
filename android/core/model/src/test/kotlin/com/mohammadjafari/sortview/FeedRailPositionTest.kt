package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.core.model.FeedRailPosition
import org.junit.Assert.assertEquals
import org.junit.Test

class FeedRailPositionTest {

    @Test
    fun `right is default and unknown values fall back to right`() {
        assertEquals(FeedRailPosition.RIGHT, FeedRailPosition.normalize(null))
        assertEquals(FeedRailPosition.RIGHT, FeedRailPosition.normalize("invalid"))
        assertEquals(FeedRailPosition.RIGHT, FeedRailPosition.normalize(FeedRailPosition.RIGHT))
    }

    @Test
    fun `left is preserved for handedness preference`() {
        assertEquals(FeedRailPosition.LEFT, FeedRailPosition.normalize(FeedRailPosition.LEFT))
    }
}
