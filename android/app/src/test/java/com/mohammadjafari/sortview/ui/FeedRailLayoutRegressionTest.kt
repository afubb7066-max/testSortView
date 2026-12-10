package com.mohammadjafari.sortview.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.core.model.FeedRailPosition
import com.mohammadjafari.sortview.core.model.FeedShortcutPreferences
import com.mohammadjafari.sortview.data.FeedPrefs
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.ui.feed.FEED_RIGHT_RAIL_LAYOUT_TEST_TAG
import com.mohammadjafari.sortview.ui.feed.FeedRightRail
import com.mohammadjafari.sortview.ui.feed.FeedSettingsDialog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "fa-rIR-w360dp-h560dp")
@LooperMode(LooperMode.Mode.PAUSED)
class FeedRailLayoutRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val video = SortFile("/media/clip.mp4", "clip.mp4", MediaGroup.VIDEO)

    @Test
    fun persianSettingsExposeThePhysicalLeftRailChoice() {
        val selectedSide = mutableStateOf(FeedRailPosition.RIGHT)
        composeRule.setContent {
            MaterialTheme {
                FeedSettingsDialog(
                    prefs = FeedPrefs(feedRailPosition = selectedSide.value),
                    categories = emptyList(),
                    onDismiss = {},
                    onSetSoundOn = {},
                    onSetAutoplay = {},
                    onSetLoop = {},
                    onSetShowQuickDock = {},
                    onSetRailPosition = { selectedSide.value = it },
                    onCustomizeShortcuts = {},
                    onSetTypeFilter = {},
                    onToggleQuickCategory = {},
                    onSetSwipeLeft = {},
                    onSetSwipeRight = {},
                )
            }
        }

        composeRule.onNodeWithText("چپ").performScrollTo().performClick()
        composeRule.runOnIdle { assertEquals(FeedRailPosition.LEFT, selectedSide.value) }
    }

    @Test
    fun defaultRailStaysOnThePhysicalRightInRtlAndSettingMovesItLeft() {
        val side = mutableStateOf(FeedRailPosition.RIGHT)
        val direction = mutableStateOf(LayoutDirection.Rtl)
        composeRule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides direction.value) {
                MaterialTheme {
                    Box(Modifier.fillMaxSize().testTag("rail-root")) {
                        renderRail(side.value, bottomStackHeight = 0.dp)
                    }
                }
            }
        }

        val root = composeRule.onNodeWithTag("rail-root").fetchSemanticsNode().boundsInRoot
        val railLayout = composeRule.onNodeWithTag(FEED_RIGHT_RAIL_LAYOUT_TEST_TAG)
            .fetchSemanticsNode().boundsInRoot
        assertEquals("Rail layout should span its parent: $railLayout vs $root", root.width, railLayout.width, 0.5f)
        val rightBound = composeRule.onNodeWithContentDescription("رفتن به اولین فایل").fetchSemanticsNode().boundsInRoot
        assertTrue("RTL default should be at physical right: $rightBound vs $root", rightBound.center.x > root.center.x)

        composeRule.runOnIdle { side.value = FeedRailPosition.LEFT }
        val leftBound = composeRule.onNodeWithContentDescription("رفتن به اولین فایل").fetchSemanticsNode().boundsInRoot
        assertTrue("Left-hand setting should move rail to physical left: $leftBound vs $root", leftBound.center.x < root.center.x)

        composeRule.runOnIdle {
            direction.value = LayoutDirection.Ltr
            side.value = FeedRailPosition.RIGHT
        }
        val englishRightBound = composeRule.onNodeWithContentDescription("رفتن به اولین فایل").fetchSemanticsNode().boundsInRoot
        assertTrue("LTR default should also be physical right: $englishRightBound vs $root", englishRightBound.center.x > root.center.x)
    }

    @Test
    fun fixedSendAndUndoStayAboveTheBottomDockOnAShortScreen() {
        val pinned = listOf(
            FeedShortcutPreferences.FIRST_FILE,
            FeedShortcutPreferences.LAST_FILE,
            FeedShortcutPreferences.RANGE_FROM_START,
            FeedShortcutPreferences.RANGE_THROUGH_END,
            FeedShortcutPreferences.OPEN_WITH,
        )
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize().testTag("short-root")) {
                    FeedRightRail(
                        currentFile = video,
                        currentIsMedia = true,
                        soundOn = true,
                        reviewedReady = false,
                        currentReviewed = false,
                        pinnedActions = pinned,
                        bottomStackHeight = 160.dp,
                        feedUndoDepth = 2,
                        onGoToFirst = {},
                        onGoToLast = {},
                        onRangeFromStart = {},
                        onRangeThroughEnd = {},
                        onBeginRange = {},
                        onOpenSend = {},
                        onUndoLast = {},
                        onToggleSound = {},
                        onToggleReviewed = {},
                        onOpenWith = {},
                        onCustomizeShortcuts = {},
                    )
                }
            }
        }

        val root = composeRule.onNodeWithTag("short-root").fetchSemanticsNode().boundsInRoot
        val send = composeRule.onNodeWithContentDescription("ارسال به دسته")
            .fetchSemanticsNode().boundsInRoot
        val undo = composeRule.onNodeWithContentDescription("برگرداندن انتقال")
            .fetchSemanticsNode().boundsInRoot
        val topGuardPx = with(composeRule.density) { 64.dp.toPx() }
        val bottomStackPx = with(composeRule.density) { 160.dp.toPx() }
        val gapPx = with(composeRule.density) { 8.dp.toPx() }
        val maxBottom = root.bottom - bottomStackPx - gapPx

        assertTrue("Undo should be shown directly below Send: $send vs $undo", undo.center.y > send.center.y)
        listOf(send, undo).forEach { bounds ->
            assertTrue("Fixed rail action overlapped the header: $bounds", bounds.top >= root.top + topGuardPx)
            assertTrue("Fixed rail action overlapped the bottom dock: $bounds", bounds.bottom <= maxBottom)
            assertTrue("Fixed rail action target is too small: $bounds", bounds.width >= 48f && bounds.height >= 48f)
        }
    }

    @androidx.compose.runtime.Composable
    private fun BoxScope.renderRail(position: String, bottomStackHeight: androidx.compose.ui.unit.Dp) {
        FeedRightRail(
            currentFile = video,
            currentIsMedia = true,
            soundOn = true,
            reviewedReady = false,
            currentReviewed = false,
            pinnedActions = listOf(FeedShortcutPreferences.FIRST_FILE),
            railPosition = position,
            bottomStackHeight = bottomStackHeight,
            onGoToFirst = {},
            onGoToLast = {},
            onRangeFromStart = {},
            onRangeThroughEnd = {},
            onBeginRange = {},
            onOpenSend = {},
            onToggleSound = {},
            onToggleReviewed = {},
            onOpenWith = {},
            onCustomizeShortcuts = {},
        )
    }
}
