package com.mohammadjafari.sortview.ui.feed

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.ui.resolveStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/** Replaces the feed's Undo-in-progress snackbar with the localized terminal result. */
@Composable
internal fun FeedUndoFeedbackEffect(
    state: StateFlow<SortUiState>,
    snackbar: SnackbarHostState,
) {
    val context = LocalContext.current
    val undoingMessage = stringResource(R.string.msg_undoing_last_move)

    LaunchedEffect(state, snackbar, undoingMessage) {
        var wasUndoActive = false
        var progressSnackbar: Job? = null

        if (state.value.undoActive) {
            wasUndoActive = true
            progressSnackbar = launch {
                snackbar.showSnackbar(
                    message = undoingMessage,
                    duration = SnackbarDuration.Indefinite,
                )
            }
        }

        state.collect { latest ->
            if (latest.undoActive) {
                if (!wasUndoActive) {
                    progressSnackbar = launch {
                        snackbar.showSnackbar(
                            message = undoingMessage,
                            duration = SnackbarDuration.Indefinite,
                        )
                    }
                }
            } else if (wasUndoActive) {
                progressSnackbar?.cancelAndJoin()
                progressSnackbar = null
                val resolved = context.resolveStatus(latest.status)
                val result = resolved.takeUnless { it.isBlank() || it == undoingMessage }
                    ?: context.getString(R.string.msg_nothing_to_undo)
                snackbar.showSnackbar(message = result, duration = SnackbarDuration.Long)
            }
            wasUndoActive = latest.undoActive
        }
    }
}
