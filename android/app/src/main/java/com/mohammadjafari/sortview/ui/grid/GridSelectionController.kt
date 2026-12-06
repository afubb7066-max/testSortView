package com.mohammadjafari.sortview.ui.grid

import com.mohammadjafari.sortview.core.model.SortUiState

/** Pure state transitions for grid selection, kept separate from the screen and ViewModel facade. */
internal object GridSelectionController {

    fun onTileTap(state: SortUiState, path: String): SortUiState {
        val selection = if (path in state.selection) state.selection - path else state.selection + path
        return state.copy(selection = selection)
    }

    fun onTileLongPress(state: SortUiState, path: String): SortUiState =
        state.copy(selectionMode = true, selection = state.selection + path)

    fun exitSelectionMode(state: SortUiState): SortUiState =
        state.copy(selectionMode = false, selection = emptySet())

    fun selectAll(state: SortUiState): SortUiState =
        state.copy(selectionMode = true, selection = state.files.map { it.path }.toSet())

    fun clearSelection(state: SortUiState): SortUiState = state.copy(selection = emptySet())

    /** Opening preview selects only that item but intentionally preserves selection mode. */
    fun selectOnly(state: SortUiState, path: String): SortUiState =
        state.copy(selection = setOf(path))
}
