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
 * Whole-volume selection is a source-scan concern: source pickers may select
 * a volume root (with a warning when recursive scanning is enabled), while a
 * category destination must be a child folder. While CategoryDialog is open
 * its path is non-null (including the empty add draft); otherwise this is a
 * source pick. The role is frozen when the picker opens.
 */
@Composable
internal fun StorageBrowserSheet(
    onDismiss: () -> Unit,
    onPicked: (File) -> Unit,
    initialDir: String?,
    onOpenSystemPicker: () -> Unit,
    /** Override for destination picks, which should not show source-root scan warnings. */
    rootPickWarns: Boolean? = null,
) {
    val vm: SortViewModel = viewModel()
    val isSourcePick = rootPickWarns ?: (vm.state.value.categoryDialogPath == null)
    StoragePickerScreen(
        vm = vm,
        onDismiss = onDismiss,
        onPicked = onPicked,
        onOpenSystemPicker = onOpenSystemPicker,
        rootPickWarns = isSourcePick,
        allowVolumeRootPick = isSourcePick,
    )
}
