package com.mohammadjafari.sortview.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.LayoutDirection
import com.mohammadjafari.sortview.core.model.FeedShortcutPreferences
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.ui.feed.FeedRightRail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "fa-rIR-w480dp-h900dp")
@LooperMode(LooperMode.Mode.PAUSED)
class FeedRangeRailRtlRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun rangeRailUsesPersianLabelsAndLanguageIndependentIconsInRtl() {
        val file = SortFile("/media/clip.mp4", "clip.mp4", MediaGroup.VIDEO)
        composeRule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme {
                    Box(Modifier.fillMaxSize()) {
                        FeedRightRail(
                            currentFile = file,
                            currentIsMedia = true,
                            soundOn = true,
                            reviewedReady = false,
                            currentReviewed = false,
                            pinnedActions = listOf(
                                FeedShortcutPreferences.RANGE_FROM_START,
                                FeedShortcutPreferences.RANGE_THROUGH_END,
                                FeedShortcutPreferences.RANGE_ANCHOR,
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
        }

        composeRule.onNodeWithText("تا اینجا").assertIsDisplayed()
        composeRule.onNodeWithText("از اینجا").assertIsDisplayed()
        composeRule.onNodeWithText("بازه").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("انتخاب از ابتدا تا این فایل").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("انتخاب از این فایل تا انتها").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("شروع انتخاب بازه از این فایل").assertIsDisplayed()
        composeRule.onAllNodes(hasText("A → B")).assertCountEquals(0)
    }
}
