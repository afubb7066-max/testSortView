package com.mohammadjafari.sortview.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.core.model.FeedShortcutPreferences
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.ui.feed.FEED_SHORTCUTS_SCROLL_TEST_TAG
import com.mohammadjafari.sortview.ui.feed.FEED_UNDO_PILL_TEST_TAG
import com.mohammadjafari.sortview.ui.feed.FeedBottomOverlay
import com.mohammadjafari.sortview.ui.feed.FeedRightRail
import com.mohammadjafari.sortview.ui.feed.FeedShortcutManagerSheet
import com.mohammadjafari.sortview.ui.feed.FeedTopBar
import com.mohammadjafari.sortview.ui.feed.feedShortcutPinTestTag
import org.junit.Assert.assertEquals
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
class FeedShortcutUiRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun feedRailShowsOnlyPinnedActionsAndKeepsTheCustomizeButton() {
        val actions = mutableListOf<String>()
        val currentFile = SortFile(
            path = "/storage/emulated/0/clip.mp4",
            name = "clip.mp4",
            group = MediaGroup.VIDEO,
        )
        val pinned = listOf(
            FeedShortcutPreferences.RANGE_FROM_START,
            FeedShortcutPreferences.RANGE_THROUGH_END,
            FeedShortcutPreferences.RANGE_ANCHOR,
            FeedShortcutPreferences.SEND_TO_CATEGORY,
            FeedShortcutPreferences.TOGGLE_SOUND,
        )
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    FeedRightRail(
                        currentFile = currentFile,
                        currentIsMedia = true,
                        soundOn = true,
                        reviewedReady = true,
                        currentReviewed = false,
                        pinnedActions = pinned,
                        onGoToFirst = { actions += "first" },
                        onGoToLast = { actions += "last" },
                        onRangeFromStart = { actions += "from-start" },
                        onRangeThroughEnd = { actions += "through-end" },
                        onBeginRange = { actions += "a-to-b" },
                        onOpenSend = { actions += "send" },
                        onToggleSound = { actions += "sound" },
                        onToggleReviewed = { actions += "reviewed" },
                        onOpenWith = { actions += "open-with" },
                        onCustomizeShortcuts = { actions += "customize" },
                    )
                }
            }
        }

        val buttons = composeRule.onAllNodes(hasClickAction())
        buttons.assertCountEquals(6) // five selected actions plus the non-pinnable add button
        val minimumTargetPx = with(composeRule.density) { 48.dp.toPx() }
        val bounds = (0 until 6).map { buttons[it].fetchSemanticsNode().boundsInRoot }
        val sendCenterY = bounds[3].center.y
        assertTrue("Range-from-start shortcut should be above Send", bounds[0].center.y < sendCenterY)
        assertTrue("Range-through-end shortcut should be above Send", bounds[1].center.y < sendCenterY)
        assertTrue("A-to-B shortcut should be above Send", bounds[2].center.y < sendCenterY)
        repeat(6) { index ->
            val button = buttons[index]
            button.assertIsDisplayed()
            button.assertHasClickAction()
            button.assert(
                SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button),
            )
            button.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription))
            assertTrue("Rail target width was ${bounds[index].width}px", bounds[index].width >= minimumTargetPx)
            assertTrue("Rail target height was ${bounds[index].height}px", bounds[index].height >= minimumTargetPx)
            button.performClick()
        }
        composeRule.runOnIdle {
            assertEquals(
                listOf("from-start", "through-end", "a-to-b", "send", "sound", "customize"),
                actions,
            )
        }
    }

    @Test
    fun feedTopBarFirstAndLastButtonsAreSeparateNavigationActions() {
        val actions = mutableListOf<String>()
        val currentFile = SortFile(
            path = "/storage/emulated/0/reels/clip.mp4",
            name = "clip.mp4",
            group = MediaGroup.VIDEO,
        )
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    FeedTopBar(
                        currentFile = currentFile,
                        currentPage = 5,
                        totalFiles = 10,
                        feedSentTotal = 0,
                        busy = false,
                        onBack = {},
                        onGoToFirst = { actions += "first" },
                        onGoToLast = { actions += "last" },
                        onOpenSettings = {},
                    )
                }
            }
        }

        composeRule.onNodeWithContentDescription("Go to first file")
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithContentDescription("Go to last file")
            .assertIsDisplayed()
            .performClick()
        composeRule.runOnIdle { assertEquals(listOf("first", "last"), actions) }
    }

    @Test
    fun pinningFirstAndLastMovesThemFromHeaderIntoTheActionRail() {
        val actions = mutableListOf<String>()
        val currentFile = SortFile("/media/clip.mp4", "clip.mp4", MediaGroup.VIDEO)
        val pinned = listOf(FeedShortcutPreferences.FIRST_FILE, FeedShortcutPreferences.LAST_FILE)
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    FeedTopBar(
                        currentFile = currentFile,
                        currentPage = 4,
                        totalFiles = 10,
                        feedSentTotal = 0,
                        busy = false,
                        onBack = {},
                        onGoToFirst = { actions += "first" },
                        onGoToLast = { actions += "last" },
                        onOpenSettings = {},
                        pinnedActions = pinned,
                    )
                    FeedRightRail(
                        currentFile = currentFile,
                        currentIsMedia = false,
                        soundOn = true,
                        reviewedReady = false,
                        currentReviewed = false,
                        pinnedActions = pinned,
                        onGoToFirst = { actions += "first" },
                        onGoToLast = { actions += "last" },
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

        composeRule.onNodeWithContentDescription("Go to first file").assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("Go to last file").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(listOf("first", "last"), actions) }
    }

    @Test
    fun shortcutManagerOffersFirstLastAndEnforcesTheFiveActionLimit() {
        val selected = mutableStateOf(FeedShortcutPreferences.DEFAULTS)
        composeRule.setContent {
            MaterialTheme {
                FeedShortcutManagerSheet(
                    pinnedActions = selected.value,
                    onPinnedActionsChange = { selected.value = it },
                    onDismiss = {},
                )
            }
        }

        val shortcuts = composeRule.onNodeWithTag(FEED_SHORTCUTS_SCROLL_TEST_TAG)
        shortcuts.performScrollToNode(hasText("Go to first file"))
        composeRule.onNodeWithText("Go to first file").assertIsDisplayed()
        composeRule.onNodeWithTag(feedShortcutPinTestTag(FeedShortcutPreferences.FIRST_FILE)).performClick()
        shortcuts.performScrollToNode(hasText("Go to last file"))
        composeRule.onNodeWithText("Go to last file").assertIsDisplayed()
        composeRule.onNodeWithTag(feedShortcutPinTestTag(FeedShortcutPreferences.LAST_FILE)).performClick()
        composeRule.runOnIdle {
            assertEquals(FeedShortcutPreferences.MAX_PINNED, selected.value.size)
            assertTrue(FeedShortcutPreferences.FIRST_FILE in selected.value)
            assertTrue(FeedShortcutPreferences.LAST_FILE in selected.value)
        }
        composeRule.onNodeWithTag(feedShortcutPinTestTag(FeedShortcutPreferences.SEND_TO_CATEGORY))
            .assertIsNotEnabled()
        composeRule.onNodeWithTag(FEED_SHORTCUTS_SCROLL_TEST_TAG)
            .performScrollToNode(hasText("Maximum of five actions. Remove one to pin another."))
        composeRule.onNodeWithText("Maximum of five actions. Remove one to pin another.").assertIsDisplayed()
    }

    @Test
    fun feedUndoAppearsAsAStableBottomPillWhenHistoryExists() {
        val undoCalls = mutableIntStateOf(0)
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    FeedBottomOverlay(
                        snackbar = androidx.compose.material3.SnackbarHostState(),
                        player = null,
                        playerFailed = false,
                        currentIsMedia = false,
                        currentFile = null,
                        leftCat = null,
                        rightCat = null,
                        feedUndoDepth = 2,
                        onUndoLast = { undoCalls.intValue++ },
                        showQuickDock = false,
                        quickCats = emptyList(),
                        categoryAvatars = emptyMap(),
                        onSendCategory = {},
                        onLongPressCategory = {},
                    )
                }
            }
        }

        composeRule.onNodeWithTag(FEED_UNDO_PILL_TEST_TAG).assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(1, undoCalls.intValue) }
    }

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
