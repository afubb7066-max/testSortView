package com.mohammadjafari.sortview.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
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
import com.mohammadjafari.sortview.ui.feed.FeedSortMode
import com.mohammadjafari.sortview.ui.feed.FeedSortSheet
import com.mohammadjafari.sortview.ui.feed.labelResource
import com.mohammadjafari.sortview.ui.setup.ExtensionFilterField
import com.mohammadjafari.sortview.ui.setup.LanguageRow
import com.mohammadjafari.sortview.ui.setup.SectionHeader
import com.mohammadjafari.sortview.ui.setup.SetupCategoryRow
import com.mohammadjafari.sortview.ui.setup.SourceFolderCard
import com.mohammadjafari.sortview.ui.setup.SwipeTargetCard
import com.mohammadjafari.sortview.ui.sort.SortSharedDialogs
import com.mohammadjafari.sortview.ui.sort.ThemeCircleButton
import com.mohammadjafari.sortview.ui.sort.ToolsMenu
import com.mohammadjafari.sortview.ui.sort.confirmHaptic
import kotlin.random.Random

/**
 * Phone-first management home screen coordinator (decomposed in Phase 4E).
 *
 * Source card, category rows, swipe-target cards, and language controls live
 * under `ui/setup/`; shared dialogs and controls live under `ui/sort/`.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun HomeSetupScreen(
    vm: SortViewModel,
    onOpenFeed: () -> Unit,
    onOpenGrid: () -> Unit,
    onOpenCorrupt: () -> Unit = {},
) {
    val st by vm.state.collectAsState()
    val prefs by vm.feedPrefs.collectAsState()
    val feedSession by vm.feedSession.collectAsState()
    var showSortSheet by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val view = LocalView.current
    val folderReady = st.folderUserSelected && st.candidateFolder.isNotEmpty()

    var pendingAvatarCat by remember { mutableStateOf<String?>(null) }
    val avatarPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val cat = pendingAvatarCat
        pendingAvatarCat = null
        if (uri != null && cat != null) vm.setCategoryAvatarImage(cat, uri)
    }
    var showSubfolderCategoryPicker by remember { mutableStateOf(false) }
    val subfolderCategoryTreePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        showSubfolderCategoryPicker = false
        if (uri != null) vm.addCategoriesFromSubfoldersTreeUri(uri)
    }
    if (showSubfolderCategoryPicker) {
        StorageBrowserSheet(
            onDismiss = { showSubfolderCategoryPicker = false },
            initialDir = st.lastBrowseDir,
            onPicked = { picked ->
                showSubfolderCategoryPicker = false
                vm.addCategoriesFromSubfolders(picked.path)
            },
            onOpenSystemPicker = {
                subfolderCategoryTreePicker.launch(vm.categoryTreeUriHint())
            },
            rootPickWarns = false,
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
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
        if (st.invalidCategoryPaths.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.setup_invalid_categories_warning, st.invalidCategoryPaths.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (st.scanning) {
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        Spacer(Modifier.height(12.dp))
        SourceFolderCard(vm = vm, st = st, folderReady = folderReady)

        if (folderReady) {
            Spacer(Modifier.height(10.dp))
            ExtensionFilterField(
                initialFilter = st.filterText,
                onApplyFilter = { vm.applyFilter(it) },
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
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = onOpenCorrupt,
            enabled = folderReady && st.files.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.setup_find_corrupt))
        }

        Spacer(Modifier.height(16.dp))
        SectionHeader(stringResource(R.string.panel_categories)) {
            TextButton(onClick = {
                confirmHaptic(view)
                vm.startAddCategory()
            }) {
                Text(stringResource(R.string.btn_add_category))
            }
        }
        Text(
            text = stringResource(R.string.setup_category_batch_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(
            onClick = { showSubfolderCategoryPicker = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.btn_add_categories_from_subfolders))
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
                        invalidDestination = cat.path in st.invalidCategoryPaths,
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

        Spacer(Modifier.height(16.dp))
        SectionHeader(stringResource(R.string.setup_display))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = { showSortSheet = true },
                enabled = feedSession != null,
            ) {
                val mode = FeedSortMode.fromStorageKey(feedSession?.sortMode)
                Text(
                    stringResource(
                        R.string.sort_order_current,
                        stringResource(mode.labelResource()),
                    ),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = stringResource(R.string.lbl_thumb), style = MaterialTheme.typography.labelMedium)
            var thumbUi by remember(st.thumbSize) { mutableStateOf(st.thumbSize.toFloat()) }
            Slider(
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

    SortSharedDialogs(vm = vm, st = st)

    if (showSortSheet) {
        FeedSortSheet(
            selectedMode = FeedSortMode.fromStorageKey(feedSession?.sortMode),
            titleResource = R.string.sort_grid_title,
            onSelectMode = { mode ->
                vm.setFeedSortMode(mode, feedSession?.randomSeed ?: 0L)
                showSortSheet = false
            },
            onReshuffle = {
                vm.setFeedSortMode(FeedSortMode.RANDOM, Random.nextLong())
                showSortSheet = false
            },
            onDismiss = { showSortSheet = false },
        )
    }
}
