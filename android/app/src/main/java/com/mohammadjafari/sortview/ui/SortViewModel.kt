package com.mohammadjafari.sortview.ui

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.data.AppConfigStore
import com.mohammadjafari.sortview.data.AndroidPrefs
import com.mohammadjafari.sortview.data.Category
import com.mohammadjafari.sortview.data.CategorySets
import com.mohammadjafari.sortview.data.FeedPrefs
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.fs.TransferHub
import com.mohammadjafari.sortview.fs.TreeUriResolver
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.media.ThumbnailEngine
import com.mohammadjafari.sortview.media.groupForExtension
import com.mohammadjafari.sortview.scan.ScanCache
import com.mohammadjafari.sortview.transfer.TransferService
import com.mohammadjafari.sortview.ui.controller.AppSettings
import com.mohammadjafari.sortview.ui.controller.CategoryController
import com.mohammadjafari.sortview.ui.controller.CategorySetsStore
import com.mohammadjafari.sortview.ui.controller.FeedController
import com.mohammadjafari.sortview.ui.controller.ScanController
import com.mohammadjafari.sortview.ui.controller.ThumbEnginePort
import com.mohammadjafari.sortview.ui.controller.TransferEnginePort
import com.mohammadjafari.sortview.ui.controller.UndoController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.io.File

/**
 * One file row in the grid. [group] comes from the desktop grouping tables
 * (media/MediaTypes.kt, main.py L308-315/L835-853) and decides whether the
 * tile shows a real thumbnail (video/PDF/archive) or a gradient type card.
 */
data class SortFile(val path: String, val name: String, val group: MediaGroup) {
    val ext: String = Paths.splitName(name).second.drop(1)
}

data class SortUiState(
    // config-backed state (config.json schema, contract #1)
    val candidateFolder: String = "",
    val folderUserSelected: Boolean = false,
    val lastBrowseDir: String = "",
    val includeSubfolders: Boolean = false,
    val categories: List<Category> = emptyList(),
    // grid
    val files: List<SortFile> = emptyList(),
    val scanning: Boolean = false,
    val foundCount: Int = 0,
    // thumbnail generation — bumped on every rescan like the desktop's
    // _thumbnail_generation (main.py L2846); produceState keys on it
    val thumbGeneration: Int = 0,
    // status line
    val status: StatusMessage? = null,
    // selection
    val selection: Set<String> = emptySet(),
    val selectionMode: Boolean = false,
    // tile tints (desktop backgrounds #fff5cc / #ffdddd)
    val movingPaths: Set<String> = emptySet(),
    val errorPaths: Set<String> = emptySet(),
    // transfer counters (desktop status bar)
    val done: Int = 0,
    val failed: Int = 0,
    val queued: Int = 0,
    val active: Int = 0,
    val busy: Boolean = false,
    val canUndo: Boolean = false,
    // dialogs / menus
    // v1.4.0: the in-app FolderPickerScreen is retired — every folder pick
    // rides the system ActivityResultContracts.OpenDocumentTree launcher
    // (fs/TreeUriResolver.kt resolves the returned tree Uri into a real
    // path), so the showFolderPicker / pickerTarget / pickerError state is
    // gone.
    val categoryDialogFor: Int? = null, // -1 = add, >= 0 = edit index
    // v1.0.2: the category dialog fields live in the state (not remember{})
    // so typing survives the folder-picker detour (RootApp swaps screens)
    // and rotation; null = dialog closed.
    val categoryDialogName: String? = null,
    val categoryDialogPath: String? = null,
    val categoryDialogError: StatusMessage? = null,
    val categoryMenuFor: Int? = null,
    // Phase 3: full-screen preview dialog (desktop preview panel parity).
    val previewPath: String? = null,
    // Phase 4: category sets + thumbnail cache + about (tool dialogs).
    val setSaveDialog: Boolean = false,
    val setLoadDialog: Boolean = false,
    val setFiles: List<String> = emptyList(),
    val pendingLoadSet: String? = null,
    val confirmClearThumbs: Boolean = false,
    val showAbout: Boolean = false,
    // Phase 4: session view state. The desktop keeps the filter text and
    // the sort mode on its widgets and does NOT persist them in config.json
    // (main.py L2260-2265); thumb_size IS persisted (L2098).
    val filterText: String = "",
    val sortByName: Boolean = true,
    val thumbSize: Int = Paths.DEFAULT_THUMB,
    // Phase 4: config-backed theme (desktop THEMES keys, default "dark").
    val theme: String = "dark",
    // v1.2.0: bumped every time the user CONFIRMS a source-folder selection
    // (applySourceTreeUri → applySourceFolderPath) — RootApp keys on it to
    // open the Reels feed
    // right after the pick. An equality check on the folder path cannot do
    // this job: the FIRST pick of a folder installs config.json already
    // carrying that folder, so "candidateFolder != lastFolder" never fires
    // and the very first pick left the user on the setup screen (v1.1.0
    // device-test bug #1).
    val folderSelectionEvent: Int = 0,
    // v1.3.0: depth of the feed sent-files stack — drives the rail Undo
    // button (badge + visibility). The v1.2.0 rail Undo keyed on canUndo
    // and targeted the file ON SCREEN, which after the auto-advance is
    // never the sent file, so the button never restored anything.
    val feedUndoDepth: Int = 0,
    // v1.3.0: total files sent from the feed this session (top-bar counter
    // "14 / 120 • sent: 3"). Cumulative: an Undo does not rewind it.
    val feedSentTotal: Int = 0,
)

/**
 * Phase 1 core (folder scanning, image grid, category management with the
 * 0-9 shortcuts, the safe transfer engine and the undo round) plus the
 * Phase 2 thumbnail engine — all behavior mirrored from desktop/main.py
 * (upstream v1.10.3), see the per-method comments for the exact line
 * references.
 *
 * v1.5.3 refactor: the domain logic moved to five controllers in
 * ui/controller/ (AppSettings, ScanController, UndoController,
 * CategoryController, FeedController — docs/REFACTOR_PLAN.md). This class
 * is now the thin facade the screens keep talking to: it wires the
 * controllers, hosts the Android-only glue (SAF picks, MediaStore refresh,
 * the transfer foreground service) and the pure tile state (selection,
 * preview), and delegates every other call one-to-one. Names, signatures,
 * state flows and behavior are unchanged.
 */
class SortViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow(SortUiState())
    val state: StateFlow<SortUiState> = _state

    // ---------------- controller wiring (v1.5.3 refactor — docs/REFACTOR_PLAN.md) ----------------
    // Part 1 moved config.json ownership into AppSettings; part 2 moved the
    // scan + disk scan cache into ScanController — the ScanPort below is
    // the real controller now, no longer an adapter.
    private val scan = ScanController(
        scope = viewModelScope,
        state = _state,
        scanCache = ScanCache(File(app.cacheDir, "scan")),
        thumbs = ThumbEnginePort(ThumbnailEngine(app)),
        thumbsDir = File(app.cacheDir, "thumbs"),
        undoActive = { undoCtl.isActive },
    )

    // v1.5.3 refactor part 3: the transfer pipeline + the undo round
    // machinery live in UndoController; the engine arrives through the
    // TransferPort adapter below.
    private val undoCtl: UndoController = UndoController(
        scope = viewModelScope,
        state = _state,
        transfer = TransferEnginePort(TransferHub.engine(app)),
        scan = scan,
        scanMediaPaths = { paths ->
            MediaScannerConnection.scanFile(app, paths.toTypedArray(), null, null)
        },
        startTransferService = { TransferService.start(app) },
    )

    private val settings = AppSettings(
        scope = viewModelScope,
        state = _state,
        store = AppConfigStore(app),
        deviceLanguage = {
            app.resources.configuration.locales.get(0).language
        },
        scan = scan,
    )

    // v1.1.0: Android-only feed preferences (quick dock pins, swipe
    // targets) — they live in filesDir/android_prefs.json via [AndroidPrefs],
    // NEVER in config.json: the desktop normalize drops unknown keys
    // (contract #1) and would erase them on the next desktop save.
    // v1.5.3 refactor part 5: the prefs FLOW lives in FeedController; the
    // facade only wires the file I/O lambdas.
    private val androidPrefs = AndroidPrefs(app)

    // v1.5.3 refactor part 5: the feed domain + android_prefs.json
    // ownership live in FeedController (single owner of FeedPrefs).
    private val feed: FeedController = FeedController(
        scope = viewModelScope,
        state = _state,
        loadPrefs = { androidPrefs.load() },
        savePrefs = { androidPrefs.save(it) },
        config = settings,
        undo = undoCtl,
    )

    // v1.5.3 refactor part 4: the category domain (CRUD, dialogs, sets,
    // avatars pipeline, grid sends) lives in CategoryController.
    private val category: CategoryController = CategoryController(
        scope = viewModelScope,
        state = _state,
        sets = CategorySetsStore(CategorySets(app)),
        app = app,
        config = settings,
        undo = undoCtl,
        closePreview = { closePreview() },
        forgetCategory = { path -> feed.forgetCategoryIfPresent(path) },
        onAvatarSaved = { categoryPath, avatarFile -> feed.recordCategoryAvatar(categoryPath, avatarFile) },
    )

    /** v1.5.3 refactor part 5: the FeedPrefs flow lives in FeedController. */
    val feedPrefs: StateFlow<FeedPrefs> get() = feed.feedPrefs

    init {
        // v1.5.3 refactor part 3: the three engine collectors + the
        // transfer/undo pipeline live in UndoController now.
        undoCtl.attach()
        // Moves finished while the UI was gone (the service kept the
        // process alive) re-enter the undo bookkeeping here; drops
        // counted by the notification Stop action reduce the expected
        // count exactly like a UI-side cancel.
        undoCtl.reconcileOrphanedTransfers()
        // Desktop __init__: restore the saved folder under the same guards
        // (L1963-1978), save the config once (L2062), rescan (L2063).
        // v1.5.3 refactor part 1: the restore rules + the config write live
        // in AppSettings (docs/REFACTOR_PLAN.md).
        val folder = settings.applyInitialRestore()
        settings.saveConfig()
        if (folder.isNotEmpty()) {
            // v1.5.2: the cold start tries the disk scan cache first — a
            // fresh listing appears instantly with NO scan; a stale one
            // still appears instantly and settles with one silent rescan;
            // a miss falls through to the normal scan.
            scan.openFolderWithCache(folder)
        } else {
            _state.update { it.copy(status = statusOf(R.string.msg_please_select_folder)) }
        }
    }

    // ---------------- scanning delegates (ScanController — refactor part 2) ----------------

    fun refresh() = scan.refresh()

    /** MainActivity ON_RESUME: silent rescan only for OUTSIDE changes. */
    fun refreshIfFolderChanged() = scan.refreshIfFolderChanged()

    /** Desktop filter row (main.py L2259-2266): a full rescan per change. */
    fun applyFilter(text: String) = scan.applyFilter(text)

    // v1.5.3 refactor part 1: setSortByName / setThumbSize / setTheme moved
    // to AppSettings (docs/REFACTOR_PLAN.md) — the facade keeps the exact
    // public API.

    /** Desktop sort combo (main.py L2264, L2437): a full rescan on switch. */
    fun setSortByName(name: Boolean) = settings.setSortByName(name)

    /** Desktop thumb slider (main.py L2271-2277): persist thumb_size. */
    fun setThumbSize(size: Int) = settings.setThumbSize(size)

    /** Desktop theme combo (main.py L2212, L2506): unknown keys fall back to "dark". */
    fun setTheme(key: String) = settings.setTheme(key)

    // ---------------- category sets (main.py L2728-2781) ----------------
    // v1.5.3 refactor part 4: the ten category-set flows moved to
    // CategoryController — the facade keeps the exact public API.

    fun startSaveCategorySet() = category.startSaveCategorySet()

    fun dismissSaveCategorySet() = category.dismissSaveCategorySet()

    fun saveCategorySet(name: String) = category.saveCategorySet(name)

    fun startLoadCategorySet() = category.startLoadCategorySet()

    fun dismissLoadCategorySet() = category.dismissLoadCategorySet()

    fun chooseCategorySet(fileName: String) = category.chooseCategorySet(fileName)

    fun cancelReplaceMerge() = category.cancelReplaceMerge()

    fun applyCategorySet(replace: Boolean) = category.applyCategorySet(replace)

    fun exportCategorySetTo(uri: Uri) = category.exportCategorySetTo(uri)

    fun importCategorySetFrom(uri: Uri) = category.importCategorySetFrom(uri)

    // ---------------- thumbnail cache + about (main.py L3885) ----------------

    // v1.5.3 refactor part 2: the thumbnail-cache maintenance trio moved to
    // ScanController (the engine + the follow-up rescan live there).
    fun startClearThumbnailCache() = scan.startClearThumbnailCache()

    fun dismissClearThumbnailCache() = scan.dismissClearThumbnailCache()

    fun clearThumbnailCache() = scan.clearThumbnailCache()

    // v1.5.3 refactor part 1: the about dialog state moved to AppSettings.
    fun showAbout() = settings.showAbout()

    fun dismissAbout() = settings.dismissAbout()

    /**
     * Lazy thumbnail loader for the grid tiles (refactor part 2: body in
     * ScanController — Compose only composes visible tiles, so per-tile
     * on-demand loading IS the desktop's "visible thumbnails first, rest
     * in background" queue, main.py L3002-3051). Images are not routed
     * through here — Coil covers them with its own caches.
     */
    suspend fun loadThumbnail(file: SortFile, reqPx: Int): Bitmap? = scan.loadThumbnail(file, reqPx)

    // ---------------- system folder picker (v1.4.0) ----------------

    // The in-app FolderPickerScreen is retired: every folder pick now runs
    // the official Android documents UI (ActivityResultContracts.
    // OpenDocumentTree) where the user browses internal storage, SD card
    // or USB-OTG graphically and confirms with "Use this folder". The
    // returned tree Uri is resolved into a REAL path by TreeUriResolver
    // (fs/TreeUriResolver.kt), so the File-based scan/transfer/undo engine
    // keeps working unchanged — on the internal storage AND on the SD card
    // (MANAGE_EXTERNAL_STORAGE makes plain File I/O valid on both).

    /**
     * SOURCE pick from the system folder picker: resolve the tree Uri,
     * keep a persistable grant (belt-and-suspenders next to
     * MANAGE_EXTERNAL_STORAGE) and switch the browse folder.
     */
    fun applySourceTreeUri(uri: Uri) {
        val resolved = resolveTreeUriOrReport(uri) ?: return
        settings.applySourceFolderPath(resolved.path)
    }

    /**
     * CATEGORY pick from the system folder picker: resolve the tree Uri
     * and hand the path back to the still-open category dialog.
     */
    fun applyCategoryTreeUri(uri: Uri) {
        val resolved = resolveTreeUriOrReport(uri) ?: return
        category.applyCategoryFolderPath(resolved.path)
    }

    /**
     * v1.5.0: SOURCE pick from the in-app StorageBrowserSheet — the sheet
     * works on real paths (MANAGE_EXTERNAL_STORAGE), so there is no SAF
     * Uri to resolve; validation lives in applySourceFolderPath.
     */
    fun applySourcePickedPath(path: String) = settings.applySourceFolderPath(path)

    /**
     * v1.5.0: CATEGORY pick from the in-app StorageBrowserSheet — the
     * path lands back in the still-open category dialog.
     */
    fun applyCategoryPickedPath(path: String) = category.applyCategoryFolderPath(path)

    /** Initial location hint for the system picker (best effort). */
    fun sourceTreeUriHint(): Uri? = TreeUriResolver.initialUriHint(
        _state.value.candidateFolder.ifEmpty { _state.value.lastBrowseDir },
    )

    /** The CATEGORY dialog Browse starts from the dialog's own path. */
    fun categoryTreeUriHint(): Uri? = TreeUriResolver.initialUriHint(
        _state.value.categoryDialogPath?.takeIf { it.isNotBlank() }
            ?: _state.value.candidateFolder.ifEmpty { _state.value.lastBrowseDir },
    )

    /** Shared resolve-or-report tail of both SAF picks. */
    private fun resolveTreeUriOrReport(uri: Uri): File? {
        val resolved = TreeUriResolver.resolve(getApplication(), uri)
        if (resolved == null || !resolved.isDirectory) {
            // Non-local provider (Drive & friends) or an unresolvable
            // volume — one clear message for both languages.
            _state.update { it.copy(status = statusOf(R.string.err_uri_not_local)) }
            return null
        }
        try {
            getApplication<Application>().contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        } catch (_: Exception) {
            // MANAGE_EXTERNAL_STORAGE covers the resolved path regardless.
        }
        return resolved
    }

    // v1.5.3 refactor part 1: applySourceFolderPath — the SOURCE branch of
    // the old applyFolderSelection — moved to AppSettings
    // (docs/REFACTOR_PLAN.md).

    // v1.5.3 refactor part 4: applyCategoryFolderPath — the CATEGORY branch
    // of the old applyFolderSelection — moved to CategoryController.

    /**
     * v1.4.0: the "include subfolders" switch lives on HomeSetupScreen now
     * (the old checkbox belonged to the removed FolderPickerScreen).
     * Toggling it re-scans so the grid and the feed immediately match.
     * v1.5.3 refactor part 1: moved to AppSettings.
     */
    fun setIncludeSubfolders(enabled: Boolean) = settings.setIncludeSubfolders(enabled)

    // ---------------- categories (main.py L2632-2783) ----------------
    // v1.5.3 refactor part 4: the CRUD + dialog + menu + reorder logic
    // moved to CategoryController — the facade keeps the exact public API.

    fun startAddCategory() = category.startAddCategory()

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

    // ---------------- preview (Phase 3, desktop show_preview L3446) ----------------

    /**
     * Open the full-screen preview dialog. Video/audio auto-play immediately
     * like the desktop preview panel (show_preview L3449-3464).
     *
     * v1.0.2: one tap on a grid tile opens the preview (the old flow needed
     * a double-tap, which made Compose delay EVERY single tap ~300 ms and
     * felt like "files need several clicks"). The previewed file IS the
     * active selection — desktop parity, where a list click previews AND
     * selects — so category taps / digit shortcuts move exactly this file.
     * The "playing" status is only set for media that actually plays; the
     * old code stamped "Playing (embedded player)" on every PDF and image.
     */
    fun openPreview(path: String) {
        val f = File(path)
        if (!f.isFile) return
        val ext = Paths.splitName(f.name).second.drop(1).lowercase()
        val group = groupForExtension(ext)
        _state.update {
            it.copy(
                previewPath = path,
                selection = setOf(path),
                status = when (group) {
                    MediaGroup.AUDIO -> statusOf(R.string.msg_playing_audio_embedded)
                    MediaGroup.VIDEO -> statusOf(R.string.msg_playing_embedded)
                    else -> it.status
                },
            )
        }
    }

    /**
     * Close the preview. The dialog leaving composition releases the
     * Media3 player and its file handle (desktop _reset_preview L3146).
     */
    fun closePreview() {
        _state.update { it.copy(previewPath = null) }
    }

    /** Desktop L3401: the user answered No to the "Run this file?" guard. */
    fun notifyOpeningCancelled() {
        _state.update { it.copy(status = statusOf(R.string.msg_opening_cancelled)) }
    }

    /** Desktop L3422 (open_selected_with_system_player success path). */
    fun notifyOpenedWithSystemPlayer() {
        _state.update { it.copy(status = statusOf(R.string.msg_opened_with_system)) }
    }

    /** Desktop L3984 (open_file catch) and L3427: "Cannot open: {e}". */
    fun notifyCannotOpen(err: String) {
        _state.update { it.copy(status = statusOf(R.string.err_cannot_open, "e" to err)) }
    }

    // ---------------- selection ----------------

    /** Only used in selection mode (multi-select toggling); a plain tap opens the preview. */
    fun onTileTap(path: String) {
        _state.update {
            val sel = if (path in it.selection) it.selection - path else it.selection + path
            it.copy(selection = sel)
        }
    }

    fun onTileLongPress(path: String) {
        _state.update { it.copy(selectionMode = true, selection = it.selection + path) }
    }

    fun exitSelectionMode() {
        _state.update { it.copy(selectionMode = false, selection = emptySet()) }
    }

    fun selectAll() {
        _state.update {
            it.copy(selectionMode = true, selection = it.files.map { f -> f.path }.toSet())
        }
    }

    fun clearSelection() {
        _state.update { it.copy(selection = emptySet()) }
    }

    // ---------------- moving files (main.py L3598-3693) ----------------
    // v1.5.3 refactor part 4: the grid send path (category bar tap, digit
    // shortcut) moved to CategoryController, debounces included; the
    // enqueue itself goes through UndoController.

    fun onCategoryTap(idx: Int) = category.onCategoryTap(idx)

    fun moveSelectedToCategory(idx: Int) = category.moveSelectedToCategory(idx)

    // v1.5.3 refactor part 3: doEnqueue, onEngineEvent, onTransferFinished,
    // onTransferError, scanMedia and cancelTransfers — the whole transfer
    // pipeline bound to the UndoCoordinator batch lifecycle — moved to
    // UndoController (docs/REFACTOR_PLAN.md §4.1).

    /** Notification Stop action parity: cancel the whole queue. */
    fun cancelTransfers() = undoCtl.cancelTransfers()

    // ---------------- undo (main.py L3766-3884) ----------------

    // v1.5.3 refactor part 3: refreshUndoState, undoLastMove, runUndoBatch
    // and onUndoFinished moved to UndoController — the facade keeps the
    // exact public API.

    fun undoLastMove() = undoCtl.undoLastMove()

    // ---------------- digit shortcuts (main.py L4022) ----------------

    /** Digit 0-9 pressed (on-screen category chips or a hardware keyboard). */
    fun onDigit(k: Int) = category.onDigit(k)

    // v1.5.3 refactor part 3: restoreMove + onUndoFinished moved to
    // UndoController (the FeedRestoreMerger merge + the scan.statusAfterRescan
    // hand-off ride along unchanged).

    // ---------------- feed mode (v1.1.0) ----------------
    // v1.5.3 refactor part 5: the whole feed surface — prefs setters, the
    // 200 ms settle send, its cancel, the Snackbar/rail undo pair, the
    // quick add and the android_prefs.json bookkeeping — moved to
    // FeedController (docs/REFACTOR_PLAN.md). The facade keeps the exact
    // public API.

    /** Swipe-left send target (null = off). Persisted in android_prefs.json. */
    fun setSwipeLeftCategory(path: String?) = feed.setSwipeLeftCategory(path)

    /** Swipe-right send target (null = off). Persisted in android_prefs.json. */
    fun setSwipeRightCategory(path: String?) = feed.setSwipeRightCategory(path)

    /** Pin/unpin a category on the feed quick dock (max 6, tap order kept). */
    fun toggleQuickCategory(path: String) = feed.toggleQuickCategory(path)

    /** Feed sound switch (v1.2.0): false mutes videos and audio. */
    fun setFeedSoundOn(on: Boolean) = feed.setFeedSoundOn(on)

    /** Feed autoplay switch (v1.2.0): false pauses newly settled pages. */
    fun setFeedAutoplay(on: Boolean) = feed.setFeedAutoplay(on)

    /** Feed loop switch (v1.2.0): false plays media once and stops. */
    fun setFeedLoop(on: Boolean) = feed.setFeedLoop(on)

    /** Feed file-type filter (v1.2.0): empty list = show every group. */
    fun setFeedTypeFilter(groups: List<String>) = feed.setFeedTypeFilter(groups)

    /** v1.2.0: in-app language override — android_prefs.json only (contract #1). */
    fun setAppLanguage(lang: String) = feed.setAppLanguage(lang)

    /** v1.3.0: show / hide the bottom quick-shortcut bar. */
    fun setShowQuickDock(on: Boolean) = feed.setShowQuickDock(on)

    /** v1.3.0: the one-time swipe guide has been acknowledged. */
    fun setSwipeGuideSeen() = feed.setSwipeGuideSeen()

    /** Feed-mode single-file send (v1.1.0) with the 200 ms settle. */
    fun sendPathToCategory(path: String, categoryPath: String) = feed.sendPathToCategory(path, categoryPath)

    /** Cancel a feed send still inside its settle delay (Gmail-style). */
    fun cancelPendingSend(path: String): Boolean = feed.cancelPendingSend(path)

    /** v1.3.0: undo EXACTLY the send of [path] from the feed. */
    fun undoFeedSend(path: String) = feed.undoFeedSend(path)

    /** v1.3.0: the rail Undo — restores the MOST RECENTLY SENT file. */
    fun undoFeedLast(): String? = feed.undoFeedLast()

    /** v1.2.0: create a category right from the feed's send sheet. */
    fun quickAddCategory(name: String, parentDir: String): Boolean = feed.quickAddCategory(name, parentDir)

    // ---------------- category avatars (v1.3.0) ----------------
    // v1.5.3 refactor part 5: the decode pipeline lives in
    // CategoryController; the android_prefs.json bookkeeping (previous
    // picture deletion + the FeedPrefs write + the removal cleanup) lives
    // in FeedController — android_prefs.json is single-owner.

    /** v1.3.0: store a user-picked profile picture for a category. */
    fun setCategoryAvatarImage(categoryPath: String, uri: Uri) = category.setCategoryAvatarImage(categoryPath, uri)

    /** v1.3.0: drop a category's picture (back to the colour letter circle). */
    fun clearCategoryAvatar(categoryPath: String) = feed.clearCategoryAvatar(categoryPath)

    companion object {
        /** Sentinel index for the "Add Category" dialog. */
        const val ADD_CATEGORY = -1

        /** Android example path for the "enter an absolute path" warning. */
        const val ABSOLUTE_EXAMPLE = "/storage/emulated/0/Pictures"

        /** Feed quick dock capacity (v1.1.0). */
        const val FEED_QUICK_MAX = 6

        /** Feed send settle delay (ms) — the 200 ms player-release window. */
        const val SEND_SETTLE_MS = 200L

        /** Desktop slider bounds (main.py L2272-2273). */
        const val THUMB_MIN = 72
        const val THUMB_MAX = 420
    }
}

enum class CategoryMenuAction { EDIT, REMOVE, MOVE_UP, MOVE_DOWN }
