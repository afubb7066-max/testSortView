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
 * The whole-storage warning is a SOURCE-scan concern (recursing the
 * entire volume into the scan), so it must fire only when the pick feeds
 * the source folder. While the CategoryDialog is open its state holds a
 * non-null path ("" for a brand-new category, the edited path otherwise)
 * and it is null the rest of the time — so `categoryDialogPath == null`
 * is exactly the source-pick signal, read once when the picker opens.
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
    StoragePickerScreen(
        vm = vm,
        onDismiss = onDismiss,
        onPicked = onPicked,
        onOpenSystemPicker = onOpenSystemPicker,
        rootPickWarns = rootPickWarns ?: (vm.state.value.categoryDialogPath == null),
    )
}
