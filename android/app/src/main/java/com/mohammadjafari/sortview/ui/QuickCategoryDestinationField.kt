package com.mohammadjafari.sortview.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import java.io.File

/** Reuses the existing system tree picker and resolves picks without changing category settings. */
@Composable
internal fun rememberQuickCategorySystemPicker(
    vm: SortViewModel,
    onPathPicked: (String) -> Unit,
): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.resolveQuickCategoryTreeUri(uri)?.let(onPathPicked)
    }
    return { launcher.launch(vm.categoryTreeUriHint()) }
}

/** Editable exact target path plus the app's existing in-app/SAF folder picker. */
@Composable
internal fun QuickCategoryDestinationField(
    value: String,
    onValueChange: (String) -> Unit,
    onOpenSystemPicker: () -> Unit,
    isError: Boolean = false,
) {
    var showBrowser by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                label = { Text(stringResource(R.string.quick_category_destination_folder)) },
                supportingText = { Text(stringResource(R.string.quick_category_destination_hint)) },
                singleLine = true,
                isError = isError,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = { showBrowser = true }) {
                Text(stringResource(R.string.btn_browse))
            }
        }
        if (showBrowser) {
            StorageBrowserSheet(
                onDismiss = { showBrowser = false },
                onPicked = { picked ->
                    showBrowser = false
                    onValueChange(picked.absolutePath)
                },
                initialDir = value.takeIf { it.isNotBlank() } ?: File.separator,
                onOpenSystemPicker = onOpenSystemPicker,
                rootPickWarns = false,
            )
        }
    }
}
