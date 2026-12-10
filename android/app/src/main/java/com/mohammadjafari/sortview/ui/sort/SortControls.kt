package com.mohammadjafari.sortview.ui.sort

import android.content.Context
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.ui.resolveStatus
import com.mohammadjafari.sortview.core.model.formatFolderTitle
import com.mohammadjafari.sortview.core.model.statusOf
import com.mohammadjafari.sortview.ui.SortUiState
import com.mohammadjafari.sortview.ui.SortViewModel
import com.mohammadjafari.sortview.ui.StorageBrowserSheet
import com.mohammadjafari.sortview.ui.theme.SortThemes

/** Short confirm haptic pulse shared across sort and setup screens. */
internal fun confirmHaptic(view: View) {
    view.performHapticFeedback(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.KEYBOARD_TAP
        },
    )
}

/** Desktop combo labels for the six theme keys. */
internal val THEME_LABEL_RES = mapOf(
    "light" to R.string.theme_light,
    "paper" to R.string.theme_paper,
    "graphite" to R.string.theme_graphite,
    "dark" to R.string.theme_dark,
    "forest" to R.string.theme_forest,
    "amoled" to R.string.theme_amoled,
)

/** Top header bar of the grid screen: back-to-setup, folder + counters, refresh, picker, feed. */
@Composable
internal fun SortHeaderBar(
    vm: SortViewModel,
    st: SortUiState,
    onOpenFeed: () -> Unit,
    onBackToSetup: () -> Unit,
) {
    val context = LocalContext.current
    val folderText = formatFolderTitle(
        candidateFolder = st.candidateFolder,
        includeSubfolders = st.includeSubfolders,
        emptyFallback = stringResource(R.string.no_folder_selected),
        recursiveSuffix = stringResource(R.string.recursive_suffix),
    )

    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBackToSetup) {
            Icon(
                Icons.Filled.ArrowBack,
                contentDescription = stringResource(R.string.back_to_setup),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = folderText,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = sortStatsSummary(st, context),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
            )
        }
        IconButton(onClick = { vm.refresh() }) {
            Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.btn_refresh))
        }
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
        TextButton(onClick = { showBrowser = true }) {
            Text(stringResource(R.string.btn_change_folder))
        }
        TextButton(
            onClick = onOpenFeed,
            enabled = st.candidateFolder.isNotEmpty(),
        ) {
            Icon(
                Icons.Filled.Send,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.size(4.dp))
            Text(stringResource(R.string.btn_feed))
        }
    }
}

/** Desktop status-bar counters summary: Total/Found, Queued, Active, Done, Failed, Busy. */
@Composable
internal fun sortStatsSummary(st: SortUiState, context: Context): String {
    val total = if (st.scanning) {
        context.resolveStatus(statusOf(R.string.status_found_n, "n" to st.foundCount))
    } else {
        context.resolveStatus(statusOf(R.string.status_total_n, "n" to st.files.size))
    }
    val rest = listOf(
        context.resolveStatus(statusOf(R.string.status_queued_n, "n" to st.queued)),
        context.resolveStatus(statusOf(R.string.status_active_n, "n" to st.active)),
        context.resolveStatus(statusOf(R.string.status_done_n, "n" to st.done)),
        context.resolveStatus(statusOf(R.string.status_failed_n, "n" to st.failed)),
        context.resolveStatus(statusOf(if (st.busy) R.string.status_busy_yes else R.string.status_busy_no)),
    )
    return total + "   " + rest.joinToString("   ")
}

/** Two-colour theme circle button opening the 6-theme dropdown. */
@Composable
internal fun ThemeCircleButton(vm: SortViewModel, current: String) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            val (bg, accent) = SortThemes.previewColors(current)
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color(bg))
                    .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(Color(accent)),
                )
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SortThemes.KEYS.forEach { key ->
                DropdownMenuItem(
                    text = { Text(stringResource(THEME_LABEL_RES.getValue(key))) },
                    leadingIcon = {
                        val (bg, accent) = SortThemes.previewColors(key)
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(Color(bg))
                                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(Color(accent)),
                            )
                        }
                    },
                    onClick = {
                        vm.setTheme(key)
                        open = false
                    },
                )
            }
        }
    }
}

/** Desktop tools overflow menu: category sets save/load/export/import, clear thumbs, about. */
@Composable
internal fun ToolsMenu(vm: SortViewModel, onOpenCorrupt: (() -> Unit)? = null) {
    var open by remember { mutableStateOf(false) }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) vm.exportCategorySetTo(uri)
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) vm.importCategorySetFrom(uri)
    }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.tools_menu))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.set_save)) },
                onClick = { open = false; vm.startSaveCategorySet() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.set_load)) },
                onClick = { open = false; vm.startLoadCategorySet() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.set_export)) },
                onClick = {
                    open = false
                    exportLauncher.launch("sortview_categories.json")
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.set_import)) },
                onClick = {
                    open = false
                    importLauncher.launch(arrayOf("*/*"))
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.thumbs_clear)) },
                onClick = { open = false; vm.startClearThumbnailCache() },
            )
            if (onOpenCorrupt != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.setup_find_corrupt)) },
                    onClick = { open = false; onOpenCorrupt() },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.about_title)) },
                onClick = { open = false; vm.showAbout() },
            )
        }
    }
}
