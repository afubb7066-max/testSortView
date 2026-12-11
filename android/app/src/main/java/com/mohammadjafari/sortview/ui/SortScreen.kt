package com.mohammadjafari.sortview.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.media.groupForExtension
import com.mohammadjafari.sortview.ui.feed.FeedSortMode
import com.mohammadjafari.sortview.ui.feed.FeedSortSheet
import com.mohammadjafari.sortview.ui.feed.labelResource
import com.mohammadjafari.sortview.ui.feed.sortFilesForMode
import com.mohammadjafari.sortview.ui.grid.GridSelectionToolbar
import com.mohammadjafari.sortview.ui.grid.SortGridContent
import com.mohammadjafari.sortview.ui.grid.rememberGridSortState
import com.mohammadjafari.sortview.ui.sort.CategoryChip
import com.mohammadjafari.sortview.ui.sort.SortHeaderBar
import com.mohammadjafari.sortview.ui.sort.SortSharedDialogs
import com.mohammadjafari.sortview.ui.sort.ThemeCircleButton
import com.mohammadjafari.sortview.ui.sort.ToolsMenu
import com.mohammadjafari.sortview.ui.sort.confirmHaptic
import java.io.File
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.delay

/**
 * Main grid sorting coordinator (decomposed in Phase 4C).
 *
 * Header/theme/tools controls, file tiles, category chips, and shared
 * management dialogs live under `ui/sort/`; pure label/formatting helpers live
 * in `:core:model` (`SortLogic.kt`).
 */
@OptIn(
    ExperimentalLayoutApi::class,
    ExperimentalMaterial3Api::class,
)
@Composable
fun SortScreen(
    vm: SortViewModel,
    onOpenFeed: () -> Unit = {},
    onBackToSetup: () -> Unit = {},
    onOpenCorrupt: () -> Unit = {},
) {
    val st by vm.state.collectAsState()
    val feedSession by vm.feedSession.collectAsState()
    val gridState = rememberLazyGridState()
    val gridSort = rememberGridSortState(
        sourceFiles = st.files,
        session = feedSession,
        gridState = gridState,
        isScanning = st.scanning,
        refreshGeneration = st.thumbGeneration,
        sortFiles = { files, mode, seed -> sortFilesForMode(vm, files, mode, seed) },
    )
    val gridPaths = remember(gridSort.files) { gridSort.files.map { it.path } }
    var showSortSheet by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val view = LocalView.current

    BackHandler(enabled = st.selectionMode) { vm.exitSelectionMode() }
    BackHandler(enabled = !st.selectionMode) { onBackToSetup() }

    val thumbDp = st.thumbSize.dp
    val density = LocalDensity.current
    val thumbPx = remember(st.thumbSize, density) {
        with(density) { thumbDp.toPx().roundToInt() }
    }
    var filterFieldFocused by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || filterFieldFocused) return@onPreviewKeyEvent false
                if (e.isCtrlPressed && e.key == Key.Z) {
                    confirmHaptic(view)
                    vm.undoLastMove()
                    return@onPreviewKeyEvent true
                }
                val digit = keyToDigit(e.key)
                if (digit >= 0) {
                    confirmHaptic(view)
                    vm.onDigit(digit)
                    true
                } else {
                    false
                }
            },
    ) {
        SortHeaderBar(vm = vm, st = st, onOpenFeed = onOpenFeed, onBackToSetup = onBackToSetup)

        if (st.scanning || gridSort.isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp))
        }

        var filterUi by rememberSaveable { mutableStateOf(st.filterText) }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = filterUi,
                onValueChange = { filterUi = it },
                modifier = Modifier.weight(1f).onFocusChanged { filterFieldFocused = it.hasFocus },
                placeholder = {
                    Text(
                        text = stringResource(R.string.filter_hint),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall,
            )
            TextButton(
                onClick = { showSortSheet = true },
                enabled = feedSession != null,
            ) {
                Text(
                    stringResource(
                        R.string.sort_order_current,
                        stringResource(gridSort.mode.labelResource()),
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        LaunchedEffect(filterUi) {
            delay(350)
            vm.applyFilter(filterUi)
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.lbl_thumb),
                style = MaterialTheme.typography.labelMedium,
            )
            var thumbUi by remember(st.thumbSize) { mutableFloatStateOf(st.thumbSize.toFloat()) }
            Slider(
                value = thumbUi,
                onValueChange = { thumbUi = it },
                onValueChangeFinished = { vm.setThumbSize(thumbUi.roundToInt()) },
                valueRange = SortViewModel.THUMB_MIN.toFloat()..SortViewModel.THUMB_MAX.toFloat(),
                modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
            )
            ThemeCircleButton(vm, st.theme)
            ToolsMenu(vm, onOpenCorrupt = onOpenCorrupt)
        }

        Text(
            text = context.resolveStatus(st.status),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        if (st.selectionMode) {
            GridSelectionToolbar(
                selection = st.selection,
                rangeSelectionArmed = st.selectionRangeArmed,
                onPreview = vm::openPreview,
                onSelectAll = vm::selectAll,
                onClear = vm::clearSelection,
                onToggleRangeSelection = vm::toggleRangeSelection,
                onExit = vm::exitSelectionMode,
            )
        }

        SortGridContent(
            state = st,
            displayFiles = gridSort.files,
            gridState = gridState,
            thumbSize = thumbDp,
            thumbPx = thumbPx,
            modifier = Modifier.fillMaxWidth().weight(1f),
            onRefresh = { vm.refresh() },
            onLoadThumbnail = { target, reqPx -> vm.loadThumbnail(target, reqPx) },
            onOpenPreview = vm::openPreview,
            onTileTap = vm::onTileTap,
            onTileLongPress = vm::onTileLongPress,
            onSelectThroughHere = { path -> vm.selectThroughHere(path, gridPaths) },
        )

        Surface(tonalElevation = 2.dp) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.panel_categories),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            confirmHaptic(view)
                            vm.undoLastMove()
                        },
                        enabled = st.canUndo,
                    ) { Text(stringResource(R.string.btn_undo_move)) }
                    if (st.busy) {
                        TextButton(onClick = { vm.cancelTransfers() }) {
                            Text(stringResource(R.string.btn_cancel_transfers))
                        }
                    }
                    TextButton(onClick = { vm.startAddCategory() }) {
                        Text(stringResource(R.string.btn_add_category))
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 160.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        st.categories.forEachIndexed { idx, cat ->
                            CategoryChip(
                                idx = idx,
                                cat = cat,
                                menuOpen = st.categoryMenuFor == idx,
                                onDismissMenu = { vm.dismissCategoryMenu() },
                                onAction = { action -> vm.onCategoryMenuAction(action, idx) },
                                onClick = {
                                    confirmHaptic(view)
                                    if (st.selectionMode && st.selection.isNotEmpty()) vm.sendSelectionToCategory(cat.path)
                                    else vm.onCategoryTap(idx)
                                },
                                onLongClick = { vm.openCategoryMenu(idx) },
                            )
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.hint_categories_tap),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    SortSharedDialogs(vm = vm, st = st)

    if (showSortSheet) {
        FeedSortSheet(
            selectedMode = gridSort.mode,
            titleResource = R.string.sort_grid_title,
            onSelectMode = { mode ->
                vm.setFeedSortMode(mode, feedSession?.randomSeed ?: 0L)
                showSortSheet = false
            },
            onReshuffle = {
                vm.setFeedSortMode(FeedSortMode.RANDOM, Random.nextLong())
                showSortSheet = false
            },
            onDismiss = { showSortSheet = false },
        )
    }

    st.previewPath?.let { p ->
        val pf = st.files.firstOrNull { it.path == p } ?: run {
            val f = File(p)
            SortFile(
                path = f.absolutePath,
                name = f.name,
                group = groupForExtension(Paths.splitName(f.name).second.drop(1)),
            )
        }
        PreviewDialog(vm, pf, st.thumbGeneration)
    }
}

private fun keyToDigit(key: Key): Int = when (key) {
    Key.Zero -> 0
    Key.One -> 1
    Key.Two -> 2
    Key.Three -> 3
    Key.Four -> 4
    Key.Five -> 5
    Key.Six -> 6
    Key.Seven -> 7
    Key.Eight -> 8
    Key.Nine -> 9
    else -> -1
}
