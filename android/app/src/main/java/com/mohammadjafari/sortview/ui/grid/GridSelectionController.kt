package com.mohammadjafari.sortview.ui.grid

import com.mohammadjafari.sortview.core.model.SortUiState

/** Pure state transitions for grid selection, kept separate from the screen and ViewModel facade. */
internal object GridSelectionController {

    fun onTileTap(state: SortUiState, path: String): SortUiState {
        val selection = if (path in state.selection) state.selection - path else state.selection + path
        val anchor = if (path in state.selection) {
            state.selectionAnchorPath?.takeIf { it in selection } ?: selection.lastOrNull()
        } else {
            path
        }
        return state.copy(selection = selection, selectionAnchorPath = anchor, selectionRangeArmed = false)
    }

    fun onTileLongPress(state: SortUiState, path: String): SortUiState =
        state.copy(
            selectionMode = true,
            selection = state.selection + path,
            selectionAnchorPath = path,
            selectionRangeArmed = false,
        )

    fun toggleRangeSelection(state: SortUiState): SortUiState =
        state.copy(selectionRangeArmed = state.selection.isNotEmpty() && !state.selectionRangeArmed)

    /** Adds the inclusive display-order range from the last selected file to [path]. */
    fun selectThroughHere(state: SortUiState, orderedPaths: List<String>, path: String): SortUiState {
        val targetIndex = orderedPaths.indexOf(path)
        if (targetIndex !in orderedPaths.indices) return state.copy(selectionRangeArmed = false)
        val anchorPath = state.selectionAnchorPath?.takeIf { it in state.selection && it in orderedPaths }
            ?: state.selection.lastOrNull { it in orderedPaths }
        val anchorIndex = anchorPath?.let(orderedPaths::indexOf) ?: -1
        val range = if (anchorIndex in orderedPaths.indices) {
            orderedPaths.subList(minOf(anchorIndex, targetIndex), maxOf(anchorIndex, targetIndex) + 1)
        } else {
            listOf(path)
        }
        return state.copy(
            selectionMode = true,
            selection = state.selection + range,
            selectionAnchorPath = path,
            selectionRangeArmed = false,
        )
    }

    fun exitSelectionMode(state: SortUiState): SortUiState =
        state.copy(
            selectionMode = false,
            selection = emptySet(),
            selectionAnchorPath = null,
            selectionRangeArmed = false,
        )

    fun selectAll(state: SortUiState): SortUiState {
        val paths = state.files.map { it.path }
        return state.copy(
            selectionMode = true,
            selection = paths.toSet(),
            selectionAnchorPath = paths.lastOrNull(),
            selectionRangeArmed = false,
        )
    }

    fun clearSelection(state: SortUiState): SortUiState =
        state.copy(selection = emptySet(), selectionAnchorPath = null, selectionRangeArmed = false)

    /** Opening preview selects only that item but intentionally preserves selection mode. */
    fun selectOnly(state: SortUiState, path: String): SortUiState =
        state.copy(selection = setOf(path), selectionAnchorPath = path, selectionRangeArmed = false)
}
