package com.mohammadjafari.sortview.ui.feed

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.ui.SortViewModel
import kotlinx.coroutines.flow.collect

/** Shows one localized completion summary and a batch-safe Undo action for each completed send. */
@Composable
internal fun FeedBatchSummaryEffect(
    vm: SortViewModel,
    snackbar: SnackbarHostState,
    onUndo: () -> Unit,
) {
    val context = LocalContext.current
    val undoLabel = stringResource(R.string.btn_undo_move)
    LaunchedEffect(vm, snackbar) {
        val shown = vm.feedBatchReports.value
            .filter { it.isComplete }
            .map { it.batchId }
            .toMutableSet()
        vm.feedBatchReports.collect { reports ->
            reports.forEach { report ->
                if (report.totalCount > 0 && report.isComplete && shown.add(report.batchId)) {
                    val result = snackbar.showSnackbar(
                        message = context.getString(
                            R.string.feed_batch_send_summary,
                            report.movedCount,
                            report.totalCount,
                            report.failedCount,
                            report.skippedCount,
                        ),
                        actionLabel = undoLabel.takeIf { report.movedCount > 0 },
                        duration = if (report.failedCount > 0 || report.movedCount > 0) {
                            SnackbarDuration.Long
                        } else {
                            SnackbarDuration.Short
                        },
                    )
                    if (result == SnackbarResult.ActionPerformed && report.movedCount > 0) onUndo()
                }
            }
        }
    }
}
