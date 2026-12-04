package com.mohammadjafari.sortview.ui.sort

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.SortViewApp
import com.mohammadjafari.sortview.core.i18n.resolveStatus
import com.mohammadjafari.sortview.core.model.resolveCategoryDialogInitialValues
import com.mohammadjafari.sortview.core.model.statusOf
import com.mohammadjafari.sortview.ui.SortUiState
import com.mohammadjafari.sortview.ui.SortViewModel
import com.mohammadjafari.sortview.ui.StorageBrowserSheet

/** Shared host rendering whichever management/tool dialogs are active in [st]. */
@Composable
internal fun SortSharedDialogs(vm: SortViewModel, st: SortUiState) {
    if (st.categoryDialogFor != null) CategoryDialog(vm, st)
    if (st.setSaveDialog) SaveSetDialog(vm)
    if (st.setLoadDialog) LoadSetDialog(vm, st)
    if (st.pendingLoadSet != null) ReplaceMergeDialog(vm)
    if (st.confirmClearThumbs) ConfirmClearThumbsDialog(vm)
    if (st.showAbout) AboutDialog(vm)
}

/** Save category set dialog: plain name field. */
@Composable
internal fun SaveSetDialog(vm: SortViewModel) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { vm.dismissSaveCategorySet() },
        title = { Text(stringResource(R.string.set_save_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.set_name_label)) },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { vm.saveCategorySet(name) }) {
                Text(stringResource(R.string.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = { vm.dismissSaveCategorySet() }) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

/** Load category set step 1: pick a saved set file. */
@Composable
internal fun LoadSetDialog(vm: SortViewModel, st: SortUiState) {
    AlertDialog(
        onDismissRequest = { vm.dismissLoadCategorySet() },
        title = { Text(stringResource(R.string.set_load)) },
        text = {
            Column {
                Text(stringResource(R.string.set_choose), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    st.setFiles.forEach { fileName ->
                        Text(
                            text = fileName,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { vm.chooseCategorySet(fileName) }
                                .padding(horizontal = 4.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = { vm.dismissLoadCategorySet() }) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

/** Load category set step 2: replace or merge. */
@Composable
internal fun ReplaceMergeDialog(vm: SortViewModel) {
    AlertDialog(
        onDismissRequest = { vm.cancelReplaceMerge() },
        title = { Text(stringResource(R.string.set_load)) },
        text = { Text(stringResource(R.string.set_replace_or_merge)) },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { vm.applyCategorySet(false) }) {
                    Text(stringResource(R.string.set_merge))
                }
                TextButton(onClick = { vm.applyCategorySet(true) }) {
                    Text(stringResource(R.string.set_replace))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { vm.cancelReplaceMerge() }) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

/** Clear thumbnail cache confirmation dialog. */
@Composable
internal fun ConfirmClearThumbsDialog(vm: SortViewModel) {
    AlertDialog(
        onDismissRequest = { vm.dismissClearThumbnailCache() },
        title = { Text(stringResource(R.string.thumbs_clear)) },
        text = { Text(stringResource(R.string.thumbs_confirm_body)) },
        confirmButton = {
            TextButton(onClick = { vm.clearThumbnailCache() }) {
                Text(stringResource(R.string.thumbs_confirm_clear))
            }
        },
        dismissButton = {
            TextButton(onClick = { vm.dismissClearThumbnailCache() }) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

/** About dialog: version, attribution, upstream repo, and optional crash report viewer. */
@Composable
internal fun AboutDialog(vm: SortViewModel) {
    val context = LocalContext.current
    val version = remember {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        } catch (_: Exception) {
            null
        }
    }
    var crash by remember { mutableStateOf(SortViewApp.lastCrashReport(context)) }
    AlertDialog(
        onDismissRequest = { vm.dismissAbout() },
        title = { Text(stringResource(R.string.about_title)) },
        text = {
            Column {
                Text(
                    text = context.resolveStatus(statusOf(R.string.about_version, "v" to (version ?: "?"))),
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.about_body), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.about_repo),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (crash.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.crash_section_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = crash,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        maxLines = 12,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.errorContainer)
                            .padding(8.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            try {
                                val cm = context.getSystemService(ClipboardManager::class.java)
                                cm?.setPrimaryClip(ClipData.newPlainText("SortView crash report", crash))
                            } catch (_: Exception) {
                            }
                        }) { Text(stringResource(R.string.crash_copy)) }
                        TextButton(onClick = {
                            SortViewApp.clearCrashLog(context)
                            crash = ""
                        }) { Text(stringResource(R.string.crash_clear)) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.dismissAbout() }) {
                Text(stringResource(R.string.action_ok))
            }
        },
    )
}

/** Add/edit category dialog with read-only path field and in-app / SAF folder picker. */
@Composable
internal fun CategoryDialog(vm: SortViewModel, st: SortUiState) {
    val idx = st.categoryDialogFor ?: return
    val editing = idx >= 0
    val context = LocalContext.current
    val (name, path) = resolveCategoryDialogInitialValues(
        editingIndex = idx,
        categories = st.categories,
        draftName = st.categoryDialogName,
        draftPath = st.categoryDialogPath,
    )
    AlertDialog(
        onDismissRequest = { vm.dismissCategoryDialog() },
        title = {
            Text(stringResource(if (editing) R.string.dlg_edit_category else R.string.dlg_add_category))
        },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { vm.updateCategoryDialogName(it) },
                    label = { Text(stringResource(R.string.field_name)) },
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = path,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(stringResource(R.string.field_path)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    val categoryFolderPicker = rememberLauncherForActivityResult(
                        ActivityResultContracts.OpenDocumentTree(),
                    ) { uri ->
                        if (uri != null) vm.applyCategoryTreeUri(uri)
                    }
                    var showBrowser by rememberSaveable { mutableStateOf(false) }
                    if (showBrowser) {
                        StorageBrowserSheet(
                            onDismiss = { showBrowser = false },
                            initialDir = path.ifBlank {
                                st.candidateFolder.ifEmpty { st.lastBrowseDir }
                            },
                            onPicked = { picked ->
                                showBrowser = false
                                vm.applyCategoryPickedPath(picked.path)
                            },
                            onOpenSystemPicker = {
                                categoryFolderPicker.launch(vm.categoryTreeUriHint())
                            },
                        )
                    }
                    Button(onClick = { showBrowser = true }) {
                        Text(stringResource(R.string.btn_browse))
                    }
                }
                st.categoryDialogError?.let { err ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = context.resolveStatus(err),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.submitCategoryDialog(name, path) }) {
                Text(stringResource(R.string.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = { vm.dismissCategoryDialog() }) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
