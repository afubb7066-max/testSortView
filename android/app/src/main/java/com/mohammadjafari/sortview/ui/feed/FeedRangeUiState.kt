package com.mohammadjafari.sortview.ui.feed

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.mohammadjafari.sortview.core.controller.FeedBatchFileStatus
import com.mohammadjafari.sortview.core.controller.FeedBatchSendReport
import com.mohammadjafari.sortview.ui.SortViewModel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Stable
internal class FeedRangeUiState {
    var showSheet by mutableStateOf(false)
    var initialPaths by mutableStateOf<List<String>?>(null)
    var anchor by mutableStateOf<FeedRangeAnchor?>(null)
    var feedChangedNotice by mutableStateOf(false)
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

/**
 * Reveals terminal non-moves from every feed batch. If a report contains a path still being
 * transferred by another batch, wait for that transfer to settle before changing its visibility.
 */
@Composable
internal fun FeedBatchVisibilityEffect(
    vm: SortViewModel,
    onBatchComplete: (FeedBatchSendReport, Set<String>) -> Unit,
) {
    val latestOnBatchComplete by rememberUpdatedState(onBatchComplete)
    val handledBatchIds = remember(vm) {
        vm.feedBatchReports.value.asSequence()
            .filter { it.isComplete }
            .mapTo(mutableSetOf()) { it.batchId }
    }
    LaunchedEffect(vm) {
        vm.feedBatchReports.collect { reports ->
            reports.forEach { report ->
                if (report.isComplete && handledBatchIds.add(report.batchId)) {
                    launch {
                        vm.state.first { state ->
                            report.files.none { it.path in state.pendingTransferPaths }
                        }
                        latestOnBatchComplete(report, vm.state.value.pendingTransferPaths)
                    }
                }
            }
        }
    }
}

/** Paths which can safely reappear after the batch and any overlapping transfer have settled. */
internal fun feedBatchPathsToReveal(
    report: FeedBatchSendReport,
    pendingTransferPaths: Set<String>,
): Set<String> = report.files.asSequence()
    .filter { it.status != FeedBatchFileStatus.MOVED && it.path !in pendingTransferPaths }
    .mapTo(LinkedHashSet()) { it.path }

/** Picks the next surviving page after a contiguous range, or the previous page at the end. */
internal fun nextFeedPathAfterRange(feedPaths: List<String>, rangePaths: List<String>): String? {
    val indexes = rangePaths.mapNotNull { path -> feedPaths.indexOf(path).takeIf { it >= 0 } }
    if (indexes.isEmpty()) return null
    val first = indexes.minOrNull() ?: return null
    val last = indexes.maxOrNull() ?: return null
    return feedPaths.getOrNull(last + 1) ?: feedPaths.take(first).lastOrNull { it !in rangePaths }
}
