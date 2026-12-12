package com.mohammadjafari.sortview.ui.feed

import android.content.Context
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.Category
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.media.SystemPlayer
import com.mohammadjafari.sortview.ui.SortViewModel
import com.mohammadjafari.sortview.ui.resolveStatus
import com.mohammadjafari.sortview.ui.statusOf
import com.mohammadjafari.sortview.ui.toLocalizedMessage
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** App-level effects for feed sends, range sends, and system-player handoff. */
internal class FeedScreenActionHandlers(
    private val vm: SortViewModel,
    private val context: Context,
    private val view: View,
    private val scope: CoroutineScope,
    private val snackbar: SnackbarHostState,
    private val playerState: FeedPlayerState,
    private val currentFile: () -> SortFile?,
    private val currentFeedPaths: () -> List<String>,
    private val hiddenPaths: () -> Set<String>,
    private val activeTransferPaths: () -> Set<String>,
    private val setHiddenPaths: (Set<String>) -> Unit,
    private val isSending: () -> Boolean,
    private val setSending: (Boolean) -> Unit,
    private val rangeUi: FeedRangeUiState,
    private val setScrollBackTo: (String?) -> Unit,
) {
    fun sendCurrent(categoryPath: String, categoryName: String) {
        val file = currentFile() ?: return
        if (isSending()) return
        if (Paths.samePath(File(file.path).parentFile, File(categoryPath))) {
            scope.launch {
                snackbar.showSnackbar(
                    message = context.resolveStatus(statusOf(R.string.feed_already_in_category, "name" to categoryName)),
                    duration = SnackbarDuration.Short,
                )
            }
            return
        }
        setSending(true)
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
            else HapticFeedbackConstants.KEYBOARD_TAP,
        )
        setHiddenPaths(hiddenPaths() + file.path)
        playerState.releasePath(file.path)
        if (!vm.sendPathToCategory(file.path, categoryPath)) {
            setHiddenPaths(hiddenPaths() - file.path)
            setSending(false)
            scope.launch {
                snackbar.showSnackbar(
                    message = context.getString(R.string.err_invalid_category_destination),
                    duration = SnackbarDuration.Long,
                )
            }
            return
        }
        scope.launch {
            val result = snackbar.showSnackbar(
                message = context.resolveStatus(statusOf(R.string.feed_moved_to, "name" to categoryName)),
                actionLabel = context.getString(R.string.btn_undo_move),
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                setHiddenPaths(hiddenPaths() - file.path)
                vm.undoFeedSend(file.path)
            }
        }
        scope.launch { delay(350); setSending(false) }
    }

    fun sendRange(paths: List<String>, category: Category) {
        if (paths.isEmpty()) return
        val feedPaths = currentFeedPaths()
        val pathsToSend = FeedRangeSelector.pathsToSend(
            selectedPaths = paths,
            currentPaths = feedPaths,
            hiddenPaths = hiddenPaths(),
            pendingTransferPaths = activeTransferPaths(),
        )
        if (pathsToSend == null) {
            rangeUi.showSheet = false
            rangeUi.initialPaths = null
            rangeUi.feedChangedNotice = true
            return
        }
        rangeUi.showSheet = false
        rangeUi.initialPaths = null
        rangeUi.anchor = null
        rangeUi.feedChangedNotice = false
        if (pathsToSend.isEmpty()) return

        val nextPath = nextFeedPathAfterRange(feedPaths, pathsToSend)
        setHiddenPaths(hiddenPaths() + pathsToSend.toSet())
        pathsToSend.forEach(playerState::releasePath)
        setScrollBackTo(nextPath)
        scope.launch {
            try {
                vm.sendPathsToCategory(pathsToSend, category.path)
            } catch (cancelled: CancellationException) {
                revealPathsNoLongerInTransfer(pathsToSend)
                throw cancelled
            } catch (_: Exception) {
                revealPathsNoLongerInTransfer(pathsToSend)
                snackbar.showSnackbar(context.getString(R.string.err_invalid_category_destination))
            }
        }
    }

    private fun revealPathsNoLongerInTransfer(paths: List<String>) {
        val activePaths = activeTransferPaths()
        val reveal = paths.filterNot { it in activePaths }.toSet()
        if (reveal.isNotEmpty()) setHiddenPaths(hiddenPaths() - reveal)
    }

    fun openWithSystem(path: String, ext: String) {
        val error = SystemPlayer.openWithSystemApp(context, path, ext)
        if (error == null) {
            vm.notifyOpenedWithSystemPlayer()
        } else {
            val message = error.toLocalizedMessage(context)
            vm.notifyCannotOpen(message)
            scope.launch {
                snackbar.showSnackbar(
                    message = context.resolveStatus(statusOf(R.string.err_cannot_open, "e" to message)),
                    duration = SnackbarDuration.Long,
                )
            }
        }
    }
}
