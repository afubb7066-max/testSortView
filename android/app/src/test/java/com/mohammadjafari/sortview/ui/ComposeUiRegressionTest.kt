package com.mohammadjafari.sortview.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.core.model.Category
import com.mohammadjafari.sortview.core.model.QuickCategoryAddResult
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.data.FeedPrefs
import com.mohammadjafari.sortview.fs.PickerCrumb
import com.mohammadjafari.sortview.fs.PickerDirListing
import com.mohammadjafari.sortview.fs.PickerEntry
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.ui.feed.FEED_SEND_CATEGORY_GRID_TEST_TAG
import com.mohammadjafari.sortview.ui.feed.FeedRightRail
import com.mohammadjafari.sortview.ui.feed.FeedSendSheet
import com.mohammadjafari.sortview.ui.feed.FeedToolsSheet
import com.mohammadjafari.sortview.ui.feed.FEED_TOOLS_SHOW_REVIEWED_SWITCH_TAG
import com.mohammadjafari.sortview.ui.picker.BrowsePage
import com.mohammadjafari.sortview.ui.picker.PICKER_BROWSE_LIST_TEST_TAG
import java.io.File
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
class ComposeUiRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun storagePickerBrowseShowsAllThirtyRows() {
        val folders = (0 until 15).map { index ->
            PickerEntry(
                file = File("/storage/emulated/0/folder-$index"),
                isDir = true,
                group = null,
                previewable = false,
                sizeBytes = -1,
                lastModified = 0,
            )
        }
        val files = (0 until 15).map { index ->
            PickerEntry(
                file = File("/storage/emulated/0/file-$index.bin"),
                isDir = false,
                group = MediaGroup.OTHER,
                previewable = false,
                sizeBytes = 128,
                lastModified = 0,
            )
        }
        val listing = PickerDirListing(
            folders = folders,
            files = files,
            locked = false,
            unreadable = false,
        )

        // BrowsePage is the real list surface rendered by StoragePickerScreen;
        // injecting a deterministic listing keeps this regression off disk I/O.
        composeRule.setContent {
            MaterialTheme {
                BrowsePage(
                    // Approximate the real Scaffold chrome so rows are tested in a scroll viewport.
                    padding = PaddingValues(top = 64.dp, bottom = 64.dp),
                    onLoadThumbnail = { _, _, _ -> null },
                    listing = listing,
                    crumbs = listOf(PickerCrumb("Internal", File("/storage/emulated/0"))),
                    volumeLabelOfRoot = "Internal",
                    query = "",
                    searchOpen = false,
                    onQueryChange = {},
                    onCloseSearch = {},
                    onJump = {},
                    onEnter = {},
                    onTick = {},
                )
            }
        }

        val list = composeRule.onNodeWithTag(PICKER_BROWSE_LIST_TEST_TAG)
        (folders + files).forEach { entry ->
            list.performScrollToNode(hasText(entry.file.name))
            composeRule.onNodeWithText(entry.file.name).assertIsDisplayed()
        }
    }

    @Test
    fun rangeShortcutsAppearAboveTheFivePrimaryRailActions() {
        val actions = mutableListOf<String>()
        val currentFile = SortFile(
            path = "/storage/emulated/0/clip.mp4",
            name = "clip.mp4",
            group = MediaGroup.VIDEO,
        )
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    FeedRightRail(
                        currentFile = currentFile,
                        currentIsMedia = true,
                        soundOn = true,
                        feedUndoDepth = 2,
                        reviewedReady = true,
                        currentReviewed = false,
                        onRangeFromStart = { actions += "from-start" },
                        onRangeThroughEnd = { actions += "through-end" },
                        onBeginRange = { actions += "a-to-b" },
                        onOpenSend = { actions += "send" },
                        onUndoLast = { actions += "undo" },
                        onToggleSound = { actions += "sound" },
                        onToggleReviewed = { actions += "reviewed" },
                        onOpenTools = { actions += "tools" },
                    )
                }
            }
        }

        val buttons = composeRule.onAllNodes(hasClickAction())
        buttons.assertCountEquals(8)
        val minimumTargetPx = with(composeRule.density) { 48.dp.toPx() }
        val bounds = (0 until 8).map { buttons[it].fetchSemanticsNode().boundsInRoot }
        val sendCenterY = bounds[3].center.y
        assertTrue("Range-from-start shortcut should be above Send", bounds[0].center.y < sendCenterY)
        assertTrue("Range-through-end shortcut should be above Send", bounds[1].center.y < sendCenterY)
        assertTrue("A-to-B shortcut should be above Send", bounds[2].center.y < sendCenterY)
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
                listOf("from-start", "through-end", "a-to-b", "send", "undo", "sound", "reviewed", "tools"),
                actions,
            )
        }
    }

    @Test
    fun compactFeedRailKeepsAllCircularActionsOnScreen() {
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
                        feedUndoDepth = 2,
                        reviewedReady = true,
                        currentReviewed = false,
                        onRangeFromStart = {},
                        onRangeThroughEnd = {},
                        onBeginRange = {},
                        onOpenSend = {},
                        onUndoLast = {},
                        onToggleSound = {},
                        onToggleReviewed = {},
                        onOpenTools = {},
                    )
                }
            }
        }

        val buttons = composeRule.onAllNodes(hasClickAction())
        buttons.assertCountEquals(8)
        val viewportHeightPx = with(composeRule.density) { 600.dp.toPx() }
        val minimumTargetPx = with(composeRule.density) { 48.dp.toPx() }
        repeat(8) { index ->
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

    @Test
    fun feedToolsToggleReviewedAndConfirmClear() {
        val showReviewed = mutableStateOf(false)
        val clearCalls = mutableIntStateOf(0)
        val rangeCalls = mutableIntStateOf(0)
        val currentFile = SortFile("/media/clip.mp4", "clip.mp4", MediaGroup.VIDEO)
        composeRule.setContent {
            MaterialTheme {
                FeedToolsSheet(
                    reviewedCount = 7,
                    showReviewed = showReviewed.value,
                    currentFile = currentFile,
                    onShowReviewedChange = { showReviewed.value = it },
                    onClearReviewed = { clearCalls.intValue++ },
                    onOpenWith = {},
                    onDismiss = {},
                    onSelectRange = { rangeCalls.intValue++ },
                )
            }
        }

        composeRule.onNodeWithText("7 reviewed").assertIsDisplayed()
        composeRule.onNodeWithTag(FEED_TOOLS_SHOW_REVIEWED_SWITCH_TAG).performClick()
        composeRule.runOnIdle { assertTrue(showReviewed.value) }

        composeRule.onNodeWithText("Clear reviewed marks").performClick()
        composeRule.onNodeWithText("Clear reviewed marks?").assertIsDisplayed()
        composeRule.onNodeWithText("Clear marks").performClick()
        composeRule.runOnIdle { assertEquals(1, clearCalls.intValue) }

        composeRule.onNodeWithText("Select a range").performClick()
        composeRule.runOnIdle { assertEquals(1, rangeCalls.intValue) }
    }

    @Test
    fun feedToolsOffersOpenWithForImages() {
        val openWithCalls = mutableIntStateOf(0)
        renderFeedToolsSheet(onOpenWith = { openWithCalls.intValue++ }, onFindCorrupt = {})

        composeRule.onNodeWithText("Open with…").performClick()
        composeRule.runOnIdle { assertEquals(1, openWithCalls.intValue) }
    }

    @Test
    fun feedToolsCanOpenCorruptScan() {
        val corruptCalls = mutableIntStateOf(0)
        renderFeedToolsSheet(onOpenWith = {}, onFindCorrupt = { corruptCalls.intValue++ })

        composeRule.onNodeWithText("Find corrupt files").performClick()
        composeRule.runOnIdle { assertEquals(1, corruptCalls.intValue) }
    }

    private fun renderFeedToolsSheet(onOpenWith: (SortFile) -> Unit, onFindCorrupt: () -> Unit) {
        val image = SortFile("/media/photo.jpg", "photo.jpg", MediaGroup.IMAGE)
        composeRule.setContent {
            MaterialTheme {
                FeedToolsSheet(
                    reviewedCount = 0,
                    showReviewed = false,
                    currentFile = image,
                    onShowReviewedChange = {},
                    onClearReviewed = {},
                    onOpenWith = onOpenWith,
                    onFindCorrupt = onFindCorrupt,
                    onDismiss = {},
                )
            }
        }
    }

    @Test
    fun feedSendSheetCanScrollToEveryCategory() {
        val categories = (0 until 30).map { index ->
            Category(name = "Category ${index.toString().padStart(2, '0')}", path = "/cats/$index")
        }
        composeRule.setContent {
            MaterialTheme {
                FeedSendSheet(
                    categories = categories,
                    destinationPath = "",
                    onDestinationPathChange = {},
                    prefs = FeedPrefs(),
                    onDismiss = {},
                    onSend = {},
                    onLongPressCategory = {},
                    onQuickAddCategory = { _, _ -> QuickCategoryAddResult.ADDED },
                    onOpenSystemPicker = {},
                )
            }
        }

        val grid = composeRule.onNodeWithTag(FEED_SEND_CATEGORY_GRID_TEST_TAG)
        categories.forEach { category ->
            grid.performScrollToNode(hasText(category.name))
            composeRule.onNodeWithText(category.name).assertIsDisplayed()
        }
    }
}
