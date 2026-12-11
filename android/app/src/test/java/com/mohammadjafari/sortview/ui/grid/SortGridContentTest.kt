package com.mohammadjafari.sortview.ui.grid

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.media.MediaGroup
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w480dp-h900dp")
@LooperMode(LooperMode.Mode.PAUSED)
class SortGridContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val file = SortFile("/storage/emulated/0/item.bin", "item.bin", MediaGroup.OTHER)

    @Test
    fun clickOutsideSelectionModeOpensPreview() {
        val previews = CopyOnWriteArrayList<String>()
        val selections = CopyOnWriteArrayList<String>()
        val longPresses = CopyOnWriteArrayList<String>()
        showGrid(
            state = SortUiState(files = listOf(file), selectionMode = false),
            previews = previews,
            selections = selections,
            longPresses = longPresses,
        )

        composeRule.onAllNodes(hasClickAction()).assertCountEquals(1)
        composeRule.onNode(hasClickAction()).performClick()
        composeRule.runOnIdle {
            assertEquals(listOf(file.path), previews.toList())
            assertEquals(emptyList<String>(), selections.toList())
        }
    }

    @Test
    fun rendersSortedDisplaySnapshotInsteadOfScannerOrder() {
        val displayed = SortFile("/storage/emulated/0/after-sort.txt", "after-sort.txt", MediaGroup.OTHER)
        val previews = CopyOnWriteArrayList<String>()
        showGrid(
            state = SortUiState(files = listOf(file)),
            displayFiles = listOf(displayed),
            previews = previews,
            selections = CopyOnWriteArrayList(),
            longPresses = CopyOnWriteArrayList(),
        )

        composeRule.onAllNodes(hasClickAction()).assertCountEquals(1)
        composeRule.onNode(hasClickAction()).performClick()
        composeRule.runOnIdle { assertEquals(listOf(displayed.path), previews.toList()) }
    }

    @Test
    fun clickInSelectionModeTogglesSelectionThroughCallback() {
        val previews = CopyOnWriteArrayList<String>()
        val selections = CopyOnWriteArrayList<String>()
        val longPresses = CopyOnWriteArrayList<String>()
        showGrid(
            state = SortUiState(files = listOf(file), selectionMode = true),
            previews = previews,
            selections = selections,
            longPresses = longPresses,
        )

        composeRule.onNode(hasClickAction()).performClick()
        composeRule.runOnIdle {
            assertEquals(listOf(file.path), selections.toList())
            assertEquals(emptyList<String>(), previews.toList())
        }
    }

    @Test
    fun armedRangeSelectionUsesTheThroughHereCallback() {
        val ranges = CopyOnWriteArrayList<String>()
        showGrid(
            state = SortUiState(
                files = listOf(file),
                selection = setOf("/start"),
                selectionMode = true,
                selectionAnchorPath = "/start",
                selectionRangeArmed = true,
            ),
            previews = CopyOnWriteArrayList(),
            selections = CopyOnWriteArrayList(),
            longPresses = CopyOnWriteArrayList(),
            rangeSelections = ranges,
        )

        composeRule.onNode(hasClickAction()).performClick()
        composeRule.runOnIdle { assertEquals(listOf(file.path), ranges.toList()) }
    }

    @Test
    fun longPressForwardsTheTilePathToSelectionCallback() {
        val previews = CopyOnWriteArrayList<String>()
        val selections = CopyOnWriteArrayList<String>()
        val longPresses = CopyOnWriteArrayList<String>()
        showGrid(
            state = SortUiState(files = listOf(file)),
            previews = previews,
            selections = selections,
            longPresses = longPresses,
        )

        composeRule.onNode(hasClickAction()).performTouchInput { longClick() }
        composeRule.runOnIdle { assertEquals(listOf(file.path), longPresses.toList()) }
    }

    private fun showGrid(
        state: SortUiState,
        displayFiles: List<SortFile> = state.files,
        previews: MutableList<String>,
        selections: MutableList<String>,
        longPresses: MutableList<String>,
        rangeSelections: MutableList<String> = CopyOnWriteArrayList(),
    ) {
        composeRule.setContent {
            MaterialTheme {
                SortGridContent(
                    state = state,
                    displayFiles = displayFiles,
                    thumbSize = 120.dp,
                    thumbPx = 120,
                    modifier = Modifier.fillMaxSize(),
                    onRefresh = {},
                    onLoadThumbnail = { _, _ -> null },
                    onOpenPreview = { previews += it },
                    onTileTap = { selections += it },
                    onTileLongPress = { longPresses += it },
                    onSelectThroughHere = { rangeSelections += it },
                )
            }
        }
    }
}
