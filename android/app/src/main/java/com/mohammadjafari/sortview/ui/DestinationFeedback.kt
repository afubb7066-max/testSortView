package com.mohammadjafari.sortview.ui

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.mohammadjafari.sortview.core.model.MsgKey

/** Shows actionable destination errors emitted by synchronous or queued transfer validation. */
@Composable
internal fun InvalidDestinationSnackbarEffect(
    status: StatusMessage?,
    snackbarHost: SnackbarHostState,
    includeCategoryValidation: Boolean = false,
) {
    val context = LocalContext.current
    LaunchedEffect(status) {
        val invalid = status?.parts?.any {
            it.msgKey == MsgKey.MSG_INVALID_DESTINATION_TRANSFER ||
                (includeCategoryValidation && it.msgKey == MsgKey.ERR_INVALID_CATEGORY_DESTINATION)
        } == true
        if (invalid) {
            snackbarHost.showSnackbar(
                message = context.resolveStatus(status),
                duration = SnackbarDuration.Long,
            )
        }
    }
}
