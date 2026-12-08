package com.mohammadjafari.sortview.ui.feed

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.ui.SortViewModel
import kotlinx.coroutines.flow.collect

/** Shows one localized completion summary for each newly completed feed batch. */
@Composable
internal fun FeedBatchSummaryEffect(vm: SortViewModel, snackbar: SnackbarHostState) {
    val context = LocalContext.current
    LaunchedEffect(vm, snackbar) {
        val shown = vm.feedBatchReports.value
            .filter { it.isComplete }
            .map { it.batchId }
            .toMutableSet()
        vm.feedBatchReports.collect { reports ->
            reports.forEach { report ->
                if (report.totalCount > 0 && report.isComplete && shown.add(report.batchId)) {
                    snackbar.showSnackbar(
                        context.getString(
                            R.string.feed_batch_send_summary,
                            report.movedCount,
                            report.totalCount,
                            report.failedCount,
                            report.skippedCount,
                        ),
                        duration = if (report.failedCount > 0) SnackbarDuration.Long else SnackbarDuration.Short,
                    )
                }
            }
        }
    }
}
