package com.mohammadjafari.sortview.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.File

/**
 * v1.5.1: compatibility entry point. The three picker call sites
 * (HomeSetupScreen, SortScreen grid header, CategoryDialog) keep their
 * v1.5.0 StorageBrowserSheet call shape; the body simply opens the
 * full-screen StoragePickerScreen instead of the retired bottom sheet.
 * viewModel() resolves the activity-scoped SortViewModel — the same
 * instance the screens already hold. initialDir is accepted for
 * signature compatibility and intentionally unused: the picker always
 * opens on the storages dashboard, and the «پوشه‌های اخیر» ring covers
 * the jump-back-to-the-last-folder role.
 *
 * NOTE: with the shared shim every pick site runs with
 * rootPickWarns = true — a category-dialog root pick also sees the
 * whole-storage warning (harmless: the dialog is advisory only).
 */
@Composable
internal fun StorageBrowserSheet(
    onDismiss: () -> Unit,
    onPicked: (File) -> Unit,
    initialDir: String?,
    onOpenSystemPicker: () -> Unit,
) {
    val vm: SortViewModel = viewModel()
    StoragePickerScreen(
        vm = vm,
        onDismiss = onDismiss,
        onPicked = onPicked,
        onOpenSystemPicker = onOpenSystemPicker,
        rootPickWarns = true,
    )
}
