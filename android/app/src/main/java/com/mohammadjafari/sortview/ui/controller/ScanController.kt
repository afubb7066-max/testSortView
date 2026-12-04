package com.mohammadjafari.sortview.ui.controller

import android.graphics.Bitmap
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.model.StatusMessage
import com.mohammadjafari.sortview.core.model.statusOf
import com.mohammadjafari.sortview.fs.Filters
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.media.groupForExtension
import com.mohammadjafari.sortview.scan.FolderScanner
import com.mohammadjafari.sortview.scan.ScanCache
import com.mohammadjafari.sortview.scan.ScanError
import com.mohammadjafari.sortview.scan.ScanException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Alias so the JVM tests can replace the Android main dispatcher. */
private typealias MainDispatcher = kotlinx.coroutines.CoroutineDispatcher

/**
 * v1.5.3 refactor part 2: the scan + disk scan cache owner extracted from
 * SortViewModel (structure-only move — docs/REFACTOR_PLAN.md).
 *
 * Owns the full rescan ([scanFolder]), the v1.5.2 cache-first folder open
 * ([openFolderWithCache]), the silent external-change rescan
 * ([rescanSilently] / [performSilentScan]), the ON_RESUME fingerprint
 * bookkeeping ([refreshIfFolderChanged] / [updateFolderFingerprint]), the
 * extension filter ([applyFilter]) and the thumbnail-cache maintenance
 * trio. A plain Kotlin class — the only Android-typed dependency is the
 * injected [ThumbPort] (Bitmap), which the JVM tests fake out.
 */
class ScanController(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<SortUiState>,
    private val scanCache: ScanCache,
    private val thumbs: ThumbPort,
    private val thumbsDir: File,
    private val undoActive: () -> Boolean,
    /**
     * The UI-thread hop for state hand-backs (identical to the original
     * Dispatchers.Main.immediate call sites; the JVM tests inject
     * Dispatchers.Unconfined because Android's main looper does not exist
     * on the JVM).
     */
    private val mainDispatcher: MainDispatcher = Dispatchers.Main.immediate,
) : ScanPort {

    private var scanJob: Job? = null

    // v1.3.1: fingerprint of the scanned folder's top level (sorted entry
    // names, one readdir, no stats — Paths.topLevelFingerprint). Captured
    // at the end of every scan and after every in-app operation that
    // changes the folder (finished transfers, undo restores); MainActivity's
    // ON_RESUME observer compares it against disk via [refreshIfFolderChanged],
    // so only changes made OUTSIDE the app trigger a rescan. @Volatile:
    // written and read from IO coroutines as well as the Main thread.
    @Volatile private var folderFingerprint: String? = null
    private var silentScanJob: Job? = null
    private var fingerprintJob: Job? = null
    // v1.5.2: the 1.5 s debounced rewrite of the disk scan cache after
    // in-app changes (finished transfers, undo restores).
    private var cacheStampJob: Job? = null

    override var statusAfterRescan: StatusMessage? = null

    fun refresh() {
        scanFolder()
    }

    override fun scanFolder() {
        val folder = state.value.candidateFolder
        scanJob?.cancel()
        // Desktop load_files bumps _scan_generation and _thumbnail_generation
        // here (L2846): in-flight thumbnails from the old list must not leak
        // into the new one.
        thumbs.invalidate()
        state.update { it.copy(thumbGeneration = it.thumbGeneration + 1) }
        scanJob = scope.launch(Dispatchers.IO) {
            if (folder.isEmpty()) {
                folderFingerprint = null
                state.update {
                    it.copy(
                        files = emptyList(),
                        scanning = false,
                        selection = emptySet(),
                        selectionMode = false,
                        movingPaths = emptySet(),
                        errorPaths = emptySet(),
                        status = statusOf(R.string.msg_please_select_folder),
                    )
                }
                return@launch
            }
            state.update {
                it.copy(
                    scanning = true,
                    files = emptyList(),
                    selection = emptySet(),
                    selectionMode = false,
                    movingPaths = emptySet(),
                    errorPaths = emptySet(),
                    foundCount = 0,
                    status = statusOf(R.string.msg_scanning_folder),
                )
            }
            try {
                val buffer = mutableListOf<SortFile>()
                var found = 0
                // Desktop parses the filter at scan start (L2876) and drops
                // non-matching files at found-time (L2891) — "Found: {n}"
                // counts only kept files, exactly like len(_scan_buffer).
                val exts = Filters.parseExtensionFilter(state.value.filterText)
                FolderScanner().scan(File(folder), state.value.includeSubfolders) { f ->
                    if (exts.isNotEmpty() && Filters.suffixOf(f.name) !in exts) return@scan
                    found++
                    if (found % 100 == 0) {
                        // "Found: {n}" every 100 files (desktop L2893).
                        state.update { s ->
                            s.copy(foundCount = found, status = statusOf(R.string.status_found_n, "n" to found))
                        }
                    }
                    buffer.add(fileToSortFile(f))
                }
                // Desktop L2900-2902: Name = natural key; Type = suffix
                // first, natural name inside the group. The sort mode also
                // triggers a full rescan when switched (L2437).
                val mode = if (state.value.sortByName) Filters.Mode.NAME else Filters.Mode.TYPE
                val files = buffer.sortedWith(Comparator { a, b -> Filters.compare(a.name, b.name, mode) })
                state.update { it.copy(scanning = false, files = files) }
                // v1.3.1: capture the folder fingerprint now that the list
                // matches disk — the ON_RESUME sync baseline.
                folderFingerprint = Paths.topLevelFingerprint(File(folder))
                // v1.5.2: persist the finished listing so the next cold
                // start (or picker pick) can skip this exact scan.
                saveScanCache(folder, files)
                val after = statusAfterRescan
                statusAfterRescan = null
                state.update {
                    // The list is populated in one step on Android, so the
                    // desktop's "populating..." hop collapses into Ready.
                    it.copy(status = after ?: statusOf(R.string.msg_ready))
                }
            } catch (e: ScanException) {
                state.update {
                    it.copy(
                        scanning = false,
                        status = when (e.kind) {
                            ScanError.NOT_A_DIRECTORY -> statusOf(R.string.msg_folder_not_exist)
                        },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                state.update { it.copy(scanning = false, status = statusOf(R.string.msg_scan_failed)) }
            }
        }
    }

    /** The scanner's SortFile factory (name → MediaGroup fast path). */
    override fun fileToSortFile(file: File): SortFile {
        val suffix = Paths.splitName(file.name).second
        return SortFile(path = file.absolutePath, name = file.name, group = groupForExtension(suffix.drop(1)))
    }

    // ---------------- silent external-change sync (v1.3.1) ----------------

    /**
     * Recompute the folder fingerprint off the UI thread. Called after
     * every in-app operation that changes the scanned folder's contents
     * (a finished transfer, an undo restore, a full scan), so the ON_RESUME
     * check in [refreshIfFolderChanged] only fires for changes made
     * OUTSIDE the app — a send the app itself just did must never trigger
     * its own rescan.
     */
    override fun updateFolderFingerprint() {
        fingerprintJob?.cancel()
        fingerprintJob = scope.launch(Dispatchers.IO) {
            folderFingerprint = Paths.topLevelFingerprint(File(state.value.candidateFolder))
        }
        // v1.5.2: the same in-app change invalidates the disk cache's name
        // stamps — 1.5 s after the LAST change of a settling batch (a
        // whole selection, an undo round, a feed send) the entry is
        // rewritten with stamps read from the CURRENT disk state, so the
        // next cold start still opens with NO rescan. Without this, every
        // sorting session would leave a stale cache behind.
        cacheStampJob?.cancel()
        cacheStampJob = scope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(ScanCache.RESTAMP_DELAY_MS)
            val st = state.value
            val folder = st.candidateFolder
            if (folder.isEmpty()) return@launch
            // A real scan is in flight — it writes the cache itself at the
            // end with the authoritative listing; never race it.
            if (st.scanning || scanJob?.isActive == true || silentScanJob?.isActive == true) return@launch
            try {
                val paths = st.files.map { it.path }
                val stamps = ScanCache.collectStamps(File(folder), paths)
                // The listing and the stamps were read a few microseconds
                // apart — if ANOTHER in-app transfer finished in between,
                // the FRESH re-read below sees a different list and this
                // write is skipped: its own event already scheduled the
                // next restamp (the safe direction — a torn pairing could
                // otherwise show a ghost row on the next cold start).
                if (state.value.files.map { it.path } != paths) return@launch
                scanCache.save(File(folder), st.includeSubfolders, st.filterText, paths, stamps)
            } catch (_: Exception) {
            }
        }
    }

    /**
     * v1.5.2: persist a finished listing (paths + name stamps read from
     * the CURRENT disk state) so the next cold start / picker pick can
     * open this folder with no scan at all. Call sites already run on
     * Dispatchers.IO. Best effort: any failure just means the next open
     * scans normally.
     */
    private fun saveScanCache(folder: String, files: List<SortFile>) {
        if (folder.isEmpty()) return
        val st = state.value
        val paths = files.map { it.path }
        try {
            scanCache.save(File(folder), st.includeSubfolders, st.filterText, paths, ScanCache.collectStamps(File(folder), paths))
        } catch (_: Exception) {
        }
    }

    /**
     * MainActivity's ON_RESUME observer calls this on every foreground
     * return. One readdir (no stats) compares the stored fingerprint
     * against disk: nothing changed → nothing happens at all — no flicker,
     * no thumbnail re-decode, exactly as if the app never left. Something
     * changed outside the app (the file manager, the camera, a download)
     * → one silent rescan ([rescanSilently]).
     */
    fun refreshIfFolderChanged() {
        val st = state.value
        if (st.scanning) return                      // a real scan is running — it refreshes the fingerprint itself
        if (silentScanJob?.isActive == true) return  // a silent rescan is already in flight
        if (undoActive()) return                     // an undo is settling — its merge updates the list and the fingerprint
        if (st.candidateFolder.isEmpty()) return
        if (folderFingerprint == null) return        // never scanned this session
        scope.launch(Dispatchers.IO) {
            val before = folderFingerprint
            val now = Paths.topLevelFingerprint(File(state.value.candidateFolder))
            if (now == null || now == before) return@launch
            withContext(mainDispatcher) { rescanSilently() }
        }
    }

    /**
     * The scan [refreshIfFolderChanged] triggers: the same filter / sort /
     * scan contract as [scanFolder], but the live list stays on screen
     * until the fresh one is ready — no blanking flash, no selection
     * reset, no thumbnail-cache wipe (the grid and the feed pager just
     * swap to the new rows). The status line opens with
     * "Loading folder…" and lands on the new "Ready — {n} files in {s}s".
     * Error paths mirror [scanFolder]; a folder that vanished while the
     * app was away keeps the old list and shows the same message a manual
     * refresh would — never a blank screen.
     */
    private fun rescanSilently() {
        val folder = state.value.candidateFolder
        if (folder.isEmpty()) return
        scanJob?.cancel()
        val started = System.currentTimeMillis()
        silentScanJob = scope.launch(Dispatchers.IO) {
            performSilentScan(folder, started)
        }
    }

    /**
     * The body of the silent rescan, callable from any IO coroutine
     * (v1.5.2 extraction): [rescanSilently] launches it on its own job,
     * and the cold-start cache path in [openFolderWithCache] runs it
     * INLINE to settle a stale cache without cancelling its own
     * coroutine. Writes the disk scan cache at the end like every other
     * completed scan.
     */
    private suspend fun performSilentScan(folder: String, started: Long) {
        state.update { it.copy(status = statusOf(R.string.feed_loading_folder)) }
        try {
            val exts = Filters.parseExtensionFilter(state.value.filterText)
            val buffer = mutableListOf<SortFile>()
            FolderScanner().scan(File(folder), state.value.includeSubfolders) { f ->
                if (exts.isNotEmpty() && Filters.suffixOf(f.name) !in exts) return@scan
                buffer.add(fileToSortFile(f))
            }
            val mode = if (state.value.sortByName) Filters.Mode.NAME else Filters.Mode.TYPE
            val files = buffer.sortedWith(Comparator { a, b -> Filters.compare(a.name, b.name, mode) })
            val secs = java.lang.String.format(java.util.Locale.US, "%.1f", (System.currentTimeMillis() - started) / 1000.0)
            state.update {
                it.copy(
                    files = files,
                    status = statusOf(R.string.status_scan_ready_stats, "n" to files.size, "s" to secs),
                )
            }
            folderFingerprint = Paths.topLevelFingerprint(File(folder))
            saveScanCache(folder, files)
        } catch (e: ScanException) {
            state.update {
                it.copy(
                    scanning = false,
                    status = when (e.kind) {
                        ScanError.NOT_A_DIRECTORY -> statusOf(R.string.msg_folder_not_exist)
                    },
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            state.update { it.copy(status = statusOf(R.string.msg_scan_failed)) }
        }
    }

    /**
     * v1.5.2: folder open on a cold start (init) and on a SOURCE pick from
     * the picker. Tries the disk scan cache first — validation is one
     * readdir per folder, never per file:
     *  - fresh   → the cached listing appears immediately, NO scan runs at
     *    all (the whole point: close the app, reopen, nothing re-scans);
     *  - stale   → the cached listing still appears immediately, then one
     *    silent rescan ([performSilentScan]) replaces it — a download /
     *    camera / file-manager changed the folder since the last session,
     *    and the user never stares at a blank screen;
     *  - no cache → the normal [scanFolder] (first open, corrupt entry).
     * Manual refresh, the extension filter, the sort switch and the
     * subfolder switch keep their REAL scans — they are explicit user
     * requests ([scanFolder] writes the cache at the end either way).
     */
    override fun openFolderWithCache(folder: String) {
        if (folder.isEmpty()) {
            scanFolder()
            return
        }
        scanJob?.cancel()
        thumbs.invalidate()
        state.update { it.copy(thumbGeneration = it.thumbGeneration + 1) }
        val started = System.currentTimeMillis()
        val job = scope.launch(Dispatchers.IO) {
            val st = state.value
            val cached = scanCache.load(File(folder), st.includeSubfolders, st.filterText)
            if (cached == null) {
                withContext(mainDispatcher) { scanFolder() }
                return@launch
            }
            val fresh = cached.isFresh()
            val mode = if (state.value.sortByName) Filters.Mode.NAME else Filters.Mode.TYPE
            // Trust the validated listing: on a fresh cache every stamped
            // folder's entry set is unchanged, so the paths still exist —
            // building the rows needs NO stat at all (the group comes
            // from the name, like the scanner's own fast path).
            val files = cached.files.map { fileToSortFile(File(it)) }
                .sortedWith(Comparator { a, b -> Filters.compare(a.name, b.name, mode) })
            state.update {
                it.copy(
                    files = files,
                    scanning = false,
                    foundCount = files.size,
                    // Selection resets mirror [scanFolder] — a pick of a
                    // DIFFERENT folder must not inherit the old rows'
                    // selection state.
                    selection = emptySet(),
                    selectionMode = false,
                    movingPaths = emptySet(),
                    errorPaths = emptySet(),
                    status = if (fresh) {
                        statusOf(R.string.status_scan_ready_cache, "n" to files.size)
                    } else {
                        statusOf(R.string.feed_loading_folder)
                    },
                )
            }
            folderFingerprint = Paths.topLevelFingerprint(File(folder))
            if (fresh) return@launch
            // Stale: the cached list stays on screen while one silent
            // rescan replaces it (the rescanSilently contract — no
            // blanking, no selection reset, no thumbnail wipe).
            performSilentScan(folder, started)
        }
        scanJob = job
        silentScanJob = job
    }

    // ---------------- view state: filter (Phase 4) ----------------

    /**
     * Desktop filter row (main.py L2259-2266) with its 350 ms single-shot
     * timer (L2440-2442): every committed change re-runs load_files —
     * here a full [scanFolder]. Equal text is ignored (the first UI
     * emission after composition carries the restored value).
     */
    fun applyFilter(text: String) {
        if (text == state.value.filterText) return
        state.update { it.copy(filterText = text) }
        scanFolder()
    }

    // ---------------- thumbnail cache maintenance (main.py L3885) ----------------

    fun startClearThumbnailCache() {
        state.update { it.copy(confirmClearThumbs = true) }
    }

    fun dismissClearThumbnailCache() {
        state.update { it.copy(confirmClearThumbs = false) }
    }

    /**
     * clear_thumbnail_cache apply step (L3895-3913): wipe both cache
     * levels — the memory LRU ([ThumbPort.invalidate]) plus the disk
     * level at the engine's documented layout (injected [thumbsDir]) —
     * report "Thumbnail cache cleared: {n} files, {mb} MB" and reload the
     * list so thumbs regenerate (desktop L3913).
     */
    fun clearThumbnailCache() {
        state.update { it.copy(confirmClearThumbs = false) }
        scope.launch(Dispatchers.IO) {
            try {
                thumbsDir.mkdirs()
                var deleted = 0
                var total = 0L
                for (f in thumbsDir.listFiles() ?: emptyArray()) {
                    try {
                        if (f.isFile) {
                            total += f.length()
                            if (f.delete()) deleted++
                        }
                    } catch (_: Exception) {
                    }
                }
                thumbs.invalidate()
                val mb = String.format(java.util.Locale.US, "%.1f", total / (1024.0 * 1024.0))
                withContext(mainDispatcher) {
                    state.update {
                        it.copy(status = statusOf(R.string.msg_thumb_cleared, "n" to deleted, "mb" to mb))
                    }
                }
                // Desktop reloads the list afterwards (L3913).
                scanFolder()
            } catch (e: Exception) {
                withContext(mainDispatcher) {
                    state.update {
                        it.copy(
                            status = statusOf(
                                R.string.err_thumb_clear,
                                "e" to (e.message ?: e.toString()),
                            ),
                        )
                    }
                }
            }
        }
    }

    /**
     * Lazy thumbnail loader for the grid tiles. Compose only composes
     * visible tiles, so per-tile on-demand loading IS the desktop's
     * "visible thumbnails first, rest in background" queue
     * (main.py L3002-3051) collapsed into one mechanism. Images are not
     * routed through here — Coil covers them with its own caches.
     */
    suspend fun loadThumbnail(file: SortFile, reqPx: Int): Bitmap? =
        thumbs.thumbnailFor(file.path, file.ext, reqPx)
}
