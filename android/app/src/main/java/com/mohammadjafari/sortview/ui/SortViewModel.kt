package com.mohammadjafari.sortview.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.appGraph
import com.mohammadjafari.sortview.core.controller.FeedBatchSendReport
import com.mohammadjafari.sortview.core.model.SortConstants
import com.mohammadjafari.sortview.data.FeedPrefs
import com.mohammadjafari.sortview.data.session.FolderSession
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.fs.TreeUriResolver
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.media.groupForExtension
import com.mohammadjafari.sortview.media.probe.IntegrityFinding
import com.mohammadjafari.sortview.ui.feed.FeedSortMode
import com.mohammadjafari.sortview.ui.grid.GridSelectionController
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * Thin UI facade delegating domain logic to focused controllers wired in
 * `SortViewModelWiring.kt` while hosting tile selection/preview state and
 * Android SAF pick entry points.
 */
class SortViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow(SortUiState())
    val state: StateFlow<SortUiState> = _state

    private val controllers: SortControllerBundle = createSortControllerBundle(
        app = app,
        scope = viewModelScope,
        state = _state,
        closePreview = { closePreview() },
    )

    private val scan get() = controllers.scan
    private val undoCtl get() = controllers.undoCtl
    private val settings get() = controllers.settings
    private val feed get() = controllers.feed
    private val feedReviewed get() = controllers.feedReviewed
    private val category get() = controllers.category

    val feedPrefs: StateFlow<FeedPrefs> get() = feed.feedPrefs

    val feedBatchReports get() = feed.feedBatchReports

    val autoQuickScanState get() = controllers.autoQuickScan.scanState

    internal val feedQuality get() = controllers.feedQuality

    fun removeAutoQuickScanFindings(paths: Set<String>) = controllers.autoQuickScan.removePaths(paths)

    fun ignoreAutoQuickScanFinding(finding: IntegrityFinding) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val file = File(finding.path)
                val canonicalPath = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
                getApplication<Application>().appGraph.integrityIgnoreStore.ignore(
                    canonicalPath,
                    finding.sizeBytes,
                    finding.lastModified,
                )
            }
            controllers.autoQuickScan.removePaths(setOf(finding.path))
        }
    }

    val feedSession: StateFlow<FolderSession?> get() = controllers.feedSession.session

    init {
        controllers.bootstrap(_state, viewModelScope)
    }

    // ---------------- scanning & settings ----------------

    fun refresh() = scan.scanFolder()

    fun refreshIfFolderChanged() = scan.refreshIfFolderChanged()

    fun applyFilter(text: String) = scan.applyFilter(text)

    fun setSortByName(name: Boolean) = settings.setSortByName(name)

    fun setThumbSize(size: Int) = settings.setThumbSize(size)

    fun setTheme(key: String) = settings.setTheme(key)

    fun setIncludeSubfolders(enabled: Boolean) = settings.setIncludeSubfolders(enabled)

    fun startClearThumbnailCache() = controllers.thumbnailCache.startClearThumbnailCache()

    fun dismissClearThumbnailCache() = controllers.thumbnailCache.dismissClearThumbnailCache()

    fun clearThumbnailCache() = controllers.thumbnailCache.clearThumbnailCache()

    fun showAbout() = settings.showAbout()

    fun dismissAbout() = settings.dismissAbout()

    suspend fun loadThumbnail(file: SortFile, reqPx: Int): Bitmap? = scan.loadThumbnail(file, reqPx)

    // ---------------- category sets ----------------

    fun startSaveCategorySet() = controllers.categorySets.startSaveCategorySet()

    fun dismissSaveCategorySet() = controllers.categorySets.dismissSaveCategorySet()

    fun saveCategorySet(name: String) = controllers.categorySets.saveCategorySet(name)

    fun startLoadCategorySet() = controllers.categorySets.startLoadCategorySet()

    fun dismissLoadCategorySet() = controllers.categorySets.dismissLoadCategorySet()

    fun chooseCategorySet(fileName: String) = controllers.categorySets.chooseCategorySet(fileName)

    fun cancelReplaceMerge() = controllers.categorySets.cancelReplaceMerge()

    fun applyCategorySet(replace: Boolean) = controllers.categorySets.applyCategorySet(replace)

    fun exportCategorySetTo(uri: Uri) = controllers.categorySets.exportCategorySetTo(uri.toString())

    fun importCategorySetFrom(uri: Uri) = controllers.categorySets.importCategorySetFrom(uri.toString())

    // ---------------- folder picks (in-app picker & SAF fallback) ----------------

    fun applySourceTreeUri(uri: Uri) {
        val resolved = resolveLocalTreeUri(getApplication(), uri, _state) ?: return
        applyConfirmedSourceFolderPath(resolved.path)
    }

    fun applyCategoryTreeUri(uri: Uri) {
        val resolved = resolveLocalTreeUri(getApplication(), uri, _state) ?: return
        category.applyCategoryFolderPath(resolved.path)
    }

    fun addCategoriesFromSubfoldersTreeUri(uri: Uri) {
        val resolved = resolveLocalTreeUri(getApplication(), uri, _state) ?: return
        category.addCategoriesFromSubfolders(resolved.path)
    }

    /** Resolves a tree pick for a quick-create form without changing management-dialog state. */
    fun resolveQuickCategoryTreeUri(uri: Uri): String? =
        resolveLocalTreeUri(getApplication(), uri, _state)?.path

    fun applySourcePickedPath(path: String) = applyConfirmedSourceFolderPath(path)

    private fun applyConfirmedSourceFolderPath(path: String) {
        val previousEvent = _state.value.folderSelectionEvent
        settings.applySourceFolderPath(path)
        if (_state.value.folderSelectionEvent != previousEvent) {
            val folder = _state.value.candidateFolder
            controllers.feedSession.openFolder(folder)
            controllers.feedReviewed.openFolder(folder)
        }
    }

    fun applyCategoryPickedPath(path: String) = category.applyCategoryFolderPath(path)

    fun sourceTreeUriHint(): Uri? = TreeUriResolver.initialUriHint(
        _state.value.candidateFolder.ifEmpty { _state.value.lastBrowseDir },
    )

    fun categoryTreeUriHint(): Uri? = TreeUriResolver.initialUriHint(
        _state.value.categoryDialogPath?.takeIf { it.isNotBlank() }
            ?: _state.value.candidateFolder.ifEmpty { _state.value.lastBrowseDir },
    )

    // ---------------- categories ----------------

    fun startAddCategory() = category.startAddCategory()

    fun addCategoriesFromSubfolders(parentPath: String) = category.addCategoriesFromSubfolders(parentPath)

    fun startEditCategory(idx: Int) = category.startEditCategory(idx)

    fun dismissCategoryDialog() = category.dismissCategoryDialog()

    fun updateCategoryDialogName(name: String) = category.updateCategoryDialogName(name)

    fun updateCategoryDialogPath(path: String) = category.updateCategoryDialogPath(path)

    fun submitCategoryDialog(name: String, path: String) = category.submitCategoryDialog(name, path)

    fun removeCategory(idx: Int) = category.removeCategory(idx)

    fun moveCategoryPublic(idx: Int, delta: Int) = category.moveCategoryPublic(idx, delta)

    fun openCategoryMenu(idx: Int) = category.openCategoryMenu(idx)

    fun dismissCategoryMenu() = category.dismissCategoryMenu()

    fun onCategoryMenuAction(action: CategoryMenuAction, idx: Int) = category.onCategoryMenuAction(action, idx)

    // ---------------- preview ----------------

    fun openPreview(path: String) {
        val f = File(path)
        if (!f.isFile) return
        val ext = Paths.splitName(f.name).second.drop(1).lowercase()
        val group = groupForExtension(ext)
        _state.update { state ->
            GridSelectionController.selectOnly(state, path).copy(
                previewPath = path,
                status = when (group) {
                    MediaGroup.AUDIO -> statusOf(R.string.msg_playing_audio_embedded)
                    MediaGroup.VIDEO -> statusOf(R.string.msg_playing_embedded)
                    else -> state.status
                },
            )
        }
    }

    fun closePreview() {
        _state.update { it.copy(previewPath = null) }
    }

    fun notifyOpeningCancelled() {
        _state.update { it.copy(status = statusOf(R.string.msg_opening_cancelled)) }
    }

    fun notifyOpenedWithSystemPlayer() {
        _state.update { it.copy(status = statusOf(R.string.msg_opened_with_system)) }
    }

    fun notifyCannotOpen(err: String) {
        _state.update { it.copy(status = statusOf(R.string.err_cannot_open, "e" to err)) }
    }

    // ---------------- selection ----------------

    fun onTileTap(path: String) {
        _state.update { GridSelectionController.onTileTap(it, path) }
    }

    fun onTileLongPress(path: String) {
        _state.update { GridSelectionController.onTileLongPress(it, path) }
    }

    fun toggleRangeSelection() {
        _state.update { GridSelectionController.toggleRangeSelection(it) }
    }

    fun selectThroughHere(path: String) =
        selectThroughHere(path, _state.value.files.map { it.path })

    fun selectThroughHere(path: String, orderedPaths: List<String>) {
        _state.update { current ->
            GridSelectionController.selectThroughHere(current, orderedPaths, path)
        }
    }

    fun sendSelectionToCategory(categoryPath: String) {
        val current = _state.value
        if (!current.selectionMode || current.selection.isEmpty()) return
        val paths = current.selection.toList()
        viewModelScope.launch {
            feed.sendPathsToCategory(paths, categoryPath, countAsFeed = false)
        }
    }

    fun exitSelectionMode() {
        _state.update { GridSelectionController.exitSelectionMode(it) }
    }

    fun selectAll() {
        _state.update { GridSelectionController.selectAll(it) }
    }

    fun clearSelection() {
        _state.update { GridSelectionController.clearSelection(it) }
    }

    // ---------------- transfers, undo & digit shortcuts ----------------

    fun onCategoryTap(idx: Int) = category.onCategoryTap(idx)

    fun moveSelectedToCategory(idx: Int) = category.moveSelectedToCategory(idx)

    fun movePathsToCategory(paths: List<String>, categoryPath: String): Boolean =
        undoCtl.doEnqueue(paths, categoryPath)

    fun isValidDestination(categoryPath: String): Boolean = undoCtl.isValidDestination(categoryPath)

    fun cancelTransfers() = undoCtl.cancelTransfers()

    fun undoLastMove() = undoCtl.undoLastMove()

    fun onDigit(k: Int) {
        val current = _state.value
        if (current.selectionMode && current.selection.isNotEmpty() && k in current.categories.indices) {
            sendSelectionToCategory(current.categories[k].path)
        } else {
            category.onDigit(k)
        }
    }

    // ---------------- feed mode & category avatars ----------------

    fun recordFeedPosition(session: FolderSession, path: String, index: Int) =
        controllers.feedSession.recordPosition(session, path, index)

    internal fun setFeedSortMode(mode: FeedSortMode, randomSeed: Long) {
        controllers.feedSession.session.value?.let { session ->
            controllers.feedSession.updateSort(session, mode.storageKey, randomSeed)
        }
    }

    internal suspend fun fileMetadataForSort(files: List<SortFile>) = scan.fileMetadataForSort(files)

    internal suspend fun canonicalPathsForSort(files: List<SortFile>) = scan.canonicalPathsForSort(files)

    fun flushFeedSession(): Boolean = controllers.feedSession.flush()

    fun checkReviewedPage(path: String) = feedReviewed.checkPage(path)

    suspend fun toggleReviewed(path: String): Boolean = feedReviewed.toggle(path)

    suspend fun setReviewed(path: String, reviewed: Boolean) =
        feedReviewed.setReviewed(path, reviewed)

    suspend fun clearReviewed() = feedReviewed.clear()

    fun setSwipeLeftCategory(path: String?) = feed.setSwipeLeftCategory(path)

    fun setSwipeRightCategory(path: String?) = feed.setSwipeRightCategory(path)

    fun toggleQuickCategory(path: String) = feed.toggleQuickCategory(path)

    fun setPinnedFeedActions(ids: List<String>) = feed.setPinnedFeedActions(ids)

    fun setFeedRailPosition(position: String) = feed.setFeedRailPosition(position)

    fun setFeedSoundOn(on: Boolean) = feed.setFeedSoundOn(on)

    fun setFeedAutoplay(on: Boolean) = feed.setFeedAutoplay(on)

    fun setFeedLoop(on: Boolean) = feed.setFeedLoop(on)

    fun setFeedTypeFilter(groups: List<String>) = feed.setFeedTypeFilter(groups)

    fun setAppLanguage(lang: String) = feed.setAppLanguage(lang)

    fun setShowQuickDock(on: Boolean) = feed.setShowQuickDock(on)

    fun setAutoQuickScanEnabled(on: Boolean) = feed.setAutoQuickScanEnabled(on)

    fun setDefaultDateSubfolderFormat(format: String) = feed.setDefaultDateSubfolderFormat(format)

    fun setCategoryDateSubfolderFormat(categoryPath: String, format: String?) =
        feed.setCategoryDateSubfolderFormat(categoryPath, format)

    fun setSwipeGuideSeen() = feed.setSwipeGuideSeen()

    fun sendPathToCategory(path: String, categoryPath: String): Boolean =
        feed.sendPathToCategory(path, categoryPath)

    suspend fun sendPathsToCategory(
        paths: List<String>,
        categoryPath: String,
        countAsFeed: Boolean = true,
    ): FeedBatchSendReport = feed.sendPathsToCategory(paths, categoryPath, countAsFeed)

    fun cancelPendingSend(path: String): Boolean = feed.cancelPendingSend(path)

    fun undoFeedSend(path: String) = feed.undoFeedSend(path)

    fun undoFeedBatch(paths: List<String>, journalRoundId: String? = null): Boolean =
        feed.undoFeedBatch(paths, journalRoundId)

    fun undoFeedLast(): List<String>? = feed.undoFeedLast()

    fun quickAddCategory(name: String, destinationPath: String) =
        feed.quickAddCategory(name, destinationPath)

    fun setCategoryAvatarImage(categoryPath: String, uri: Uri) = category.setCategoryAvatarImage(categoryPath, uri.toString())

    fun clearCategoryAvatar(categoryPath: String) = feed.clearCategoryAvatar(categoryPath)

    companion object {
        const val ADD_CATEGORY = SortConstants.ADD_CATEGORY
        const val ABSOLUTE_EXAMPLE = SortConstants.ABSOLUTE_EXAMPLE
        const val FEED_QUICK_MAX = SortConstants.FEED_QUICK_MAX
        const val SEND_SETTLE_MS = SortConstants.SEND_SETTLE_MS
        const val THUMB_MIN = SortConstants.THUMB_MIN
        const val THUMB_MAX = SortConstants.THUMB_MAX
    }
}
