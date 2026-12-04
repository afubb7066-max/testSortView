package com.mohammadjafari.sortview.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import com.mohammadjafari.sortview.core.i18n.resolveStatus
import com.mohammadjafari.sortview.core.model.statusOf
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.media.groupForExtension
import com.mohammadjafari.sortview.ui.sort.CategoryChip
import com.mohammadjafari.sortview.ui.sort.FileTile
import com.mohammadjafari.sortview.ui.sort.SortHeaderBar
import com.mohammadjafari.sortview.ui.sort.SortSharedDialogs
import com.mohammadjafari.sortview.ui.sort.ThemeCircleButton
import com.mohammadjafari.sortview.ui.sort.ToolsMenu
import com.mohammadjafari.sortview.ui.sort.confirmHaptic
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * Main grid sorting coordinator (decomposed in Phase 4C).
 *
 * Header/theme/tools controls, file tiles, category chips, and shared
 * management dialogs live under `ui/sort/`; pure label/formatting helpers live
 * in `:core:model` (`SortLogic.kt`).
 */
@OptIn(
    ExperimentalFoundationApi::class,
    ExperimentalLayoutApi::class,
    ExperimentalMaterial3Api::class,
)
@Composable
fun SortScreen(vm: SortViewModel, onOpenFeed: () -> Unit = {}, onBackToSetup: () -> Unit = {}) {
    val st by vm.state.collectAsState()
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

        if (st.scanning) {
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
            FilterChip(
                selected = st.sortByName,
                onClick = { vm.setSortByName(true) },
                label = { Text(stringResource(R.string.sort_name)) },
            )
            FilterChip(
                selected = !st.sortByName,
                onClick = { vm.setSortByName(false) },
                label = { Text(stringResource(R.string.sort_type)) },
            )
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
            ToolsMenu(vm)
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
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = context.resolveStatus(statusOf(R.string.sel_count, "n" to st.selection.size)),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                if (st.selection.size == 1) {
                    TextButton(onClick = { vm.openPreview(st.selection.first()) }) {
                        Text(stringResource(R.string.preview_title))
                    }
                }
                TextButton(onClick = { vm.selectAll() }) { Text(stringResource(R.string.sel_select_all)) }
                TextButton(onClick = { vm.clearSelection() }) { Text(stringResource(R.string.sel_clear)) }
                IconButton(onClick = { vm.exitSelectionMode() }) {
                    Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.action_cancel))
                }
            }
        }

        PullToRefreshBox(
            isRefreshing = st.scanning,
            onRefresh = { vm.refresh() },
            modifier = Modifier.fillMaxWidth().weight(1f),
        ) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = thumbDp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(8.dp),
            ) {
                items(st.files, key = { it.path }) { file ->
                    FileTile(
                        file = file,
                        selected = file.path in st.selection,
                        moving = file.path in st.movingPaths,
                        failed = file.path in st.errorPaths,
                        thumbLoader = { target, reqPx -> vm.loadThumbnail(target, reqPx) },
                        thumbPx = thumbPx,
                        thumbGeneration = st.thumbGeneration,
                        tileHeight = thumbDp,
                        onClick = {
                            if (st.selectionMode) vm.onTileTap(file.path) else vm.openPreview(file.path)
                        },
                        onLongClick = { vm.onTileLongPress(file.path) },
                    )
                }
            }
        }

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
                                    vm.onCategoryTap(idx)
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
