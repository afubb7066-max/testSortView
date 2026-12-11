package com.mohammadjafari.sortview.ui.feed

import android.content.Context
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.controller.FeedBatchFileStatus
import com.mohammadjafari.sortview.core.controller.FeedBatchSendReport
import com.mohammadjafari.sortview.ui.SortViewModel
import java.io.File
import kotlinx.coroutines.flow.collect

internal data class FeedBatchFailureDetails(val names: List<String>, val remainingCount: Int)

internal fun feedBatchFailureDetails(
    report: FeedBatchSendReport,
    maxNames: Int = 3,
): FeedBatchFailureDetails {
    val names = report.files.asSequence()
        .filter {
            it.status == FeedBatchFileStatus.FAILED ||
                it.status == FeedBatchFileStatus.BLOCKED_SPACE ||
                it.status == FeedBatchFileStatus.BLOCKED_DESTINATION
        }
        .map { File(it.path).name }
        .filter(String::isNotBlank)
        .toList()
    val visibleCount = maxNames.coerceAtLeast(0)
    return FeedBatchFailureDetails(names.take(visibleCount), (names.size - visibleCount).coerceAtLeast(0))
}

internal fun feedBatchSummaryMessage(context: Context, report: FeedBatchSendReport): String {
    val summary = context.getString(
        R.string.feed_batch_send_summary,
        report.movedCount,
        report.totalCount,
        report.failedCount,
        report.skippedCount,
    )
    val failures = feedBatchFailureDetails(report)
    if (failures.names.isEmpty()) return summary
    val names = failures.names.joinToString(", ")
    val visibleNames = if (failures.remainingCount > 0) {
        context.getString(R.string.feed_batch_send_failed_more, names, failures.remainingCount)
    } else {
        names
    }
    return "$summary\n${context.getString(R.string.feed_batch_send_failed_files, visibleNames)}"
}

/** Shows one localized completion summary and a batch-safe Undo action for each completed send. */
@Composable
internal fun FeedBatchSummaryEffect(
    vm: SortViewModel,
    snackbar: SnackbarHostState,
    onUndo: (paths: List<String>, journalRoundId: String?) -> Unit,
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
                        message = feedBatchSummaryMessage(context, report),
                        actionLabel = undoLabel.takeIf { report.movedCount > 0 && report.undoAvailable },
                        duration = if (report.failedCount > 0 || report.movedCount > 0) {
                            SnackbarDuration.Long
                        } else {
                            SnackbarDuration.Short
                        },
                    )
                    if (result == SnackbarResult.ActionPerformed && report.movedCount > 0) {
                        onUndo(
                            report.files.filter { it.status == FeedBatchFileStatus.MOVED }.map { it.path },
                            report.undoRoundId,
                        )
                    }
                }
            }
        }
    }
}
