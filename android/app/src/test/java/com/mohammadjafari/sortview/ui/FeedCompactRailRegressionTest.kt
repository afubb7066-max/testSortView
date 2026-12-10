package com.mohammadjafari.sortview.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodes
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.core.model.FeedShortcutPreferences
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.ui.feed.FeedRightRail
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w480dp-h900dp")
@LooperMode(LooperMode.Mode.PAUSED)
class FeedCompactRailRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun compactFeedRailKeepsSelectedActionsAndCustomizeButtonOnScreen() {
        val currentFile = SortFile(
            path = "/storage/emulated/0/clip.mp4",
            name = "clip.mp4",
            group = MediaGroup.VIDEO,
        )
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxWidth().height(600.dp)) {
                    FeedRightRail(
                        currentFile = currentFile,
                        currentIsMedia = true,
                        soundOn = true,
                        reviewedReady = true,
                        currentReviewed = false,
                        pinnedActions = listOf(
                            FeedShortcutPreferences.RANGE_FROM_START,
                            FeedShortcutPreferences.RANGE_THROUGH_END,
                            FeedShortcutPreferences.RANGE_ANCHOR,
                            FeedShortcutPreferences.SEND_TO_CATEGORY,
                            FeedShortcutPreferences.TOGGLE_SOUND,
                        ),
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
        }

        val buttons = composeRule.onAllNodes(hasClickAction())
        buttons.assertCountEquals(6)
        val viewportHeightPx = with(composeRule.density) { 600.dp.toPx() }
        val minimumTargetPx = with(composeRule.density) { 48.dp.toPx() }
        repeat(6) { index ->
            val button = buttons[index]
            button.assertIsDisplayed()
            button.assertHasClickAction()
            val bounds = button.fetchSemanticsNode().boundsInRoot
            assertTrue("Compact rail target was clipped above the viewport: $bounds", bounds.top >= 0f)
            assertTrue("Compact rail target was clipped below the viewport: $bounds", bounds.bottom <= viewportHeightPx)
            assertTrue("Compact rail target was too small: $bounds", bounds.width >= minimumTargetPx)
            assertTrue("Compact rail target was too small: $bounds", bounds.height >= minimumTargetPx)
        }
    }


}
