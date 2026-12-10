package com.mohammadjafari.sortview.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.mohammadjafari.sortview.ui.feed.FeedChromeVisibility
import com.mohammadjafari.sortview.ui.feed.FeedImmersiveExitButton
import com.mohammadjafari.sortview.ui.feed.FeedUiMode
import com.mohammadjafari.sortview.ui.feed.feedChromeVisible
import com.mohammadjafari.sortview.ui.feed.modeAfterTransientUi
import com.mohammadjafari.sortview.ui.feed.shouldResetFeedUiMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class FeedImmersiveModeRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun immersiveAndPeekTransitionsRestoreNormalChrome() {
        val mode = mutableStateOf(FeedUiMode.Normal)
        val peeking = mutableStateOf(false)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            MaterialTheme {
                Box {
                    FeedChromeVisibility(mode.value, peeking.value, modalOpen = false) {
                        Text("feed rail")
                    }
                }
            }
        }
        val chromeNodes = composeRule.onAllNodes(hasText("feed rail"))
        composeRule.mainClock.advanceTimeUntil(timeoutMillis = 1_000) {
            chromeNodes.fetchSemanticsNodes().size == 1
        }
        composeRule.onNodeWithText("feed rail").assertIsDisplayed()

        composeRule.runOnIdle { mode.value = FeedUiMode.Immersive }
        composeRule.mainClock.advanceTimeUntil(timeoutMillis = 1_000) {
            chromeNodes.fetchSemanticsNodes().isEmpty()
        }
        chromeNodes.assertCountEquals(0)

        composeRule.runOnIdle { mode.value = FeedUiMode.Normal; peeking.value = true }
        chromeNodes.assertCountEquals(0)

        composeRule.runOnIdle { peeking.value = false }
        composeRule.mainClock.advanceTimeUntil(timeoutMillis = 1_000) {
            chromeNodes.fetchSemanticsNodes().size == 1
        }
        composeRule.onNodeWithText("feed rail").assertIsDisplayed()
    }

    @Test
    fun immersiveExitButtonHasAnAccessibleLabelAndRunsItsAction() {
        val exits = mutableIntStateOf(0)
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    FeedImmersiveExitButton { exits.intValue++ }
                }
            }
        }

        composeRule.onNodeWithContentDescription("Exit full screen")
            .assertIsDisplayed()
            .performClick()
        composeRule.runOnIdle { assertEquals(1, exits.intValue) }
    }

    @Test
    fun transientModalOrRangeAnchorExitsImmersiveWithoutAutoResuming() {
        assertFalse(feedChromeVisible(FeedUiMode.Immersive, peeking = false, modalOpen = false))
        assertFalse(feedChromeVisible(FeedUiMode.Normal, peeking = true, modalOpen = false))
        assertFalse(feedChromeVisible(FeedUiMode.Normal, peeking = false, modalOpen = true))
        assertTrue(feedChromeVisible(FeedUiMode.Normal, peeking = false, modalOpen = false))
        assertTrue(shouldResetFeedUiMode(modalOpen = true, rangeBannerActive = false))
        assertTrue(shouldResetFeedUiMode(modalOpen = false, rangeBannerActive = true))
        val afterModalOpens = modeAfterTransientUi(FeedUiMode.Immersive, transientUiOpen = true)
        assertEquals(FeedUiMode.Normal, afterModalOpens)
        assertEquals(FeedUiMode.Normal, modeAfterTransientUi(afterModalOpens, transientUiOpen = false))
    }
}
