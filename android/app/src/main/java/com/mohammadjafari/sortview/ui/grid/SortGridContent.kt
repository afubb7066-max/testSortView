package com.mohammadjafari.sortview.ui.grid

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.model.statusOf
import com.mohammadjafari.sortview.ui.resolveStatus
import com.mohammadjafari.sortview.ui.sort.FileTile

/** Pull-to-refresh grid surface, including the existing tile rendering and gesture routing. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun SortGridContent(
    state: SortUiState,
    displayFiles: List<SortFile> = state.files,
    gridState: LazyGridState? = null,
    thumbSize: Dp,
    thumbPx: Int,
    modifier: Modifier = Modifier,
    onRefresh: () -> Unit,
    onLoadThumbnail: suspend (SortFile, Int) -> Bitmap?,
    onOpenPreview: (String) -> Unit,
    onTileTap: (String) -> Unit,
    onTileLongPress: (String) -> Unit,
    onSelectThroughHere: (String) -> Unit,
) {
    val listState = gridState ?: rememberLazyGridState()
    PullToRefreshBox(
        isRefreshing = state.scanning,
        onRefresh = onRefresh,
        modifier = modifier,
    ) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = thumbSize),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(8.dp),
        ) {
            items(displayFiles, key = { it.path }) { file ->
                FileTile(
                    file = file,
                    selected = file.path in state.selection,
                    moving = file.path in state.movingPaths,
                    failed = file.path in state.errorPaths,
                    thumbLoader = onLoadThumbnail,
                    thumbPx = thumbPx,
                    thumbGeneration = state.thumbGeneration,
                    tileHeight = thumbSize,
                    onClick = {
                        if (state.selectionMode) {
                            if (state.selectionRangeArmed) onSelectThroughHere(file.path) else onTileTap(file.path)
                        } else {
                            onOpenPreview(file.path)
                        }
                    },
                    onLongClick = { onTileLongPress(file.path) },
                )
            }
        }
    }
}

/** Selection-mode actions shown above the grid. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GridSelectionToolbar(
    selection: Set<String>,
    rangeSelectionArmed: Boolean,
    onPreview: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onToggleRangeSelection: () -> Unit,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start,
        ) {
            Text(
                text = context.resolveStatus(statusOf(R.string.sel_count, "n" to selection.size)),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            if (selection.size == 1) {
                TextButton(onClick = { onPreview(selection.first()) }) {
                    Text(stringResource(R.string.preview_title))
                }
            }
            IconButton(onClick = onExit) {
                Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.action_cancel))
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            TextButton(onClick = onSelectAll) { Text(stringResource(R.string.sel_select_all)) }
            TextButton(onClick = onClear) { Text(stringResource(R.string.sel_clear)) }
            TextButton(
                onClick = onToggleRangeSelection,
                enabled = selection.isNotEmpty(),
            ) {
                Text(
                    stringResource(
                        if (rangeSelectionArmed) R.string.sel_range_armed else R.string.sel_range_select,
                    ),
                )
            }
        }
        if (rangeSelectionArmed) {
            Text(
                text = stringResource(R.string.sel_range_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
            )
        }
    }
}
