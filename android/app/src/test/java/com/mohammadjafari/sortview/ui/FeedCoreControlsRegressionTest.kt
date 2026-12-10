package com.mohammadjafari.sortview.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import com.mohammadjafari.sortview.ui.feed.FeedRightRail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w480dp-h900dp")
@LooperMode(LooperMode.Mode.PAUSED)
class FeedCoreControlsRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun fixedSendAndUndoRemainVisibleButDisabledWhenUnavailable() {
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    FeedRightRail(
                        currentFile = null,
                        currentIsMedia = false,
                        soundOn = false,
                        reviewedReady = false,
                        currentReviewed = false,
                        pinnedActions = emptyList(),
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
                        feedUndoDepth = 0,
                    )
                }
            }
        }

        composeRule.onNodeWithContentDescription("Send to category")
            .assertIsDisplayed()
            .assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Undo move")
            .assertIsDisplayed()
            .assertIsNotEnabled()
    }
}
