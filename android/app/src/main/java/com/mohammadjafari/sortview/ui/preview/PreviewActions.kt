package com.mohammadjafari.sortview.ui.preview

import android.content.Context
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.ui.resolveStatus
import com.mohammadjafari.sortview.ui.toLocalizedMessage
import com.mohammadjafari.sortview.core.model.statusOf
import com.mohammadjafari.sortview.media.EXECUTABLE_OPEN_EXTS
import com.mohammadjafari.sortview.media.SystemPlayer
import com.mohammadjafari.sortview.ui.SortFile
import com.mohammadjafari.sortview.ui.SortViewModel

/** "Open with system player" button with executable-extension confirmation dialog. */
@Composable
internal fun OpenWithSystemButton(vm: SortViewModel, file: SortFile) {
    val context = LocalContext.current
    var confirmExe by remember { mutableStateOf(false) }
    var openError by remember { mutableStateOf<String?>(null) }

    TextButton(onClick = {
        if (file.ext.lowercase() in EXECUTABLE_OPEN_EXTS) {
            confirmExe = true
        } else {
            openError = openWithSystem(vm, context, file)?.let { error ->
                context.resolveStatus(statusOf(R.string.err_cannot_open, "e" to error))
            }
        }
    }) {
        Text(stringResource(R.string.btn_open_with_system))
    }

    if (confirmExe) {
        AlertDialog(
            onDismissRequest = { confirmExe = false },
            title = { Text(stringResource(R.string.dlg_run_file_title)) },
            text = {
                Text(context.resolveStatus(statusOf(R.string.dlg_run_file_body, "name" to file.name)))
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmExe = false
                    openError = openWithSystem(vm, context, file)?.let { error ->
                        context.resolveStatus(statusOf(R.string.err_cannot_open, "e" to error))
                    }
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    confirmExe = false
                    vm.notifyOpeningCancelled()
                }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    openError?.let { error ->
        AlertDialog(
            onDismissRequest = { openError = null },
            title = { Text(stringResource(R.string.err_cannot_open_title)) },
            text = { Text(error) },
            confirmButton = {
                TextButton(onClick = { openError = null }) {
                    Text(stringResource(R.string.action_ok))
                }
            },
        )
    }
}

private fun openWithSystem(vm: SortViewModel, context: Context, file: SortFile): String? {
    val error = SystemPlayer.openWithSystemApp(context, file.path, file.ext)
    if (error == null) {
        vm.notifyOpenedWithSystemPlayer()
        return null
    }
    val message = error.toLocalizedMessage(context)
    vm.notifyCannotOpen(message)
    return message
}
