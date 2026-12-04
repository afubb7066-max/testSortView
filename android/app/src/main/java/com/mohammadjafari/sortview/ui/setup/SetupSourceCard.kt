package com.mohammadjafari.sortview.ui.setup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.i18n.resolveStatus
import com.mohammadjafari.sortview.core.model.formatFolderTitle
import com.mohammadjafari.sortview.core.model.statusOf
import com.mohammadjafari.sortview.ui.SortUiState
import com.mohammadjafari.sortview.ui.SortViewModel
import com.mohammadjafari.sortview.ui.StorageBrowserSheet
import kotlinx.coroutines.delay

/** Source-folder card on [HomeSetupScreen]: picker, file count, refresh, and subfolder switch. */
@Composable
internal fun SourceFolderCard(
    vm: SortViewModel,
    st: SortUiState,
    folderReady: Boolean,
) {
    val context = LocalContext.current
    val folderText = if (folderReady) {
        formatFolderTitle(
            candidateFolder = st.candidateFolder,
            includeSubfolders = st.includeSubfolders,
            emptyFallback = stringResource(R.string.setup_no_folder),
            recursiveSuffix = stringResource(R.string.recursive_suffix),
        )
    } else {
        stringResource(R.string.setup_no_folder)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
            Text(
                text = stringResource(R.string.setup_source_folder),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = folderText,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (folderReady) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = context.resolveStatus(statusOf(R.string.setup_files_n, "n" to st.files.size)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(10.dp))

            val sourceFolderPicker = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocumentTree(),
            ) { uri ->
                if (uri != null) vm.applySourceTreeUri(uri)
            }
            var showBrowser by rememberSaveable { mutableStateOf(false) }
            if (showBrowser) {
                StorageBrowserSheet(
                    onDismiss = { showBrowser = false },
                    initialDir = st.candidateFolder.ifEmpty { st.lastBrowseDir },
                    onPicked = { picked ->
                        showBrowser = false
                        vm.applySourcePickedPath(picked.path)
                    },
                    onOpenSystemPicker = {
                        sourceFolderPicker.launch(vm.sourceTreeUriHint())
                    },
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { showBrowser = true }) {
                    Text(
                        stringResource(
                            if (folderReady) R.string.btn_change_folder else R.string.setup_pick_folder,
                        ),
                    )
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { vm.refresh() }) {
                    Text(stringResource(R.string.btn_refresh))
                }
            }
            Text(
                text = stringResource(R.string.setup_pick_hint_root),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.setup_include_subfolders),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = st.includeSubfolders,
                    onCheckedChange = { vm.setIncludeSubfolders(it) },
                )
            }
        }
    }
}

/** Debounced extension filter field (350 ms) shown once a source folder is selected. */
@Composable
internal fun ExtensionFilterField(
    initialFilter: String,
    onApplyFilter: (String) -> Unit,
) {
    var filterUi by rememberSaveable { mutableStateOf(initialFilter) }
    LaunchedEffect(filterUi) {
        delay(350)
        onApplyFilter(filterUi)
    }
    OutlinedTextField(
        value = filterUi,
        onValueChange = { filterUi = it },
        label = { Text(stringResource(R.string.setup_extension_filter)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}
