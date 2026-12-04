package com.mohammadjafari.sortview.ui.integrity

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.QuickCategoryAddResult
import com.mohammadjafari.sortview.data.Category
import com.mohammadjafari.sortview.ui.SortViewModel
import com.mohammadjafari.sortview.ui.rememberQuickCategorySystemPicker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
internal fun CorruptMoveActionButton(
    selectedPaths: Set<String>,
    categories: List<Category>,
    avatars: Map<String, String>,
    vm: SortViewModel,
    snackbarHost: SnackbarHostState,
    scope: CoroutineScope,
    undoLabel: String,
    modifier: Modifier = Modifier,
    onMoved: (List<String>) -> Unit,
) {
    val context = LocalContext.current
    var showMoveSheet by remember { mutableStateOf(false) }
    var destinationPath by remember { mutableStateOf("") }
    var pendingCategory by remember { mutableStateOf<Category?>(null) }
    val openPicker = rememberQuickCategorySystemPicker(vm) { destinationPath = it }

    Button(
        onClick = { destinationPath = ""; showMoveSheet = true },
        modifier = modifier,
    ) {
        Icon(Icons.Filled.Send, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.corrupt_move_selected_btn, selectedPaths.size))
    }

    if (showMoveSheet) {
        CorruptMoveSheet(
            selectedCount = selectedPaths.size,
            categories = categories,
            avatars = avatars,
            destinationPath = destinationPath,
            onDestinationPathChange = { destinationPath = it },
            onQuickCreateCategory = { name, destination ->
                val result = vm.quickAddCategory(name, destination)
                if (result == QuickCategoryAddResult.ADDED) destinationPath = ""
                result
            },
            onOpenSystemPicker = openPicker,
            onSelectCategory = { category ->
                showMoveSheet = false
                pendingCategory = category
            },
            onDismiss = { showMoveSheet = false },
        )
    }

    pendingCategory?.let { target ->
        val paths = selectedPaths.toList()
        CorruptMoveConfirmDialog(
            selectedCount = paths.size,
            targetCategory = target,
            onConfirm = {
                pendingCategory = null
                when {
                    !vm.isValidDestination(target.path) -> scope.launch {
                        snackbarHost.showSnackbar(
                            context.getString(R.string.err_invalid_category_destination),
                            duration = SnackbarDuration.Long,
                        )
                    }
                    vm.movePathsToCategory(paths, target.path) -> {
                        onMoved(paths)
                        scope.launch {
                            val result = snackbarHost.showSnackbar(
                                context.getString(R.string.corrupt_moved_snackbar, paths.size, target.name),
                                actionLabel = undoLabel,
                                duration = SnackbarDuration.Long,
                            )
                            if (result == SnackbarResult.ActionPerformed) vm.undoLastMove()
                        }
                    }
                    else -> scope.launch {
                        val messageId = if (!vm.isValidDestination(target.path)) {
                            R.string.err_invalid_category_destination
                        } else {
                            R.string.msg_no_new_files_queued
                        }
                        snackbarHost.showSnackbar(
                            context.getString(messageId),
                            duration = SnackbarDuration.Long,
                        )
                    }
                }
            },
            onDismiss = { pendingCategory = null },
        )
    }
}
