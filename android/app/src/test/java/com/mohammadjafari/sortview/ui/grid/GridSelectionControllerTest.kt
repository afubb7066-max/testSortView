package com.mohammadjafari.sortview.ui.grid

import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.media.MediaGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GridSelectionControllerTest {

    @Test
    fun tileTapTogglesOnlyTheRequestedPath() {
        val initial = SortUiState(selection = setOf("/a"), selectionMode = true)

        assertEquals(
            initial.copy(selection = setOf("/a", "/b"), selectionAnchorPath = "/b"),
            GridSelectionController.onTileTap(initial, "/b"),
        )
        assertEquals(
            initial.copy(selection = emptySet()),
            GridSelectionController.onTileTap(initial, "/a"),
        )
    }

    @Test
    fun longPressEntersSelectionModeAndKeepsExistingSelection() {
        val initial = SortUiState(selection = setOf("/a"), selectionMode = false)

        assertEquals(
            initial.copy(
                selection = setOf("/a", "/b"),
                selectionMode = true,
                selectionAnchorPath = "/b",
            ),
            GridSelectionController.onTileLongPress(initial, "/b"),
        )
    }

    @Test
    fun exitingSelectionModeClearsSelection() {
        val initial = SortUiState(selection = setOf("/a"), selectionMode = true)

        assertEquals(
            initial.copy(selection = emptySet(), selectionMode = false),
            GridSelectionController.exitSelectionMode(initial),
        )
    }

    @Test
    fun selectAllUsesCurrentFilesAndEntersSelectionMode() {
        val files = listOf(file("/a"), file("/b"))
        val initial = SortUiState(files = files, selection = setOf("/old"), selectionMode = false)

        assertEquals(
            initial.copy(
                selection = setOf("/a", "/b"),
                selectionMode = true,
                selectionAnchorPath = "/b",
            ),
            GridSelectionController.selectAll(initial),
        )
    }

    @Test
    fun clearSelectionPreservesSelectionMode() {
        val initial = SortUiState(selection = setOf("/a"), selectionMode = true)

        assertEquals(
            initial.copy(selection = emptySet()),
            GridSelectionController.clearSelection(initial),
        )
    }

    @Test
    fun previewSelectionReplacesOtherSelectionWithoutChangingMode() {
        val initial = SortUiState(selection = setOf("/a", "/b"), selectionMode = false)

        assertEquals(
            initial.copy(selection = setOf("/c"), selectionAnchorPath = "/c"),
            GridSelectionController.selectOnly(initial, "/c"),
        )
    }

    @Test
    fun toggleRangeSelectionArmsOnlyWhenThereIsAStartingSelection() {
        val selected = SortUiState(selection = setOf("/b"), selectionMode = true)
        assertEquals(
            selected.copy(selectionRangeArmed = true),
            GridSelectionController.toggleRangeSelection(selected),
        )
        assertEquals(
            SortUiState(),
            GridSelectionController.toggleRangeSelection(SortUiState()),
        )
    }

    @Test
    fun selectThroughHereAddsTheInclusiveRangeFromTheLastSelectedPath() {
        val paths = listOf("/a", "/b", "/c", "/d", "/e")
        val initial = SortUiState(
            files = paths.map(::file),
            selection = linkedSetOf("/a", "/c"),
            selectionMode = true,
            selectionAnchorPath = "/c",
            selectionRangeArmed = true,
        )

        val result = GridSelectionController.selectThroughHere(initial, paths, "/e")

        assertEquals(setOf("/a", "/c", "/d", "/e"), result.selection)
        assertEquals("/e", result.selectionAnchorPath)
        assertFalse(result.selectionRangeArmed)
        assertTrue(result.selectionMode)
    }

    @Test
    fun selectThroughHereWorksInReverseAndInvalidTargetDisarms() {
        val paths = listOf("/a", "/b", "/c", "/d")
        val initial = SortUiState(
            files = paths.map(::file),
            selection = setOf("/c"),
            selectionMode = true,
            selectionAnchorPath = "/c",
            selectionRangeArmed = true,
        )

        assertEquals(
            setOf("/a", "/b", "/c"),
            GridSelectionController.selectThroughHere(initial, paths, "/a").selection,
        )
        assertFalse(GridSelectionController.selectThroughHere(initial, paths, "/missing").selectionRangeArmed)
    }

    private fun file(path: String) = SortFile(path, path.substringAfterLast('/'), MediaGroup.OTHER)
}
