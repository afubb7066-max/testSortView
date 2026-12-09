package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.content.Context
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.data.FeedPrefs
import com.mohammadjafari.sortview.ui.SortViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal const val FEED_TOOLS_SHOW_REVIEWED_SWITCH_TAG = "feed-tools-show-reviewed-switch"
internal const val FEED_TOOLS_SHEET_CONTENT_TEST_TAG = "feed-tools-sheet-content"

@Stable
internal class FeedToolsUiState {
    var showReviewed by mutableStateOf(false)
    var showToolsSheet by mutableStateOf(false)
}

@Composable
internal fun rememberFeedToolsUiState(): FeedToolsUiState = remember { FeedToolsUiState() }

/** Rail actions plus the tools sheet, kept outside FeedScreen to protect its file-size budget. */
@Composable
internal fun BoxScope.FeedRailAndTools(
    vm: SortViewModel,
    state: SortUiState,
    prefs: FeedPrefs,
    currentFile: SortFile?,
    currentIsMedia: Boolean,
    soundOn: Boolean,
    feedUndoDepth: Int,
    toolsState: FeedToolsUiState,
    snackbar: SnackbarHostState,
    onOpenSend: () -> Unit,
    onUndoLast: () -> Unit,
    onToggleSound: () -> Unit,
    onSelectRange: () -> Unit,
    onOpenWith: (SortFile) -> Unit,
    onOpenCorrupt: () -> Unit = {},
    onToggleAutoplay: () -> Unit = {},
    onToggleLoop: () -> Unit = {},
    onToggleQuickDock: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    FeedBatchSummaryEffect(vm, snackbar)
    FeedQuickShortcutBar(
        selectedIds = prefs.quickShortcuts,
        currentFile = currentFile,
        currentReviewed = currentFile?.path?.let(state.reviewedPaths::contains) == true,
        reviewedReady = state.reviewedStoreReady,
        showReviewed = toolsState.showReviewed,
        soundOn = prefs.soundOn,
        autoplay = prefs.autoplay,
        loop = prefs.loop,
        quickDockShown = prefs.showQuickDock,
        onOpenWith = onOpenWith,
        onFindCorrupt = onOpenCorrupt,
        onSelectRange = onSelectRange,
        onToggleReviewed = { file -> toggleReviewedWithUndo(vm, file.path, scope, snackbar, context) },
        onToggleShowReviewed = { toolsState.showReviewed = !toolsState.showReviewed },
        onToggleSound = onToggleSound,
        onToggleAutoplay = onToggleAutoplay,
        onToggleLoop = onToggleLoop,
        onToggleQuickDock = onToggleQuickDock,
        onOpenSettings = onOpenSettings,
    )
    FeedRightRail(
        currentFile = currentFile,
        currentIsMedia = currentIsMedia,
        soundOn = soundOn,
        feedUndoDepth = feedUndoDepth,
        reviewedReady = state.reviewedStoreReady,
        currentReviewed = currentFile?.path?.let(state.reviewedPaths::contains) == true,
        onOpenSend = onOpenSend,
        onUndoLast = onUndoLast,
        onToggleSound = onToggleSound,
        onToggleReviewed = { file -> toggleReviewedWithUndo(vm, file.path, scope, snackbar, context) },
        onOpenTools = { toolsState.showToolsSheet = true },
    )
    if (toolsState.showToolsSheet) {
        FeedToolsSheet(
            reviewedCount = state.reviewedCount,
            showReviewed = toolsState.showReviewed,
            currentFile = currentFile,
            onShowReviewedChange = { toolsState.showReviewed = it },
            onClearReviewed = { clearReviewed(vm, scope, snackbar, context) },
            onSelectRange = {
                toolsState.showToolsSheet = false
                onSelectRange()
            },
            onOpenWith = { file ->
                toolsState.showToolsSheet = false
                onOpenWith(file)
            },
            onFindCorrupt = {
                toolsState.showToolsSheet = false
                onOpenCorrupt()
            },
            onDismiss = { toolsState.showToolsSheet = false },
        )
    }
}

internal fun toggleReviewedWithUndo(
    vm: SortViewModel,
    path: String,
    scope: CoroutineScope,
    snackbar: SnackbarHostState,
    context: Context,
) {
    scope.launch {
        val wasReviewed = try {
            vm.toggleReviewed(path)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            snackbar.showSnackbar(context.getString(R.string.feed_reviewed_update_failed))
            return@launch
        }
        val result = snackbar.showSnackbar(
            message = context.getString(
                if (wasReviewed) R.string.feed_reviewed_unmarked else R.string.feed_reviewed_marked,
            ),
            actionLabel = context.getString(R.string.feed_reviewed_undo),
            duration = SnackbarDuration.Short,
        )
        if (result == SnackbarResult.ActionPerformed) {
            try {
                vm.setReviewed(path, wasReviewed)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                snackbar.showSnackbar(context.getString(R.string.feed_reviewed_update_failed))
            }
        }
    }
}

private fun clearReviewed(
    vm: SortViewModel,
    scope: CoroutineScope,
    snackbar: SnackbarHostState,
    context: Context,
) {
    scope.launch {
        try {
            vm.clearReviewed()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            snackbar.showSnackbar(context.getString(R.string.feed_reviewed_update_failed))
        }
    }
}

/** Reviewed counter/toggle, confirmed clear, preserved Open-with action and future-tool slots. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FeedToolsSheet(
    reviewedCount: Int,
    showReviewed: Boolean,
    currentFile: SortFile?,
    onShowReviewedChange: (Boolean) -> Unit,
    onClearReviewed: () -> Unit,
    onOpenWith: (SortFile) -> Unit,
    onDismiss: () -> Unit,
    onSelectRange: () -> Unit = {},
    onFindCorrupt: () -> Unit = {},
) {
    var confirmClear by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .verticalScroll(rememberScrollState())
                .testTag(FEED_TOOLS_SHEET_CONTENT_TEST_TAG)
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            Text(stringResource(R.string.feed_tools_title), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.feed_reviewed_count, reviewedCount),
                style = MaterialTheme.typography.titleSmall,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.feed_show_reviewed), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.feed_show_reviewed_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = showReviewed,
                    onCheckedChange = onShowReviewedChange,
                    modifier = Modifier.testTag(FEED_TOOLS_SHOW_REVIEWED_SWITCH_TAG),
                )
            }
            TextButton(
                onClick = { confirmClear = true },
                enabled = reviewedCount > 0,
            ) {
                Text(stringResource(R.string.feed_clear_reviewed))
            }
            currentFile?.let { file ->
                TextButton(onClick = { onOpenWith(file) }) {
                    Text(stringResource(R.string.feed_open_with))
                }
            }
            Spacer(Modifier.height(8.dp))
            HorizontalDivider()
            Spacer(Modifier.height(10.dp))
            Text(stringResource(R.string.feed_tools_more), style = MaterialTheme.typography.titleSmall)
            FeedToolsPlaceholder(R.string.feed_tools_sort)
            FeedToolsPlaceholder(R.string.feed_tools_filter)
            TextButton(onClick = onSelectRange, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.feed_tools_range))
            }
            TextButton(onClick = onFindCorrupt, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.feed_tools_corrupt))
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.feed_clear_reviewed_title)) },
            text = { Text(stringResource(R.string.feed_clear_reviewed_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClear = false
                        onClearReviewed()
                    },
                ) { Text(stringResource(R.string.feed_clear_reviewed_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun FeedToolsPlaceholder(label: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(label), style = MaterialTheme.typography.bodyMedium)
        Text(
            stringResource(R.string.feed_tools_coming_soon),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
