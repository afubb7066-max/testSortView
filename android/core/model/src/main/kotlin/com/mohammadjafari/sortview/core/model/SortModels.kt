package com.mohammadjafari.sortview.core.model

import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.media.MediaGroup

/**
 * Pure domain/UI state models shared by controllers and screens.
 * Lives in `core.model` so controllers never depend on the `ui` screen package.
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
    /** Legacy categories kept for recovery because their paths are not mounted destinations. */
    val invalidCategoryPaths: List<String> = emptyList(),
    // grid
    val files: List<SortFile> = emptyList(),
    val scanning: Boolean = false,
    val foundCount: Int = 0,
    // thumbnail generation — bumped on every rescan
    val thumbGeneration: Int = 0,
    // status line
    val status: StatusMessage? = null,
    // selection
    val selection: Set<String> = emptySet(),
    val selectionMode: Boolean = false,
    /** Most recently added selected path; used as the start for grid range selection. */
    val selectionAnchorPath: String? = null,
    /** One-shot gesture mode: the next grid tap extends selection through that tile. */
    val selectionRangeArmed: Boolean = false,
    // tile tints / accepted files temporarily hidden while their transfer is pending
    val movingPaths: Set<String> = emptySet(),
    val pendingTransferPaths: Set<String> = emptySet(),
    val errorPaths: Set<String> = emptySet(),
    // transfer counters
    val done: Int = 0,
    val failed: Int = 0,
    val queued: Int = 0,
    val active: Int = 0,
    val busy: Boolean = false,
    val canUndo: Boolean = false,
    /** An Undo request is resolving or actively restoring files. */
    val undoActive: Boolean = false,
    // dialogs / menus
    val categoryDialogFor: Int? = null, // -1 = add, >= 0 = edit index
    val categoryDialogName: String? = null,
    val categoryDialogPath: String? = null,
    val categoryDialogError: StatusMessage? = null,
    val categoryMenuFor: Int? = null,
    val previewPath: String? = null,
    val setSaveDialog: Boolean = false,
    val setLoadDialog: Boolean = false,
    val setFiles: List<String> = emptyList(),
    val pendingLoadSet: String? = null,
    val confirmClearThumbs: Boolean = false,
    val showAbout: Boolean = false,
    // session view state
    val filterText: String = "",
    val sortByName: Boolean = true,
    val thumbSize: Int = Paths.DEFAULT_THUMB,
    // config-backed theme (desktop THEMES keys, default "dark")
    val theme: String = "dark",
    /** True once persisted config has been applied to state during cold start. */
    val initialSettingsLoaded: Boolean = false,
    /** Root navigation stays gated until config, recovery and initial folder setup finish. */
    val startupReady: Boolean = false,
    // bumped every time the user confirms a source-folder selection
    val folderSelectionEvent: Int = 0,
    // depth of the feed sent-files stack — drives the fixed rail Undo control
    val feedUndoDepth: Int = 0,
    // cumulative files sent from the feed this session
    val feedSentTotal: Int = 0,
    // per-folder reviewed-file store state; fingerprints are checked only on the settled page
    val reviewedStoreReady: Boolean = false,
    val reviewedCount: Int = 0,
    val reviewedPaths: Set<String> = emptySet(),
    val checkedReviewedPaths: Set<String> = emptySet(),
)

enum class CategoryMenuAction { EDIT, REMOVE, MOVE_UP, MOVE_DOWN }

/** Pure application constants shared across controllers and ViewModel facade. */
object SortConstants {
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

    /** Canonical theme keys matching desktop THEMES / SortThemes. */
    val KNOWN_THEMES: Set<String> = setOf("light", "paper", "graphite", "dark", "forest", "amoled")

    fun isKnownTheme(key: String): Boolean = key in KNOWN_THEMES
}
