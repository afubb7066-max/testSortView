package com.mohammadjafari.sortview.ui.integrity

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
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
import com.mohammadjafari.sortview.core.controller.FeedBatchFileStatus
import com.mohammadjafari.sortview.core.model.QuickCategoryAddResult
import com.mohammadjafari.sortview.data.Category
import com.mohammadjafari.sortview.ui.SortViewModel
import com.mohammadjafari.sortview.ui.rememberQuickCategorySystemPicker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
internal fun CorruptMoveActionButton(
    selectedPaths: Set<String>,
    categories: List<Category>,
    avatars: Map<String, String>,
    vm: SortViewModel,
    snackbarHost: SnackbarHostState,
    scope: CoroutineScope,
    modifier: Modifier = Modifier,
    onMoved: (List<String>) -> Unit,
) {
    val context = LocalContext.current
    var showMoveSheet by remember { mutableStateOf(false) }
    var destinationPath by remember { mutableStateOf("") }
    var pendingCategory by remember { mutableStateOf<Category?>(null) }
    var moving by remember { mutableStateOf(false) }
    val openPicker = rememberQuickCategorySystemPicker(vm) { destinationPath = it }

    Button(
        onClick = { destinationPath = ""; showMoveSheet = true },
        enabled = !moving,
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
                scope.launch {
                    moving = true
                    try {
                        val queued = vm.sendPathsToCategory(paths, target.path, countAsFeed = false)
                        if (queued.enqueuedCount > 0) {
                            val completed = if (queued.isComplete) {
                                queued
                            } else {
                                vm.feedBatchReports.first { reports ->
                                    reports.firstOrNull { it.batchId == queued.batchId }?.isComplete == true
                                }.first { it.batchId == queued.batchId }
                            }
                            val moved = completed.files
                                .filter { it.status == FeedBatchFileStatus.MOVED }
                                .map { it.path }
                            if (moved.isNotEmpty()) onMoved(moved)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        snackbarHost.showSnackbar(context.getString(R.string.feed_integrity_send_failed))
                    } finally {
                        moving = false
                    }
                }
            },
            onDismiss = { pendingCategory = null },
        )
    }
}
