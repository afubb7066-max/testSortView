package com.mohammadjafari.sortview.ui.grid

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.core.model.StatusMessage
import com.mohammadjafari.sortview.ui.SortViewModel
import com.mohammadjafari.sortview.ui.feed.FeedBatchSummaryEffect
import com.mohammadjafari.sortview.ui.resolveStatus

/** Grid status plus batch completion/rejection feedback and its Undo action. */
@Composable
internal fun GridBatchFeedback(vm: SortViewModel, status: StatusMessage?) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    FeedBatchSummaryEffect(vm, snackbar) { vm.undoFeedLast() }
    Column {
        SnackbarHost(hostState = snackbar, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp))
        Text(
            text = context.resolveStatus(status),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
