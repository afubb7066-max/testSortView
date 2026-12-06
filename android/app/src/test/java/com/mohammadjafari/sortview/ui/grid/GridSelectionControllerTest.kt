package com.mohammadjafari.sortview.ui.grid

import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.media.MediaGroup
import org.junit.Assert.assertEquals
import org.junit.Test

class GridSelectionControllerTest {

    @Test
    fun tileTapTogglesOnlyTheRequestedPath() {
        val initial = SortUiState(selection = setOf("/a"), selectionMode = true)

        assertEquals(
            initial.copy(selection = setOf("/a", "/b")),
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
            initial.copy(selection = setOf("/a", "/b"), selectionMode = true),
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
            initial.copy(selection = setOf("/a", "/b"), selectionMode = true),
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
            initial.copy(selection = setOf("/c")),
            GridSelectionController.selectOnly(initial, "/c"),
        )
    }

    private fun file(path: String) = SortFile(path, path.substringAfterLast('/'), MediaGroup.OTHER)
}
