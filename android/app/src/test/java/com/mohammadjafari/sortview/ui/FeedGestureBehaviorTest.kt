package com.mohammadjafari.sortview.ui

import com.mohammadjafari.sortview.ui.feed.FEED_HOLD_2X_MS
import com.mohammadjafari.sortview.ui.feed.FEED_PEEK_HOLD_MS
import com.mohammadjafari.sortview.ui.feed.FEED_SEEK_STEP_S
import com.mohammadjafari.sortview.ui.feed.FeedLongPressAction
import com.mohammadjafari.sortview.ui.feed.FeedMediaTapAction
import com.mohammadjafari.sortview.ui.feed.feedLongPressAction
import com.mohammadjafari.sortview.ui.feed.feedMediaDoubleTapAction
import org.junit.Assert.assertEquals
import org.junit.Test

class FeedGestureBehaviorTest {

    @Test
    fun peekAndSpeedHoldDelaysStayWithinTheIntendedWindow() {
        assertEquals(350L, FEED_PEEK_HOLD_MS)
        assertEquals(400L, FEED_HOLD_2X_MS)
    }

    @Test
    fun mediaCenterHoldUsesPeekAndEdgeHoldsKeepTwoTimesSpeed() {
        assertEquals(FeedLongPressAction.Speed2x, feedLongPressAction(isMedia = true, x = 10f, width = 300f))
        assertEquals(FeedLongPressAction.Peek, feedLongPressAction(isMedia = true, x = 150f, width = 300f))
        assertEquals(FeedLongPressAction.Speed2x, feedLongPressAction(isMedia = true, x = 290f, width = 300f))
    }

    @Test
    fun nonMediaHoldAnywhereUsesPeek() {
        assertEquals(FeedLongPressAction.Peek, feedLongPressAction(isMedia = false, x = 1f, width = 300f))
        assertEquals(FeedLongPressAction.Peek, feedLongPressAction(isMedia = false, x = 299f, width = 300f))
    }

    @Test
    fun mediaDoubleTapActionSeeksOnSidesAndTogglesOnlyInCenter() {
        assertEquals(FeedMediaTapAction.SeekBackward, feedMediaDoubleTapAction(20f, 300f))
        assertEquals(FeedMediaTapAction.TogglePlayback, feedMediaDoubleTapAction(150f, 300f))
        assertEquals(FeedMediaTapAction.SeekForward, feedMediaDoubleTapAction(280f, 300f))
        assertEquals(10, FEED_SEEK_STEP_S)
    }
}
