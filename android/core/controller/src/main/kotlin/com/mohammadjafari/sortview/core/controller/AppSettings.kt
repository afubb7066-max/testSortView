package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.MsgKey
import com.mohammadjafari.sortview.core.model.SortConstants
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.model.statusOf
import com.mohammadjafari.sortview.data.AppConfigStore
import com.mohammadjafari.sortview.data.SortConfig
import com.mohammadjafari.sortview.core.model.normalizeCategories
import com.mohammadjafari.sortview.fs.AbsoluteDestinationPathValidator
import com.mohammadjafari.sortview.fs.DestinationPathValidator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

/** Result of validating and narrowly migrating config-backed category paths. */
data class CategoryDestinationMigration(
    val categories: List<com.mohammadjafari.sortview.core.model.Category>,
    val invalidPaths: List<String>,
    val changed: Boolean,
)

/** Pure path migration, parameterized by the app-supplied mounted-volume policy. */
fun migrateCategoryDestinations(
    categories: List<com.mohammadjafari.sortview.core.model.Category>,
    validator: DestinationPathValidator,
): CategoryDestinationMigration {
    val original = normalizeCategories(categories)
    var migratedAny = original != categories
    val migrated = original.map { category ->
        val path = File(category.path)
        if (validator.isValidDestination(path)) {
            category
        } else {
            val repaired = validator.repairMalformedDestination(path, category.name)
            if (repaired != null && validator.isValidDestination(repaired)) {
                val repairedPath = try {
                    repaired.canonicalPath
                } catch (_: Exception) {
                    repaired.absolutePath
                }
                if (repairedPath != category.path) migratedAny = true
                category.copy(path = repairedPath)
            } else {
                category
            }
        }
    }
    val normalized = normalizeCategories(migrated)
    if (normalized != categories) migratedAny = true
    val invalid = normalized
        .filterNot { validator.isValidDestination(File(it.path)) }
        .map { it.path }
    return CategoryDestinationMigration(normalized, invalid, migratedAny)
}

/**
 * v1.5.3 refactor part 1: the config.json owner extracted from
 * SortViewModel (structure-only move — docs/REFACTOR_PLAN.md).
 *
 * Everything that decides WHAT gets persisted into the desktop-compatible
 * config.json lives here: the saved-folder restore rules, the effective
 * language resolution, the thumb size / theme / sort / include-subfolders
 * setters, the browse-directory memory, the about dialog state and the
 * SOURCE branch of the folder pick. A plain Kotlin class — every
 * dependency comes from the constructor, no Context is touched (the
 * device language arrives through [deviceLanguage]).
 */
class AppSettings(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<SortUiState>,
    private val store: AppConfigStore,
    private val deviceLanguage: () -> String,
    private val scan: ScanPort,
    private val destinationValidator: DestinationPathValidator = AbsoluteDestinationPathValidator,
) : ConfigPort {

    private var rawConfig: kotlinx.serialization.json.JsonObject = store.load()
    private var cfg: SortConfig = store.parse(rawConfig)

    /**
     * Desktop __init__ restore: the saved folder under the same guards
     * (L1963-1978) written straight into the shared UI state. Returns the
     * restored (possibly empty) folder so the caller decides between
     * opening it and asking for a pick.
     */
    fun applyInitialRestore(): String {
        val (folder, userSelected) = applySavedFolderRules()
        val categoryMigration = migrateCategoryDestinations(cfg.categories, destinationValidator)
        state.update {
            it.copy(
                candidateFolder = folder,
                folderUserSelected = userSelected,
                // Publish one coherent restored state before releasing the
                // startup UI gate. A configured folder stays in its loading
                // state until the initial cache/scan result is available.
                scanning = folder.isNotEmpty(),
                initialSettingsLoaded = true,
                lastBrowseDir = cfg.lastBrowseDir,
                includeSubfolders = cfg.includeSubfolders,
                categories = categoryMigration.categories,
                invalidCategoryPaths = categoryMigration.invalidPaths,
                thumbSize = cfg.thumbSize.coerceIn(SortConstants.THUMB_MIN, SortConstants.THUMB_MAX),
                theme = if (SortConstants.isKnownTheme(cfg.theme)) cfg.theme else "dark",
            )
        }
        if (categoryMigration.changed) saveConfig()
        return folder
    }

    private fun applySavedFolderRules(): Pair<String, Boolean> =
        savedFolderRules(cfg.candidateFolder, cfg.folderUserSelected)

    // ---------------- config (main.py L2091) ----------------

    private fun effectiveLanguage(): String = resolveLanguage(cfg.language, deviceLanguage())

    /**
     * The one place that writes config.json (moved from SortViewModel,
     * refactor part 1).
     */
    override fun saveConfig() {
        val st = state.value
        val current = SortConfig(
            // candidate_folder stays empty unless the user actually picked a
            // folder (desktop L2093-2094).
            candidateFolder = if (st.folderUserSelected && st.candidateFolder.isNotEmpty()) st.candidateFolder else "",
            folderUserSelected = st.folderUserSelected && st.candidateFolder.isNotEmpty(),
            lastBrowseDir = st.lastBrowseDir,
            includeSubfolders = st.includeSubfolders,
            categories = normalizeCategories(st.categories),
            thumbSize = cfg.thumbSize,
            theme = cfg.theme,
            language = effectiveLanguage(),
        )
        rawConfig = store.merge(rawConfig, store.knownKeys(current, current.categories))
        val snapshot = rawConfig
        scope.launch(Dispatchers.IO) { store.save(snapshot) }
    }

    private fun rememberBrowseDir(folder: String) {
        try {
            val trimmed = folder.trim()
            if (trimmed.isEmpty()) return
            var p = File(trimmed)
            if (p.isFile) p = p.parentFile ?: p
            // The path text is stored even when it does not exist yet, so the
            // next dialog starts near it (desktop L2115-2133).
            state.update { it.copy(lastBrowseDir = p.path) }
            saveConfig()
        } catch (_: Exception) {
        }
    }

    /**
     * Desktop sort combo (main.py L2264, L2437): switching Name/Type runs
     * load_files() — a full rescan, not an in-place re-sort.
     */
    fun setSortByName(name: Boolean) {
        if (name == state.value.sortByName) return
        state.update { it.copy(sortByName = name) }
        scan.scanFolder()
    }

    /**
     * Desktop thumb slider (main.py L2271-2277, apply timer L2443-2445,
     * 280 ms): update the tile size and persist thumb_size. No rescan is
     * needed — the grid recomposes and thumbnails regenerate at the
     * requested size (their cache key includes reqPx).
     */
    fun setThumbSize(size: Int) {
        val v = size.coerceIn(SortConstants.THUMB_MIN, SortConstants.THUMB_MAX)
        if (v == cfg.thumbSize) return
        cfg = cfg.copy(thumbSize = v)
        state.update { it.copy(thumbSize = v) }
        saveConfig()
    }

    /**
     * Desktop theme combo (main.py L2212, L2506): apply + persist. Unknown
     * keys fall back to "dark" exactly like apply_theme (L2452-2453).
     */
    fun setTheme(key: String) {
        val v = if (SortConstants.isKnownTheme(key)) key else "dark"
        if (v == cfg.theme) return
        cfg = cfg.copy(theme = v)
        state.update { it.copy(theme = v) }
        saveConfig()
    }

    /**
     * v1.4.0: the "include subfolders" switch lives on HomeSetupScreen now
     * (the old checkbox belonged to the removed FolderPickerScreen).
     * Toggling it re-scans so the grid and the feed immediately match.
     */
    fun setIncludeSubfolders(enabled: Boolean) {
        if (state.value.includeSubfolders == enabled) return
        state.update { it.copy(includeSubfolders = enabled) }
        saveConfig()
        if (state.value.candidateFolder.isNotEmpty()) {
            scan.scanFolder()
        }
    }

    // ---------------- about dialog (Phase 4 tool dialogs) ----------------

    fun showAbout() {
        state.update { it.copy(showAbout = true) }
    }

    fun dismissAbout() {
        state.update { it.copy(showAbout = false) }
    }

    /**
     * Shared SOURCE branch of the old applyFolderSelection: validate the
     * path, mark the folder as user-selected, bump the v1.2.0
     * folderSelectionEvent (RootApp opens the feed — including the very
     * FIRST pick) and re-open through the disk scan cache (v1.5.2).
     */
    fun applySourceFolderPath(path: String) {
        val f = File(path)
        if (!f.isDirectory) {
            state.update { it.copy(status = statusOf(MsgKey.ERR_INVALID_FOLDER)) }
            return
        }
        state.update {
            it.copy(
                candidateFolder = f.path,
                folderUserSelected = true,
                // v1.4.0: the recursive flag moved to the HomeSetupScreen
                // switch (setIncludeSubfolders) — a folder pick no longer
                // resets it.
                folderSelectionEvent = it.folderSelectionEvent + 1,
            )
        }
        rememberBrowseDir(f.path)
        saveConfig()
        // v1.5.2: a pick re-opens through the disk scan cache — re-picking
        // the same folder (or one seen in the last 5 cached roots) shows
        // its listing instantly instead of re-scanning.
        scan.openFolderWithCache(f.path)
    }

    companion object {
        /**
         * Pure init-restore rules (desktop L1963-1978): a saved folder
         * counts only when the user actually selected it, and the Windows
         * desktop's "Desktop/To_sort" default is never restored on the
         * phone. Extracted as a pure function for the JVM tests.
         */
        fun savedFolderRules(candidateFolder: String, folderUserSelected: Boolean): Pair<String, Boolean> {
            var saved = candidateFolder.trim()
            var selected = folderUserSelected
            // Old builds wrote a default path without a user action — ignore it
            // unless the config explicitly says the user selected it.
            if (!selected) saved = ""
            if (saved.isNotEmpty()) {
                // Guard shared configs that came from a Windows desktop.
                val f = File(saved)
                if (f.name.lowercase() == "to_sort" && f.parentFile?.name?.lowercase() == "desktop") {
                    saved = ""
                    selected = false
                }
            }
            return saved to selected
        }

        /**
         * Pure language resolution (config.json contract): an explicit
         * "fa"/"en" wins; otherwise the device language decides.
         */
        fun resolveLanguage(saved: String, deviceLanguage: String): String {
            if (saved == "fa" || saved == "en") return saved
            return if (deviceLanguage == "fa") "fa" else "en"
        }
    }
}
