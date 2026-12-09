package com.mohammadjafari.sortview.ui.feed

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.mohammadjafari.sortview.core.controller.FeedBatchSendReport
import com.mohammadjafari.sortview.ui.SortViewModel
import kotlinx.coroutines.flow.collect
import androidx.compose.runtime.LaunchedEffect

@Stable
internal class FeedRangeUiState {
    var showSheet by mutableStateOf(false)
    var initialPaths by mutableStateOf<List<String>?>(null)
    var anchor by mutableStateOf<FeedRangeAnchor?>(null)
    var feedChangedNotice by mutableStateOf(false)
    var pendingBatchIds by mutableStateOf<Set<Long>>(emptySet())
}

@Composable
internal fun rememberFeedRangeUiState(): FeedRangeUiState = remember { FeedRangeUiState() }

internal fun FeedRangeUiState.showForPaths(paths: List<String>) {
    if (paths.isEmpty()) return
    anchor = null
    initialPaths = paths
    feedChangedNotice = false
    showSheet = true
}

internal fun FeedRangeUiState.beginAnchor(paths: List<String>, currentIndex: Int) {
    val created = FeedRangeSelector.beginAnchor(paths, currentIndex) ?: return
    showSheet = false
    initialPaths = null
    anchor = created
    feedChangedNotice = false
}

/** Reveals files whose batch send ended unsuccessfully, while successful files leave the source list. */
@Composable
internal fun FeedRangeBatchVisibilityEffect(
    vm: SortViewModel,
    pendingBatchIds: Set<Long>,
    onBatchComplete: (FeedBatchSendReport) -> Unit,
) {
    val latestOnBatchComplete by rememberUpdatedState(onBatchComplete)
    val handledBatchIds = remember(vm) { mutableSetOf<Long>() }
    LaunchedEffect(vm, pendingBatchIds) {
        vm.feedBatchReports.collect { reports ->
            reports.forEach { report ->
                if (report.batchId in pendingBatchIds && report.isComplete && handledBatchIds.add(report.batchId)) {
                    latestOnBatchComplete(report)
                }
            }
        }
    }
}

/** Picks the next surviving page after a contiguous range, or the previous page at the end. */
internal fun nextFeedPathAfterRange(feedPaths: List<String>, rangePaths: List<String>): String? {
    val indexes = rangePaths.mapNotNull { path -> feedPaths.indexOf(path).takeIf { it >= 0 } }
    if (indexes.isEmpty()) return null
    val first = indexes.minOrNull() ?: return null
    val last = indexes.maxOrNull() ?: return null
    return feedPaths.getOrNull(last + 1) ?: feedPaths.take(first).lastOrNull { it !in rangePaths }
}
