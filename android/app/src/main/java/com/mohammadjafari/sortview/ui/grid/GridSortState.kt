package com.mohammadjafari.sortview.ui.grid

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.data.session.FolderSession
import com.mohammadjafari.sortview.ui.feed.FeedSortMode
import kotlinx.coroutines.flow.first

internal data class GridSortUiState(
    val files: List<SortFile>,
    val mode: FeedSortMode,
    val isLoading: Boolean,
)

private data class GridFilesSnapshot(
    val sourceFiles: List<SortFile>,
    val sortedFiles: List<SortFile>,
    val pendingAnchor: GridScrollAnchor?,
)

private data class GridScrollAnchor(
    val sessionKey: Pair<String, String>?,
    val path: String,
    val scrollOffset: Int,
)

/** Sorts the main grid with the same persisted per-folder mode used by the feed. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun rememberGridSortState(
    sourceFiles: List<SortFile>,
    session: FolderSession?,
    gridState: LazyGridState,
    isScanning: Boolean,
    refreshGeneration: Int,
    sortFiles: suspend (List<SortFile>, FeedSortMode, Long) -> List<SortFile>,
): GridSortUiState {
    val mode = FeedSortMode.fromStorageKey(session?.sortMode)
    val seed = session?.randomSeed ?: 0L
    val sessionKey = session?.let { it.volumeId to it.folderPath }
    var snapshot by remember { mutableStateOf<GridFilesSnapshot?>(null) }
    var appliedSessionKey by remember { mutableStateOf<Pair<String, String>?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    val displayedFiles = snapshot
        ?.takeIf { it.sourceFiles == sourceFiles }
        ?.sortedFiles
        ?: sourceFiles
    val latestDisplayedFiles by rememberUpdatedState(displayedFiles)
    val latestIsScanning by rememberUpdatedState(isScanning)
    val latestSortFiles by rememberUpdatedState(sortFiles)

    LaunchedEffect(sourceFiles, sessionKey, mode, seed, refreshGeneration) {
        val carriedAnchor = snapshot?.pendingAnchor?.takeIf { it.sessionKey == sessionKey }
        val anchor = carriedAnchor ?: if (appliedSessionKey == sessionKey) {
            captureGridScrollAnchor(
                gridState,
                latestDisplayedFiles.ifEmpty { snapshot?.sortedFiles.orEmpty() },
                sessionKey,
            )
        } else {
            null
        }

        if (sourceFiles.isEmpty() && latestIsScanning) {
            snapshot = GridFilesSnapshot(sourceFiles, emptyList(), anchor)
            isLoading = false
            return@LaunchedEffect
        }

        isLoading = sourceFiles.size > 1
        try {
            val sorted = latestSortFiles(sourceFiles, mode, seed)
            val resolvedAnchor = anchor?.takeIf { target -> sorted.any { it.path == target.path } }
            snapshot = GridFilesSnapshot(sourceFiles, sorted, resolvedAnchor)
            appliedSessionKey = sessionKey
        } finally {
            isLoading = false
        }
    }

    LaunchedEffect(displayedFiles, snapshot?.pendingAnchor, sessionKey, sourceFiles, isScanning, snapshot) {
        val currentSnapshot = snapshot ?: return@LaunchedEffect
        val anchor = currentSnapshot.pendingAnchor ?: return@LaunchedEffect
        if (anchor.sessionKey != sessionKey) {
            snapshot = currentSnapshot.copy(pendingAnchor = null)
            return@LaunchedEffect
        }
        if (isScanning || currentSnapshot.sourceFiles != sourceFiles) return@LaunchedEffect

        val index = displayedFiles.indexOfFirst { it.path == anchor.path }
        if (index < 0) {
            snapshot = currentSnapshot.copy(pendingAnchor = null)
            return@LaunchedEffect
        }
        snapshotFlow {
            val visibleItems = gridState.layoutInfo.visibleItemsInfo
            visibleItems.isNotEmpty() && visibleItems.all { item ->
                displayedFiles.getOrNull(item.index)?.path == item.key
            }
        }.first { it }
        // Use the next remeasure, so the target wins over LazyGrid's stable-key
        // correction when the reordered items change positions.
        gridState.requestScrollToItem(index, anchor.scrollOffset)
        if (snapshot === currentSnapshot) {
            snapshot = currentSnapshot.copy(pendingAnchor = null)
        }
    }

    return GridSortUiState(files = displayedFiles, mode = mode, isLoading = isLoading)
}

@OptIn(ExperimentalFoundationApi::class)
private fun captureGridScrollAnchor(
    gridState: LazyGridState,
    displayedFiles: List<SortFile>,
    sessionKey: Pair<String, String>?,
): GridScrollAnchor? {
    val visiblePath = gridState.layoutInfo.visibleItemsInfo.firstOrNull()?.key as? String
    val path = visiblePath ?: displayedFiles.getOrNull(gridState.firstVisibleItemIndex)?.path ?: return null
    return GridScrollAnchor(
        sessionKey = sessionKey,
        path = path,
        scrollOffset = gridState.firstVisibleItemScrollOffset,
    )
}
