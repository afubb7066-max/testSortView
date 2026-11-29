package com.mohammadjafari.sortview.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.data.Category

/**
 * HomeSetupScreen (v1.2.0) — the clean MANAGEMENT home the phone flow was
 * missing. The v1.1.0 build opened on the cluttered desktop grid (four
 * header rows + file tiles) and buried the feed behind it; this screen is
 * what the user actually wants first on a phone:
 *
 *  1. the source-folder card (pick / change, subfolder toggle lives in the
 *     picker) and ONE big "start sorting (Reels)" button;
 *  2. category management — add / edit / remove / reorder, with the
 *     desktop-parity Browse button — no detour through a file grid;
 *  3. feed settings — the quick-dock pins and the swipe left/right targets
 *     (swipe stays OFF by default; it is configured here or in the feed's
 *     own settings dialog);
 *  4. display — Name/Type sort, thumb slider, the six desktop themes, and
 *     the v1.2.0 in-app language switch (fa / en / system) that lives in
 *     android_prefs.json, never in the desktop-owned config.json;
 *  5. tools (sets save/load/export/import, thumbnail cache, about) via the
 *     same ToolsMenu the grid uses;
 *  6. the multi-select GRID stays reachable as a sub-option — batch moves
 *     are a power feature, not the home screen.
 *
 * Right after a folder is confirmed, RootApp opens the Reels feed
 * automatically (folderSelectionEvent); this screen is what back returns to.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun HomeSetupScreen(
    vm: SortViewModel,
    onOpenFeed: () -> Unit,
    onOpenGrid: () -> Unit,
) {
    val st by vm.state.collectAsState()
    val prefs by vm.feedPrefs.collectAsState()
    val context = LocalContext.current
    val view = LocalView.current
    val folderReady = st.folderUserSelected && st.candidateFolder.isNotEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        // --- title row: app name + tools menu ---
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            ToolsMenu(vm)
        }
        Text(
            text = context.resolveStatus(st.status),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.secondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
        if (st.scanning) {
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        // --- 1. source folder card + the big start button ---
        Spacer(Modifier.height(12.dp))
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
                    text = if (folderReady) {
                        st.candidateFolder + if (st.includeSubfolders) stringResource(R.string.recursive_suffix) else ""
                    } else {
                        stringResource(R.string.setup_no_folder)
                    },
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { vm.openFolderPicker() }) {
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
            }
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = onOpenFeed,
            enabled = folderReady,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
        ) {
            Text(stringResource(R.string.setup_start_feed), style = MaterialTheme.typography.titleMedium)
        }

        // --- 2. category management ---
        Spacer(Modifier.height(16.dp))
        SectionHeader(stringResource(R.string.panel_categories)) {
            TextButton(onClick = {
                confirmHaptic(view)
                vm.startAddCategory()
            }) {
                Text(stringResource(R.string.btn_add_category))
            }
        }
        if (st.categories.isEmpty()) {
            Text(
                text = stringResource(R.string.setup_no_categories),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                st.categories.forEachIndexed { idx, cat ->
                    SetupCategoryRow(
                        idx = idx,
                        cat = cat,
                        onEdit = { vm.startEditCategory(idx) },
                        onRemove = {
                            confirmHaptic(view)
                            vm.removeCategory(idx)
                        },
                        onMoveUp = { vm.moveCategoryPublic(idx, -1) },
                        onMoveDown = { vm.moveCategoryPublic(idx, +1) },
                    )
                }
            }
        }

        // --- 3. feed settings ---
        Spacer(Modifier.height(16.dp))
        SectionHeader(stringResource(R.string.feed_settings_title))
        Text(
            text = stringResource(R.string.setup_feed_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.feed_quick_dock), style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            st.categories.forEach { cat ->
                FilterChip(
                    selected = cat.path in prefs.quickCategories,
                    onClick = { vm.toggleQuickCategory(cat.path) },
                    label = { Text(cat.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        SwipeTargetRow(
            label = stringResource(R.string.feed_swipe_left),
            current = prefs.swipeLeftPath,
            categories = st.categories,
            onSelect = { vm.setSwipeLeftCategory(it) },
        )
        SwipeTargetRow(
            label = stringResource(R.string.feed_swipe_right),
            current = prefs.swipeRightPath,
            categories = st.categories,
            onSelect = { vm.setSwipeRightCategory(it) },
        )

        // --- 4. display: sort / thumb / theme / language ---
        Spacer(Modifier.height(16.dp))
        SectionHeader(stringResource(R.string.setup_display))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(selected = st.sortByName, onClick = { vm.setSortByName(true) }, label = { Text(stringResource(R.string.sort_name)) })
            Spacer(Modifier.width(6.dp))
            FilterChip(selected = !st.sortByName, onClick = { vm.setSortByName(false) }, label = { Text(stringResource(R.string.sort_type)) })
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = stringResource(R.string.lbl_thumb), style = MaterialTheme.typography.labelMedium)
            var thumbUi by remember(st.thumbSize) { mutableStateOf(st.thumbSize.toFloat()) }
            androidx.compose.material3.Slider(
                value = thumbUi,
                onValueChange = { thumbUi = it },
                onValueChangeFinished = { vm.setThumbSize(thumbUi.toInt()) },
                valueRange = SortViewModel.THUMB_MIN.toFloat()..SortViewModel.THUMB_MAX.toFloat(),
                modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
            )
            ThemeCircleButton(vm, st.theme)
        }
        Spacer(Modifier.height(8.dp))
        LanguageRow(current = prefs.language, onSelect = { vm.setAppLanguage(it) })

        // --- 5. advanced: the multi-select grid stays reachable ---
        Spacer(Modifier.height(16.dp))
        HorizontalDivider()
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onOpenGrid) {
                Text(stringResource(R.string.setup_open_grid))
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { vm.showAbout() }) {
                Text(stringResource(R.string.about_title))
            }
        }
    }

    // --- dialogs shared with the grid (internal composables) ---
    if (st.categoryDialogFor != null) {
        CategoryDialog(vm, st)
    }
    if (st.setSaveDialog) {
        SaveSetDialog(vm)
    }
    if (st.setLoadDialog) {
        LoadSetDialog(vm, st)
    }
    if (st.pendingLoadSet != null) {
        ReplaceMergeDialog(vm)
    }
    if (st.confirmClearThumbs) {
        ConfirmClearThumbsDialog(vm)
    }
    if (st.showAbout) {
        AboutDialog(vm)
    }
}

@Composable
private fun SectionHeader(title: String, trailing: (@Composable () -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

/**
 * One category row of the management list: name + path + a three-dot menu
 * (edit / remove / reorder). Touch-friendly replacement for the grid's
 * long-press chips.
 */
@Composable
private fun SetupCategoryRow(
    idx: Int,
    cat: Category,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    // The digit badge for the first ten (desktop 0-9 parity).
                    text = if (idx < 10) "\u2066$idx: ${cat.name}\u2069" else "\u2066${cat.name}\u2069",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = cat.path,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box {
                IconButton(onClick = { open = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.tools_menu))
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.action_edit)) }, onClick = { open = false; onEdit() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.action_remove)) }, onClick = { open = false; onRemove() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.action_move_up)) }, onClick = { open = false; onMoveUp() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.action_move_down)) }, onClick = { open = false; onMoveDown() })
                }
            }
        }
    }
}

/**
 * v1.2.0: the in-app language row — fa / en / system. The choice lives in
 * android_prefs.json (FeedPrefs.language) and recreates the Activity on
 * change (MainActivity.attachBaseContext re-reads the override); the
 * desktop-owned config.json "language" key is untouched (contract #1).
 */
@Composable
private fun LanguageRow(current: String, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = when (current) {
        "fa" -> stringResource(R.string.lang_fa)
        "en" -> stringResource(R.string.lang_en)
        else -> stringResource(R.string.lang_system)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(R.string.setup_language),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.weight(1f),
        )
        Box {
            TextButton(onClick = { open = true }) { Text(label) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.lang_system)) },
                    onClick = { open = false; onSelect("") },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.lang_fa)) },
                    onClick = { open = false; onSelect("fa") },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.lang_en)) },
                    onClick = { open = false; onSelect("en") },
                )
            }
        }
    }
}
