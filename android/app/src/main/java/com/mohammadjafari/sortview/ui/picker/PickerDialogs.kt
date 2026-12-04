package com.mohammadjafari.sortview.ui.picker

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.resolveNewFolderTarget
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Dialog for creating a new subfolder inside [current] without overwriting existing dirs. */
@Composable
internal fun NewFolderDialog(
    current: File?,
    errorRes: Int,
    onDismiss: () -> Unit,
    onCreated: (File) -> Unit,
    onError: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.browser_new_folder)) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.field_name)) },
                    singleLine = true,
                )
                if (errorRes != 0) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(errorRes),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && current != null,
                onClick = {
                    val dir = current ?: return@TextButton
                    scope.launch {
                        val target = resolveNewFolderTarget(dir, name)
                        val ok = withContext(Dispatchers.IO) {
                            try {
                                target.mkdirs()
                            } catch (_: Exception) {
                                false
                            }
                        }
                        if (ok) onCreated(target) else onError()
                    }
                },
            ) {
                Text(stringResource(R.string.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

/** Confirmation dialog raised when picking a whole storage root with subfolder scan on. */
@Composable
internal fun RootPickWarningDialog(
    onContinue: () -> Unit,
    onDisableSubfoldersAndContinue: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.picker_root_warn_title)) },
        text = { Text(stringResource(R.string.picker_root_warn_body)) },
        confirmButton = {
            TextButton(onClick = onContinue) {
                Text(stringResource(R.string.picker_root_warn_continue))
            }
        },
        dismissButton = {
            TextButton(onClick = onDisableSubfoldersAndContinue) {
                Text(stringResource(R.string.picker_root_warn_disable))
            }
        },
    )
}
