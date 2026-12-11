package com.mohammadjafari.sortview.ui.feed

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.mohammadjafari.sortview.core.model.Category
import com.mohammadjafari.sortview.core.model.QuickCategoryAddResult
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.data.FeedPrefs
import com.mohammadjafari.sortview.ui.PreviewDialog
import com.mohammadjafari.sortview.ui.SortViewModel
import java.io.File

/** Ephemeral dialog/sheet state owned by the feed screen's overlay host. */
internal class FeedScreenOverlayState {
    var showSendSheet by mutableStateOf(false)
    var pendingIntegritySendPath by mutableStateOf<String?>(null)
    var quickCategoryDestination by mutableStateOf("")
    var showSettings by mutableStateOf(false)
    var showShortcutManager by mutableStateOf(false)
    var confirmExecutablePath by mutableStateOf<String?>(null)
    var selectedCategory by mutableStateOf<Category?>(null)
    var showSwipeGuide by mutableStateOf(false)
    var pendingAvatarCategoryPath by mutableStateOf<String?>(null)
}

@Composable
internal fun rememberFeedScreenOverlayState(): FeedScreenOverlayState =
    remember { FeedScreenOverlayState() }

/** Hosts feed dialogs and sheets so the screen coordinator stays small. */
@Composable
internal fun FeedScreenOverlays(
    vm: SortViewModel,
    state: SortUiState,
    prefs: FeedPrefs,
    feedFiles: List<SortFile>,
    overlay: FeedScreenOverlayState,
    onSend: (Category) -> Unit,
    onOpenQuickCategoryPicker: () -> Unit,
    onOpenWithSystem: (String, String) -> Unit,
) {
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val categoryPath = overlay.pendingAvatarCategoryPath
        overlay.pendingAvatarCategoryPath = null
        if (uri != null && categoryPath != null) vm.setCategoryAvatarImage(categoryPath, uri)
    }

    if (overlay.showSendSheet) {
        FeedSendSheet(
            categories = state.categories,
            destinationPath = overlay.quickCategoryDestination,
            onDestinationPathChange = { overlay.quickCategoryDestination = it },
            prefs = prefs,
            onDismiss = {
                overlay.showSendSheet = false
                overlay.pendingIntegritySendPath = null
            },
            onSend = onSend,
            onLongPressCategory = { overlay.selectedCategory = it },
            onQuickAddCategory = { name, destination ->
                val result = vm.quickAddCategory(name, destination)
                if (result == QuickCategoryAddResult.ADDED) overlay.quickCategoryDestination = ""
                result
            },
            onOpenSystemPicker = onOpenQuickCategoryPicker,
        )
    }
    overlay.selectedCategory?.let { category ->
        FeedCategoryActionDialog(
            cat = category,
            prefs = prefs,
            onDismiss = { overlay.selectedCategory = null },
            onSetSwipeRight = { vm.setSwipeRightCategory(it) },
            onSetSwipeLeft = { vm.setSwipeLeftCategory(it) },
            onTogglePin = { vm.toggleQuickCategory(it) },
            onPickAvatar = { path ->
                overlay.pendingAvatarCategoryPath = path
                avatarPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onClearAvatar = { vm.clearCategoryAvatar(it) },
        )
    }
    overlay.confirmExecutablePath?.let { path ->
        FeedConfirmExeDialog(
            path = path,
            onDismiss = { overlay.confirmExecutablePath = null },
            onConfirm = {
                overlay.confirmExecutablePath = null
                onOpenWithSystem(path, File(path).extension)
            },
        )
    }
    if (overlay.showSwipeGuide) {
        FeedSwipeGuideDialog(
            onDismiss = { overlay.showSwipeGuide = false; vm.setSwipeGuideSeen() },
            onOpenSettings = {
                overlay.showSwipeGuide = false
                vm.setSwipeGuideSeen()
                overlay.showSettings = true
            },
        )
    }
    if (overlay.showSettings) {
        FeedSettingsDialog(
            prefs = prefs,
            categories = state.categories,
            onDismiss = { overlay.showSettings = false },
            onSetSoundOn = { vm.setFeedSoundOn(it) },
            onSetAutoplay = { vm.setFeedAutoplay(it) },
            onSetLoop = { vm.setFeedLoop(it) },
            onSetShowQuickDock = { vm.setShowQuickDock(it) },
            onSetRailPosition = { vm.setFeedRailPosition(it) },
            onCustomizeShortcuts = {
                overlay.showSettings = false
                overlay.showShortcutManager = true
            },
            onSetTypeFilter = { vm.setFeedTypeFilter(it) },
            onSetDefaultDateSubfolderFormat = { vm.setDefaultDateSubfolderFormat(it) },
            onSetCategoryDateSubfolderFormat = { path, format -> vm.setCategoryDateSubfolderFormat(path, format) },
            onToggleQuickCategory = { vm.toggleQuickCategory(it) },
            onSetSwipeLeft = { vm.setSwipeLeftCategory(it) },
            onSetSwipeRight = { vm.setSwipeRightCategory(it) },
            onSetAutoQuickScanEnabled = { vm.setAutoQuickScanEnabled(it) },
        )
    }
    if (overlay.showShortcutManager) {
        FeedShortcutManagerSheet(
            pinnedActions = prefs.pinnedFeedActions,
            onPinnedActionsChange = { vm.setPinnedFeedActions(it) },
            onDismiss = { overlay.showShortcutManager = false },
        )
    }
    state.previewPath?.let { path ->
        feedFiles.firstOrNull { it.path == path }?.let { file ->
            PreviewDialog(vm, file, state.thumbGeneration)
        }
    }
}
