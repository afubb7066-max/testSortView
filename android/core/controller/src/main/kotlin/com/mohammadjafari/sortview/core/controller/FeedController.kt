package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.MsgKey
import com.mohammadjafari.sortview.core.model.FeedRailPosition
import com.mohammadjafari.sortview.core.model.SortConstants
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.model.statusOf
import com.mohammadjafari.sortview.core.model.QuickCategoryAddResult
import com.mohammadjafari.sortview.core.model.FeedShortcutPreferences
import com.mohammadjafari.sortview.data.FeedPrefs
import com.mohammadjafari.sortview.data.FeedUndoStack
import com.mohammadjafari.sortview.data.normalizedDateSubfolderPreferences
import com.mohammadjafari.sortview.fs.AbsoluteDestinationPathValidator
import com.mohammadjafari.sortview.fs.DestinationPathValidator
import com.mohammadjafari.sortview.fs.Paths
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Feed-domain controller and sole owner of [FeedPrefs] in `android_prefs.json`.
 *
 * Handles destination/action pins, playback and filter preferences, language/avatar metadata,
 * feed sends/cancellation/undo, and quick category creation. [UndoController] owns enqueue and
 * undo rounds; [FeedCategoryBookkeeping] handles category cleanup; [ConfigPort] handles config writes.
 */
class FeedController(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<SortUiState>,
    private val loadPrefs: () -> FeedPrefs,
    private val savePrefs: (FeedPrefs) -> Unit,
    private val config: ConfigPort,
    private val undo: UndoController,
    private val destinationValidator: DestinationPathValidator = AbsoluteDestinationPathValidator,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val destinationResolver: FeedDestinationPathResolver = CategoryRootDestinationPathResolver,
) {
    private val _feedPrefs = MutableStateFlow(
        loadPrefs().normalizedDateSubfolderPreferences().let { prefs ->
            prefs.copy(
                pinnedFeedActions = FeedShortcutPreferences.normalize(prefs.pinnedFeedActions),
                feedRailPosition = FeedRailPosition.normalize(prefs.feedRailPosition),
            )
        },
    )
    val feedPrefs: StateFlow<FeedPrefs> = _feedPrefs

    // v1.2.0: feed sends that are still inside their 200 ms settle delay.
    // The Snackbar Undo button must be able to CANCEL such a send instead
    // of undoing whatever sealed round happens to sit on the undo stack —
    // the v1.1.0 race (undo pressed while the send was still sleeping)
    // either found "nothing to undo" or restored the WRONG file.
    private val pendingSends = ConcurrentHashMap<String, Job>()

    // v1.3.0: paths actually sent from the feed, newest last. The rail
    // Undo button restores THE MOST RECENTLY SENT FILE via [undoFeedLast]
    // — no longer the file that happens to be on screen (which after the
    // pager auto-advance is never the sent one: the v1.2.0 "Undo never
    // works" device bug).
    private val feedUndoStack = FeedUndoStack()
    private val feedBatchSender = FeedBatchSender(
        scope = scope,
        state = state,
        undo = undo,
        feedUndoStack = feedUndoStack,
        destinationResolver = destinationResolver,
        onQueued = { destination, count, countAsFeed ->
            bumpCategoryUsage(destination, count)
            if (countAsFeed) state.update { it.copy(feedSentTotal = it.feedSentTotal + count) }
        },
    )
    val feedBatchReports: StateFlow<List<FeedBatchSendReport>> get() = feedBatchSender.reports
    private val categoryBookkeeping = FeedCategoryBookkeeping(scope, { _feedPrefs.value }, ::saveFeedPrefs)
    private val quickCategoryCreator = FeedQuickCategoryCreator(state, config, destinationValidator)

    // ---------------- feed preferences (android_prefs.json) ----------------

    /** Swipe-left send target (null = off). Persisted in android_prefs.json. */
    fun setSwipeLeftCategory(path: String?) {
        saveFeedPrefs(_feedPrefs.value.copy(swipeLeftPath = path))
    }

    /** Swipe-right send target (null = off). Persisted in android_prefs.json. */
    fun setSwipeRightCategory(path: String?) {
        saveFeedPrefs(_feedPrefs.value.copy(swipeRightPath = path))
    }

    /**
     * Pin/unpin a category on the feed quick dock (max 6 — the oldest pin
     * falls off, tap order is kept). Persisted in android_prefs.json.
     */
    fun toggleQuickCategory(path: String) {
        val current = _feedPrefs.value.quickCategories.toMutableList()
        if (!current.remove(path)) {
            if (current.size >= SortConstants.FEED_QUICK_MAX) current.removeAt(0)
            current.add(path)
        }
        saveFeedPrefs(_feedPrefs.value.copy(quickCategories = current))
    }

    /** Replace the ordered action pins on the feed rail (max five, unknown IDs removed). */
    fun setPinnedFeedActions(ids: List<String>) =
        saveFeedPrefs(_feedPrefs.value.copy(pinnedFeedActions = FeedShortcutPreferences.normalize(ids)))

    /** Keep the shortcut rail on a chosen physical edge (default right, independent of locale). */
    fun setFeedRailPosition(position: String) =
        saveFeedPrefs(_feedPrefs.value.copy(feedRailPosition = FeedRailPosition.normalize(position)))

    private fun saveFeedPrefs(p: FeedPrefs) {
        val normalized = p.normalizedDateSubfolderPreferences()
        _feedPrefs.value = normalized
        scope.launch(Dispatchers.IO) { persistPrefs(normalized) }
    }

    /**
     * v1.6.0 part 0 — fix of the v1.5.1 «پوشه‌های اخیر» bug: the whole
     * save is a fresh-read MERGE, not a whole-file write of [p].
     * android_prefs.json has exactly two writers: this controller
     * (everything except the recents ring) and ui/PickerSupport
     * (recentPickerPaths — the safe co-writer). The in-memory [_feedPrefs]
     * was loaded ONCE at construction, so writing [p] back verbatim would
     * silently ERASE every recents entry the picker saved since then —
     * the recents ring was visibly wiped by the FIRST feed send, whose
     * bumpCategoryUsage save carried the stale snapshot. Every save
     * therefore re-reads the CURRENT file and keeps the co-written field;
     * only the FeedController-owned fields ride on [p].
     */
    private fun persistPrefs(p: FeedPrefs) {
        savePrefs(p.copy(recentPickerPaths = loadPrefs().recentPickerPaths))
    }

    /** Feed sound switch (v1.2.0): false mutes videos and audio. */
    fun setFeedSoundOn(on: Boolean) = saveFeedPrefs(_feedPrefs.value.copy(soundOn = on))

    /** Feed autoplay switch (v1.2.0): false pauses newly settled pages. */
    fun setFeedAutoplay(on: Boolean) = saveFeedPrefs(_feedPrefs.value.copy(autoplay = on))

    /** Feed loop switch (v1.2.0): false plays media once and stops. */
    fun setFeedLoop(on: Boolean) = saveFeedPrefs(_feedPrefs.value.copy(loop = on))

    /** Feed file-type filter (v1.2.0): empty list = show every group. */
    fun setFeedTypeFilter(groups: List<String>) =
        saveFeedPrefs(_feedPrefs.value.copy(typeFilter = groups))

    /** v1.3.0: show / hide the bottom destination-category dock. */
    fun setShowQuickDock(on: Boolean) =
        saveFeedPrefs(_feedPrefs.value.copy(showQuickDock = on))

    /** S28: opt in to lightweight background Quick Scans after folder listings complete. */
    fun setAutoQuickScanEnabled(on: Boolean) =
        saveFeedPrefs(_feedPrefs.value.copy(autoQuickScanEnabled = on))

    /** v1.3.0: the one-time swipe guide has been acknowledged. */
    fun setSwipeGuideSeen() = saveFeedPrefs(_feedPrefs.value.copy(swipeGuideSeen = true))

    /** S35: set the default date-subfolder layout for categories without an override. */
    fun setDefaultDateSubfolderFormat(format: String) =
        categoryBookkeeping.setDefaultDateSubfolderFormat(format)

    /** S35: set a category override, or pass null to inherit the global default. */
    fun setCategoryDateSubfolderFormat(categoryPath: String, format: String?) =
        categoryBookkeeping.setDateSubfolderFormat(categoryPath, format)

    /** The stored category override, or the global default when it inherits. */
    fun effectiveDateSubfolderFormat(categoryPath: String): String =
        categoryBookkeeping.effectiveDateSubfolderFormat(categoryPath)

    /** Move the category's date-subfolder override when its destination path changes. */
    fun moveCategoryDateSubfolderFormat(oldPath: String, newPath: String) =
        categoryBookkeeping.moveDateSubfolderFormat(oldPath, newPath)

    /**
     * v1.2.0: in-app language override ("fa" / "en" / system).
     * Lives in android_prefs.json ONLY — saveConfig keeps writing the
     * desktop-owned config.json key untouched (contract #1); the override
     * is applied by MainActivity.attachBaseContext on the next recreate.
     *
     * v1.3.0: the system choice is stored EXPLICITLY as "system" (not "")
     * so AndroidPrefs.peekLanguage can short-circuit instead of falling
     * back to the stale device language saveConfig parked in config.json.
     *
     * v1.3.0 race fix: the prefs file is written to disk BEFORE the new
     * value is published. MainActivity recreates the Activity the moment
     * the flow changes, and attachBaseContext re-reads the FILE — the old
     * publish-then-save ordering meant the first tap stored nothing and
     * the language only changed on the second tap.
     */
    fun setAppLanguage(lang: String) {
        val v = if (lang == "fa" || lang == "en") lang else "system"
        val current = _feedPrefs.value
        if (current.language == v) return
        scope.launch {
            val p = current.copy(language = v)
            // persistPrefs (not raw savePrefs): the language save writes
            // the whole file too and must keep the co-written recents
            // ring exactly like every other save (v1.6.0 part 0).
            withContext(Dispatchers.IO) { persistPrefs(p) }
            _feedPrefs.value = p // publish last: recreate must read fresh
        }
    }

    /**
     * v1.3.0: bump the send counter of [categoryPath] for the send-sheet
     * "most used" ordering. Keys are matched canonically (Paths.samePath)
     * so a re-picked folder with a different spelling still accumulates
     * on the same entry.
     */
    private suspend fun bumpCategoryUsage(categoryPath: String, amount: Int = 1) {
        if (amount <= 0) return
        val snapshot = _feedPrefs.value
        val key = withContext(Dispatchers.IO) {
            snapshot.categoryUsage.keys.firstOrNull { Paths.samePath(File(it), File(categoryPath)) }
                ?: categoryPath
        }
        withContext(mainDispatcher) {
            val prefs = _feedPrefs.value
            val updated = ((prefs.categoryUsage[key] ?: 0).toLong() + amount)
                .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            saveFeedPrefs(prefs.copy(categoryUsage = prefs.categoryUsage + (key to updated)))
        }
    }

    // ---------------- feed sends (v1.1.0) ----------------

    suspend fun sendPathsToCategory(paths: List<String>, categoryPath: String, countAsFeed: Boolean = true): FeedBatchSendReport =
        feedBatchSender.sendPathsToCategory(paths, categoryPath, countAsFeed, effectiveDateSubfolderFormat(categoryPath))

    /** Feed single-file send; the registered settle/resolution job stays cancellable until enqueue. */
    fun sendPathToCategory(path: String, categoryPath: String): Boolean {
        val f = File(path)
        if (!f.isFile) return false
        val dst = categoryPath.trim()
        if (!isValidDestination(dst)) return false
        state.update {
            it.copy(status = statusOf(MsgKey.MSG_PREPARING_TRANSFER), errorPaths = it.errorPaths - path)
        }
        val job = scope.launch {
            kotlinx.coroutines.delay(SortConstants.SEND_SETTLE_MS)
            val queued = try {
                val requests = destinationResolver.resolveRequests(
                    listOf(path), dst, effectiveDateSubfolderFormat(dst),
                )
                undo.doEnqueuePrepared(requests)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            } finally {
                pendingSends.remove(path)
            }
            if (!queued) {
                state.update { it.copy(errorPaths = it.errorPaths + path) }
                return@launch
            }
            // v1.3.0: record the send for the fixed rail Undo action (the stack behind
            // [undoFeedLast]) and for the session counter + the send-sheet
            // "most used" sort. Push AFTER doEnqueue so a cancelled settle
            // never pollutes the stack.
            feedUndoStack.push(path)
            bumpCategoryUsage(dst)
            state.update {
                it.copy(feedUndoDepth = feedUndoStack.size, feedSentTotal = it.feedSentTotal + 1)
            }
        }
        pendingSends[path] = job
        return true
    }

    private fun isValidDestination(path: String): Boolean =
        path.isNotBlank() && destinationValidator.isValidDestination(File(path))

    /**
     * Cancel a feed send that is still inside its settle delay. Returns
     * true when the send was cancelled BEFORE reaching the engine — the
     * caller must then simply un-hide the file, no undo bookkeeping is
     * involved at all. False means the send already reached the engine
     * (or never existed); the caller falls back to [undoFeedSend].
     */
    fun cancelPendingSend(path: String): Boolean {
        val job = pendingSends.remove(path) ?: return false
        job.cancel()
        return true
    }

    /**
     * v1.3.0: undo EXACTLY the send of [path] from the feed.
     *
     *  - a still-pending send (200 ms settle) is cancelled — nothing was
     *    moved, the file just reappears;
     *  - otherwise the newest undo round that actually contains [path]
     *    is popped ([UndoController.popRoundContaining]) — never a
     *    different, older round. The engine queue is awaited first so the
     *    just-started send has reported back and sealed its round.
     *
     * v1.3.0: ALSO removes [path] from the feed sent-files stack — the
     * Snackbar Undo and the fixed rail Undo action share it, so restoring a file
     * one way must make the other way forget it (no double restore).
     */
    fun undoFeedSend(path: String) {
        // v1.4.0: StateFlow conflation on sub-millisecond transfers can
        // leave a stale OPEN batch behind after the queue already drained
        // (the idle progress tick beat the last Finished event). Reconcile
        // the hub backlog and re-run the seal BEFORE the fast path, so a
        // ready round never waits behind the 15 s deadline below.
        undo.reconcileAndSealIfIdle()
        if (feedUndoStack.remove(path)) {
            state.update { it.copy(feedUndoDepth = feedUndoStack.size) }
        }
        if (cancelPendingSend(path)) {
            state.update { it.copy(status = statusOf(MsgKey.MSG_SEND_CANCELLED)) }
            return
        }
        if (undo.canUndoNow) {
            // Fast path: nothing in flight — the round is already sealed.
            val batch = undo.popRoundContaining(path)
            if (batch != null) {
                undo.runUndoBatch(batch)
                return
            }
        }
        // The send may still be queued/running: wait for it to report back
        // and seal, then pop the round that contains this path.
        undo.setBusyAndRefresh(true)
        scope.launch(Dispatchers.IO) {
            val deadline = System.currentTimeMillis() + UndoController.UNDO_WAIT_MS
            // v1.3.0: wait until the queue drained AND the undo batch is
            // closed — engine.isIdle() can read true milliseconds BEFORE
            // the Finished event sealed the batch on the Main thread, and
            // the pop then found nothing (the "second Undo press works"
            // device bug).
            while ((!undo.engineIdle || undo.hasOpenBatch) &&
                System.currentTimeMillis() < deadline
            ) {
                kotlinx.coroutines.delay(50)
            }
            withContext(mainDispatcher) {
                // popRoundContaining MUTATES the coordinator — it must run
                // on the SAME (Main) thread every other coordinator touch
                // uses. Popping it here on Dispatchers.IO raced the Main
                // thread's batch bookkeeping (v1.2.0 concurrency bug).
                val batch = undo.popRoundContaining(path)
                if (batch == null) {
                    undo.setBusyAndRefresh(false)
                    state.update { it.copy(status = statusOf(MsgKey.MSG_NOTHING_TO_UNDO)) }
                } else {
                    undo.runUndoBatch(batch)
                }
            }
        }
    }

    /**
     * v1.3.0: the fixed rail Undo action — restores the MOST RECENTLY SENT file from
     * the feed, whatever is on screen right now (the v1.2.0 button keyed
     * on the visible file, which after the auto-advance is never the sent
     * one, so it could never find its undo round).
     *
     * Returns the restored action paths — or null when nothing was sent —
     * so FeedScreen can unhide the whole group and resume at its first path
     * once the rescan re-adds the files to the feed list.
     */
    fun undoFeedLast(): List<String>? {
        val paths = feedUndoStack.pop()
        if (paths.isNullOrEmpty()) {
            state.update { it.copy(status = statusOf(MsgKey.MSG_NOTHING_TO_UNDO)) }
            return null
        }
        state.update { it.copy(feedUndoDepth = feedUndoStack.size) }
        // All paths in one stack action were enqueued as one undo batch;
        // any member identifies that whole batch in UndoController.
        undoFeedSend(paths.first())
        return paths
    }

    /** Create a category at the exact destination entered or picked by the user. */
    fun quickAddCategory(name: String, destinationPath: String): QuickCategoryAddResult =
        quickCategoryCreator.add(name, destinationPath)

    // ---------------- category preference bookkeeping ----------------

    fun forgetCategoryIfPresent(path: String) = categoryBookkeeping.forgetCategory(path)

    fun clearCategoryAvatar(categoryPath: String) = categoryBookkeeping.clearAvatar(categoryPath)

    fun recordCategoryAvatar(categoryPath: String, avatarFile: String) =
        categoryBookkeeping.recordAvatar(categoryPath, avatarFile)

}
