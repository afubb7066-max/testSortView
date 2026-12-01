package com.mohammadjafari.sortview.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.mohammadjafari.sortview.fs.Paths
import java.io.File
import kotlinx.coroutines.delay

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

    // v1.3.0: the gallery picker for category profile pictures — bound to
    // whichever category row/menu requested it (no extra permission needed:
    // PickVisualMedia is the system photo picker).
    var pendingAvatarCat by remember { mutableStateOf<String?>(null) }
    val avatarPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val cat = pendingAvatarCat
        pendingAvatarCat = null
        if (uri != null && cat != null) vm.setCategoryAvatarImage(cat, uri)
    }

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
                // v1.5.0: the in-app graphical StorageBrowserSheet is the
                // PRIMARY picker — DocumentsUI (OpenDocumentTree) stays one
                // tap away in the sheet's overflow menu as the fallback,
                // because Android 11+ locks the storage roots / Download /
                // first-level folders inside the SYSTEM picker while plain
                // File I/O (MANAGE_EXTERNAL_STORAGE) is fully allowed.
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
                // v1.4.0: Android 11+ keeps "Use this folder" disabled for
                // the raw storage root / the bare Download folder — a short
                // one-line guide under the button.
                Text(
                    text = stringResource(R.string.setup_pick_hint_root),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // v1.4.0: the "include subfolders" switch — the checkbox
                // used to live inside the removed FolderPickerScreen.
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
        // --- 1b. v1.3.0: the extension filter the grid already had, now on
        // the home surface too (.jpg,.mp4,... — 350 ms debounce rescan) ---
        if (folderReady) {
            Spacer(Modifier.height(10.dp))
            var filterUi by rememberSaveable { mutableStateOf(st.filterText) }
            LaunchedEffect(filterUi) {
                delay(350)
                vm.applyFilter(filterUi)
            }
            OutlinedTextField(
                value = filterUi,
                onValueChange = { filterUi = it },
                label = { Text(stringResource(R.string.setup_extension_filter)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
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
                        avatarPath = prefs.categoryAvatars[cat.path],
                        onEdit = { vm.startEditCategory(idx) },
                        onRemove = {
                            confirmHaptic(view)
                            vm.removeCategory(idx)
                        },
                        onMoveUp = { vm.moveCategoryPublic(idx, -1) },
                        onMoveDown = { vm.moveCategoryPublic(idx, +1) },
                        onSetAvatar = {
                            pendingAvatarCat = cat.path
                            avatarPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        onClearAvatar = { vm.clearCategoryAvatar(cat.path) },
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
        // v1.3.0: the two swipe targets as clear cards with the category's
        // circular avatar and name — the swipe feature is no longer buried
        // in a dropdown; tapping a card lists every category (with avatars).
        SwipeTargetCard(
            label = stringResource(R.string.feed_swipe_left),
            arrow = "←",
            current = prefs.swipeLeftPath,
            categories = st.categories,
            avatars = prefs.categoryAvatars,
            onSelect = { vm.setSwipeLeftCategory(it) },
        )
        Spacer(Modifier.height(8.dp))
        SwipeTargetCard(
            label = stringResource(R.string.feed_swipe_right),
            arrow = "→",
            current = prefs.swipeRightPath,
            categories = st.categories,
            avatars = prefs.categoryAvatars,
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
 * One category row of the management list: avatar + name + path + a
 * three-dot menu (edit / remove / reorder / picture). Touch-friendly
 * replacement for the grid's long-press chips.
 */
@Composable
private fun SetupCategoryRow(
    idx: Int,
    cat: Category,
    avatarPath: String?,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onSetAvatar: () -> Unit,
    onClearAvatar: () -> Unit,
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
            // v1.3.0: the category's circular profile picture (or its
            // colour letter circle) — tapping it sets a new picture.
            Box(modifier = Modifier.clickable(onClick = onSetAvatar)) {
                CategoryAvatar(
                    categoryPath = cat.path,
                    name = cat.name,
                    avatarPath = avatarPath,
                    size = 36.dp,
                )
            }
            Spacer(Modifier.width(10.dp))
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
                    DropdownMenuItem(text = { Text(stringResource(R.string.feed_action_set_avatar)) }, onClick = { open = false; onSetAvatar() })
                    if (avatarPath != null) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.feed_action_remove_avatar)) }, onClick = { open = false; onClearAvatar() })
                    }
                }
            }
        }
    }
}

/**
 * v1.3.0: the swipe-left / swipe-right target as a tappable card showing
 * the bound category's avatar + name (or "Off") — clearer than the bare
 * dropdown row, and consistent with the feed's Instagram-style avatars.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeTargetCard(
    label: String,
    arrow: String,
    current: String?,
    categories: List<Category>,
    avatars: Map<String, String>,
    onSelect: (String?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val cur = current?.let { c ->
        categories.firstOrNull { Paths.samePath(File(it.path), File(c)) }
    }
    Card(
        onClick = { open = true },
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = arrow, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.width(12.dp))
            if (cur != null) {
                CategoryAvatar(
                    categoryPath = cur.path,
                    name = cur.name,
                    avatarPath = avatars[cur.path],
                    size = 40.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = cur.name,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Column {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.feed_swipe_off),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
        }
    }
    Box {
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.feed_swipe_off)) },
                onClick = {
                    open = false
                    onSelect(null)
                },
            )
            categories.forEach { cat ->
                DropdownMenuItem(
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CategoryAvatar(
                                categoryPath = cat.path,
                                name = cat.name,
                                avatarPath = avatars[cat.path],
                                size = 28.dp,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = cat.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    onClick = {
                        open = false
                        onSelect(cat.path)
                    },
                )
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
