package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.media.MediaGroup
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
class FeedShortcutsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun shortcutsAreOptInAndSettingsAllowAtLeastFiveChoices() {
        val selected = mutableStateOf(emptyList<String>())
        composeRule.setContent {
            MaterialTheme {
                Column {
                    FeedShortcutsSettings(
                        selectedIds = selected.value,
                        onToggle = { id ->
                            selected.value = if (id in selected.value) selected.value - id else selected.value + id
                        },
                    )
                    Box {
                        FeedQuickShortcutBar(
                            selectedIds = selected.value,
                            currentFile = null,
                            currentReviewed = false,
                            reviewedReady = false,
                            showReviewed = false,
                            soundOn = true,
                            autoplay = true,
                            loop = true,
                            quickDockShown = true,
                            onOpenWith = {},
                            onFindCorrupt = {},
                            onSelectRange = {},
                            onToggleReviewed = {},
                            onToggleShowReviewed = {},
                            onToggleSound = {},
                            onToggleAutoplay = {},
                            onToggleLoop = {},
                            onToggleQuickDock = {},
                            onOpenSettings = {},
                        )
                    }
                }
            }
        }

        composeRule.onAllNodesWithTag(FEED_SHORTCUT_BAR_TEST_TAG).assertCountEquals(0)
        val choices = listOf(
            FeedQuickShortcut.FIND_CORRUPT,
            FeedQuickShortcut.SELECT_RANGE,
            FeedQuickShortcut.SOUND,
            FeedQuickShortcut.SETTINGS,
            FeedQuickShortcut.SHOW_REVIEWED,
        )
        choices.forEach { shortcut ->
            composeRule.onNodeWithTag(FEED_SHORTCUT_CHIP_TEST_TAG_PREFIX + shortcut.id).performClick()
        }
        composeRule.runOnIdle { assertEquals(choices.map { it.id }, selected.value) }
        assertTrue("At least five feed actions should be configurable", FeedQuickShortcut.values().size >= 5)
        composeRule.onNodeWithTag(FEED_SHORTCUT_BAR_TEST_TAG).assertIsDisplayed()
        choices.forEach { shortcut ->
            composeRule.onNodeWithTag(FEED_SHORTCUT_BUTTON_TEST_TAG_PREFIX + shortcut.id).assertIsDisplayed()
        }
    }

    @Test
    fun shortcutBarRoutesCorruptRangeAndOpenWithActions() {
        val actions = mutableListOf<String>()
        val file = SortFile("/media/photo.jpg", "photo.jpg", MediaGroup.IMAGE)
        composeRule.setContent {
            MaterialTheme {
                Box {
                    FeedQuickShortcutBar(
                        selectedIds = listOf(
                            FeedQuickShortcut.OPEN_WITH.id,
                            FeedQuickShortcut.FIND_CORRUPT.id,
                            FeedQuickShortcut.SELECT_RANGE.id,
                        ),
                        currentFile = file,
                        currentReviewed = false,
                        reviewedReady = true,
                        showReviewed = false,
                        soundOn = true,
                        autoplay = true,
                        loop = true,
                        quickDockShown = true,
                        onOpenWith = { actions += "open:${it.path}" },
                        onFindCorrupt = { actions += "corrupt" },
                        onSelectRange = { actions += "range" },
                        onToggleReviewed = {},
                        onToggleShowReviewed = {},
                        onToggleSound = {},
                        onToggleAutoplay = {},
                        onToggleLoop = {},
                        onToggleQuickDock = {},
                        onOpenSettings = {},
                    )
                }
            }
        }

        composeRule.onNodeWithTag(FEED_SHORTCUT_BUTTON_TEST_TAG_PREFIX + FeedQuickShortcut.OPEN_WITH.id)
            .performClick()
        composeRule.onNodeWithTag(FEED_SHORTCUT_BUTTON_TEST_TAG_PREFIX + FeedQuickShortcut.FIND_CORRUPT.id)
            .performClick()
        composeRule.onNodeWithTag(FEED_SHORTCUT_BUTTON_TEST_TAG_PREFIX + FeedQuickShortcut.SELECT_RANGE.id)
            .performClick()
        composeRule.runOnIdle {
            assertEquals(listOf("open:${file.path}", "corrupt", "range"), actions)
        }
    }
}
