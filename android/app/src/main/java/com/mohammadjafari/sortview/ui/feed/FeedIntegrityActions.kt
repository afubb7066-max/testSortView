package com.mohammadjafari.sortview.ui.feed

import androidx.compose.material3.SnackbarHostState
import com.mohammadjafari.sortview.core.controller.FeedBatchFileStatus
import com.mohammadjafari.sortview.ui.SortViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Captures the FeedScreen state callbacks without growing its already-large coordinator. */
internal fun integritySendAction(
    vm: SortViewModel,
    scope: CoroutineScope,
    snackbar: SnackbarHostState,
    isSending: () -> Boolean,
    onSendingChange: (Boolean) -> Unit,
    onPrepare: (String) -> Unit,
    onMoved: (Set<String>) -> Unit,
    onNotMoved: (Set<String>) -> Unit,
    failureMessage: String,
): (String, String) -> Unit = { path, destinationPath ->
    sendIntegrityFindingToCategory(
        vm = vm,
        path = path,
        destinationPath = destinationPath,
        scope = scope,
        snackbar = snackbar,
        sendBusy = isSending(),
        onSendBusyChange = onSendingChange,
        onPrepare = onPrepare,
        onMoved = onMoved,
        onNotMoved = onNotMoved,
        failureMessage = failureMessage,
    )
}

/** Enqueues a flagged feed item through FeedBatchSender and waits for its terminal per-file result. */
internal fun sendIntegrityFindingToCategory(
    vm: SortViewModel,
    path: String,
    destinationPath: String,
    scope: CoroutineScope,
    snackbar: SnackbarHostState,
    sendBusy: Boolean,
    onSendBusyChange: (Boolean) -> Unit,
    onPrepare: (String) -> Unit,
    onMoved: (Set<String>) -> Unit,
    onNotMoved: (Set<String>) -> Unit,
    failureMessage: String,
) {
    if (sendBusy) return
    onSendBusyChange(true)
    onPrepare(path)
    scope.launch {
        try {
            val queued = vm.sendPathsToCategory(listOf(path), destinationPath)
            val completed = if (queued.isComplete) {
                queued
            } else {
                vm.feedBatchReports.first { reports ->
                    reports.firstOrNull { it.batchId == queued.batchId }?.isComplete == true
                }.first { it.batchId == queued.batchId }
            }
            val moved = completed.files
                .filter { it.status == FeedBatchFileStatus.MOVED }
                .mapTo(LinkedHashSet()) { it.path }
            if (moved.isNotEmpty()) onMoved(moved)
            val notMoved = completed.files
                .filterNot { it.status == FeedBatchFileStatus.MOVED }
                .mapTo(LinkedHashSet()) { it.path }
            if (notMoved.isNotEmpty()) onNotMoved(notMoved)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            onNotMoved(setOf(path))
            snackbar.showSnackbar(failureMessage)
        } finally {
            onSendBusyChange(false)
        }
    }
}
