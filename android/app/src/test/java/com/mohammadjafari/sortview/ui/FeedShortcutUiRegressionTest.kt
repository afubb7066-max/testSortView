package com.mohammadjafari.sortview.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.core.model.FeedShortcutPreferences
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.ui.feed.FEED_SHORTCUTS_SCROLL_TEST_TAG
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
            FeedShortcutPreferences.OPEN_WITH,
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
                        onRangeFromStart = { actions += "from-start" },
                        onRangeThroughEnd = { actions += "through-end" },
                        onBeginRange = { actions += "range-anchor" },
                        onOpenSend = { actions += "send" },
                        onToggleSound = { actions += "sound" },
                        onToggleReviewed = { actions += "reviewed" },
                        onOpenWith = { actions += "open-with" },
                        onCustomizeShortcuts = { actions += "customize" },
                        feedUndoDepth = 2,
                        onUndoLast = { actions += "undo" },
                    )
                }
            }
        }

        val buttons = composeRule.onAllNodes(hasClickAction())
        buttons.assertCountEquals(8) // five optional pins, fixed Send/Undo, and the non-pinnable add button
        composeRule.onAllNodes(hasText("Customize")).assertCountEquals(0)
        val minimumTargetPx = with(composeRule.density) { 48.dp.toPx() }
        val bounds = (0 until 8).map { buttons[it].fetchSemanticsNode().boundsInRoot }
        val sendCenterY = bounds[5].center.y
        val undoCenterY = bounds[6].center.y
        assertTrue("Undo should sit directly below fixed Send", undoCenterY > sendCenterY)
        assertTrue("Range-from-start shortcut should be above Send", bounds[0].center.y < sendCenterY)
        assertTrue("Range-through-end shortcut should be above Send", bounds[1].center.y < sendCenterY)
        assertTrue("Range-anchor shortcut should be above Send", bounds[2].center.y < sendCenterY)
        repeat(8) { index ->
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
                listOf(
                    "from-start",
                    "through-end",
                    "range-anchor",
                    "open-with",
                    "sound",
                    "send",
                    "undo",
                    "customize",
                ),
                actions,
            )
        }
    }

    @Test
    fun feedTopBarKeepsFirstAndLastNavigationTogetherBesideTools() {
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

        val first = composeRule.onNodeWithContentDescription("Go to first file")
        val last = composeRule.onNodeWithContentDescription("Go to last file")
        val tools = composeRule.onNodeWithContentDescription("More feed tools")
        val fullscreen = composeRule.onNodeWithContentDescription("Enter full screen")
        val settings = composeRule.onNodeWithContentDescription("Feed settings")
        listOf(first, last, tools, fullscreen, settings).forEach { it.assertIsDisplayed() }
        assertTrue(first.fetchSemanticsNode().boundsInRoot.center.x < last.fetchSemanticsNode().boundsInRoot.center.x)
        assertTrue(last.fetchSemanticsNode().boundsInRoot.center.x < tools.fetchSemanticsNode().boundsInRoot.center.x)
        assertTrue(tools.fetchSemanticsNode().boundsInRoot.center.x < fullscreen.fetchSemanticsNode().boundsInRoot.center.x)
        assertTrue(fullscreen.fetchSemanticsNode().boundsInRoot.center.x < settings.fetchSemanticsNode().boundsInRoot.center.x)
        first.performClick()
        last.performClick()
        composeRule.runOnIdle { assertEquals(listOf("first", "last"), actions) }
    }

    @Test
    fun shortcutManagerOmitsFixedNavigationAndEnforcesTheFiveActionLimit() {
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

        composeRule.onAllNodes(hasTestTag(feedShortcutPinTestTag(FeedShortcutPreferences.FIRST_FILE)))
            .assertCountEquals(0)
        composeRule.onAllNodes(hasTestTag(feedShortcutPinTestTag(FeedShortcutPreferences.LAST_FILE)))
            .assertCountEquals(0)
        composeRule.onAllNodes(hasText("Go to first file")).assertCountEquals(0)
        composeRule.onAllNodes(hasText("Go to last file")).assertCountEquals(0)

        val shortcuts = composeRule.onNodeWithTag(FEED_SHORTCUTS_SCROLL_TEST_TAG)
        val rangeStartTag = feedShortcutPinTestTag(FeedShortcutPreferences.RANGE_FROM_START)
        shortcuts.performScrollToNode(hasTestTag(rangeStartTag))
        composeRule.onNodeWithTag(rangeStartTag).performClick()
        val rangeEndTag = feedShortcutPinTestTag(FeedShortcutPreferences.RANGE_THROUGH_END)
        shortcuts.performScrollToNode(hasTestTag(rangeEndTag))
        composeRule.onNodeWithTag(rangeEndTag).performClick()
        composeRule.runOnIdle {
            assertEquals(FeedShortcutPreferences.MAX_PINNED, selected.value.size)
            assertTrue(FeedShortcutPreferences.FIRST_FILE !in selected.value)
            assertTrue(FeedShortcutPreferences.LAST_FILE !in selected.value)
        }
        val openWithPinTag = feedShortcutPinTestTag(FeedShortcutPreferences.OPEN_WITH)
        shortcuts.performScrollToNode(hasTestTag(openWithPinTag))
        composeRule.onNodeWithTag(openWithPinTag).assertIsNotEnabled()
        composeRule.onAllNodes(hasText("Maximum of five actions. Remove one to pin another."))
            .assertCountEquals(1)
    }

    @Test
    fun sendAndUndoStayOutsideTheEditableShortcutList() {
        val selected = mutableStateOf(listOf(FeedShortcutPreferences.SEND_TO_CATEGORY))
        composeRule.setContent {
            MaterialTheme {
                FeedShortcutManagerSheet(
                    pinnedActions = selected.value,
                    onPinnedActionsChange = { selected.value = it },
                    onDismiss = {},
                )
            }
        }

        composeRule.onAllNodes(
            hasTestTag(feedShortcutPinTestTag(FeedShortcutPreferences.SEND_TO_CATEGORY)),
        ).assertCountEquals(0)
        composeRule.onAllNodes(hasText("Send to category")).assertCountEquals(0)
        composeRule.onAllNodes(hasText("Undo move")).assertCountEquals(0)
    }

    @Test
    fun shortcutManagerKeepsPinnedSectionNearTopAndMovesLongHelpIntoInfoDialog() {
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

        composeRule.onNodeWithText("Pinned to the rail").assertIsDisplayed()
        val pinnedSectionY = composeRule.onNodeWithText("Pinned to the rail")
            .fetchSemanticsNode().boundsInRoot.center.y
        val availableSectionY = composeRule.onNodeWithText("Available actions")
            .fetchSemanticsNode().boundsInRoot.center.y
        assertTrue("Pinned actions should precede available actions", pinnedSectionY < availableSectionY)
        composeRule.onNodeWithText("Pin up to five optional actions. Send, Undo, and first/last navigation stay fixed.").assertIsDisplayed()
        composeRule.onAllNodes(hasText("Choose a start and end (A → B)")).assertCountEquals(0)
        composeRule.onNodeWithContentDescription("Shortcut help").performClick()
        composeRule.onNodeWithText("About action shortcuts").assertIsDisplayed()
        composeRule.onNodeWithText(
            "Pin up to five optional actions here. Send and Undo are core controls and cannot be removed. Go to first and Go to last always stay in the top bar beside the tools, never in this list. Fixed controls are disabled when unavailable; optional actions that do not apply to the current file are temporarily hidden. The destination-category dock is separate.",
        ).assertIsDisplayed()
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun pinnedShortcutCanBeReorderedWithTalkBackActions() {
        val selected = mutableStateOf(
            listOf(
                FeedShortcutPreferences.RANGE_FROM_START,
                FeedShortcutPreferences.RANGE_THROUGH_END,
                FeedShortcutPreferences.OPEN_WITH,
            ),
        )
        composeRule.setContent {
            MaterialTheme {
                FeedShortcutManagerSheet(
                    pinnedActions = selected.value,
                    onPinnedActionsChange = { selected.value = it },
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription(
            "Reorder the From the beginning through this file action. Drag to move; accessibility actions move it up or down.",
        ).performCustomAccessibilityActionWithLabel("Move down")
        composeRule.runOnIdle {
            assertEquals(
                listOf(
                    FeedShortcutPreferences.RANGE_THROUGH_END,
                    FeedShortcutPreferences.RANGE_FROM_START,
                    FeedShortcutPreferences.OPEN_WITH,
                ),
                selected.value,
            )
        }
    }

    @Test
    fun pinnedShortcutCanBeReorderedByDraggingItsHandle() {
        val selected = mutableStateOf(
            listOf(
                FeedShortcutPreferences.RANGE_FROM_START,
                FeedShortcutPreferences.RANGE_THROUGH_END,
                FeedShortcutPreferences.OPEN_WITH,
            ),
        )
        composeRule.setContent {
            MaterialTheme {
                FeedShortcutManagerSheet(
                    pinnedActions = selected.value,
                    onPinnedActionsChange = { selected.value = it },
                    onDismiss = {},
                )
            }
        }

        val dragDistancePx = with(composeRule.density) { 65.dp.toPx() }
        composeRule.onNodeWithContentDescription(
            "Reorder the From the beginning through this file action. Drag to move; accessibility actions move it up or down.",
        ).performTouchInput {
            down(center)
            moveBy(Offset(0f, dragDistancePx), delayMillis = 300)
            up()
        }
        composeRule.runOnIdle {
            assertEquals(
                listOf(
                    FeedShortcutPreferences.RANGE_THROUGH_END,
                    FeedShortcutPreferences.RANGE_FROM_START,
                    FeedShortcutPreferences.OPEN_WITH,
                ),
                selected.value,
            )
        }
    }


}
