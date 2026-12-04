package com.mohammadjafari.sortview.ui.controller

import com.mohammadjafari.sortview.core.model.MsgKey
import com.mohammadjafari.sortview.core.model.SortConstants
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.model.statusOf
import com.mohammadjafari.sortview.data.Category
import com.mohammadjafari.sortview.data.FeedPrefs
import com.mohammadjafari.sortview.data.FeedUndoStack
import com.mohammadjafari.sortview.core.model.normalizeCategories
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
 * v1.5.3 refactor part 5: the feed domain + the android_prefs.json owner
 * extracted from SortViewModel (structure-only move —
 * docs/REFACTOR_PLAN.md).
 *
 * Owns [FeedPrefs] exclusively (quick dock pins, swipe targets, sound /
 * autoplay / loop, type filter, language override, avatars mapping) and
 * the feed send surface: the 200 ms settle send ([sendPathToCategory]),
 * its Gmail-style cancel, the Snackbar/rail undo pair
 * ([undoFeedSend] / [undoFeedLast]) and the send-sheet quick category
 * creation. Enqueue and the undo rounds arrive through [UndoController];
 * config writes through [ConfigPort]. The category-removal cleanup and
 * the avatar bookkeeping live here too — android_prefs.json is
 * single-owner (contract #1: the desktop normalize would erase these
 * keys from config.json).
 */
class FeedController(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<SortUiState>,
    private val loadPrefs: () -> FeedPrefs,
    private val savePrefs: (FeedPrefs) -> Unit,
    private val config: ConfigPort,
    private val undo: UndoController,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) {

    private val _feedPrefs = MutableStateFlow(loadPrefs())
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

    private fun saveFeedPrefs(p: FeedPrefs) {
        _feedPrefs.value = p
        scope.launch(Dispatchers.IO) { persistPrefs(p) }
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

    /** v1.3.0: show / hide the bottom quick-shortcut bar. */
    fun setShowQuickDock(on: Boolean) =
        saveFeedPrefs(_feedPrefs.value.copy(showQuickDock = on))

    /** v1.3.0: the one-time swipe guide has been acknowledged. */
    fun setSwipeGuideSeen() = saveFeedPrefs(_feedPrefs.value.copy(swipeGuideSeen = true))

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
    private fun bumpCategoryUsage(categoryPath: String) {
        val p = _feedPrefs.value
        val key = p.categoryUsage.keys.firstOrNull {
            Paths.samePath(File(it), File(categoryPath))
        } ?: categoryPath
        saveFeedPrefs(p.copy(categoryUsage = p.categoryUsage + (key to ((p.categoryUsage[key] ?: 0) + 1))))
    }

    // ---------------- feed sends (v1.1.0) ----------------

    /**
     * Feed-mode single-file send (v1.1.0). The FeedScreen releases the
     * shared player BEFORE calling this — the 200 ms settle matches
     * moveSelectedToCategory (player stop/release is asynchronous; a
     * locked file would fail the move) — then the standard enqueue runs:
     * FGS start, same-folder skip, and the undo batch + expect with the
     * v1.0.3 ordering (batch opens before the first enqueue).
     *
     * v1.2.0: the pre-enqueue job is REGISTERED in [pendingSends] so the
     * Snackbar Undo can cancel it instantly (Gmail-style) instead of
     * racing the 200 ms window with [undoFeedSend].
     */
    fun sendPathToCategory(path: String, categoryPath: String) {
        val f = File(path)
        if (!f.isFile) return
        val dst = categoryPath.trim()
        if (dst.isEmpty()) return
        state.update { it.copy(status = statusOf(MsgKey.MSG_PREPARING_TRANSFER)) }
        val job = scope.launch {
            kotlinx.coroutines.delay(SortConstants.SEND_SETTLE_MS)
            pendingSends.remove(path)
            undo.doEnqueue(listOf(path), dst)
            // v1.3.0: record the send for the rail Undo (the stack behind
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
    }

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
     * Snackbar Undo and the rail Undo share it, so restoring a file one
     * way must make the other way forget it (no double restore).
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
     * v1.3.0: the rail Undo — restores the MOST RECENTLY SENT file from
     * the feed, whatever is on screen right now (the v1.2.0 button keyed
     * on the visible file, which after the auto-advance is never the sent
     * one, so it could never find its undo round).
     *
     * Returns the restored path — or null when nothing was sent — so the
     * FeedScreen can scroll the pager back to the file once the rescan
     * re-adds it to the feed list.
     */
    fun undoFeedLast(): String? {
        val path = feedUndoStack.pop()
        if (path == null) {
            state.update { it.copy(status = statusOf(MsgKey.MSG_NOTHING_TO_UNDO)) }
            return null
        }
        state.update { it.copy(feedUndoDepth = feedUndoStack.size) }
        undoFeedSend(path)
        return path
    }

    /**
     * v1.2.0: create a category right from the feed's send sheet — the
     * name field + a default parent folder, so the user never has to
     * leave the Reels surface to add a destination. The folder itself is
     * created on the first transfer (reserveDestination mkdirs).
     *
     * v1.3.0 fixes (device-review bugs):
     *  - the name is sanitized through [Paths.safeFilenameStem] — "/",
     *    ".." and friends can no longer smuggle a path into the config;
     *  - the default parent is a SIBLING of the source folder (its
     *    parent), NOT a child of it: with "include subfolders" on, every
     *    file sent to a child category was part of the source scan and
     *    re-appeared in the feed on the next rescan / undo.
     */
    fun quickAddCategory(name: String, parentDir: String): Boolean {
        val n = Paths.safeFilenameStem(name.trim())
        if (n.isEmpty()) return false
        val source = parentDir.trim()
        if (source.isEmpty() || !File(source).isAbsolute) return false
        val parent = File(source).parentFile ?: File(source)
        val dir = File(parent, n)
        val st = state.value
        val exists = st.categories.any {
            Paths.samePath(File(it.path), dir) || it.name.equals(n, ignoreCase = true)
        }
        if (exists) return false
        state.update {
            it.copy(
                categories = normalizeCategories(it.categories + Category(n, dir.path)),
                status = statusOf(MsgKey.MSG_CATEGORY_ADDED),
            )
        }
        config.saveConfig()
        return true
    }

    // ---------------- android_prefs.json bookkeeping for categories ----------------

    /**
     * v1.3.0: clean up every android-prefs reference to a removed
     * category — its avatar file, its quick-dock pin and its swipe
     * targets — so nothing dangles after a removal. Called by
     * CategoryController.removeCategory via the forgetCategory lambda.
     */
    fun forgetCategoryIfPresent(path: String) {
        val p = _feedPrefs.value
        val avFile = p.categoryAvatars.entries
            .firstOrNull { Paths.samePath(File(it.key), File(path)) }
            ?.value
        val np = p.copy(
            quickCategories = p.quickCategories.filterNot {
                Paths.samePath(File(it), File(path))
            },
            swipeLeftPath = p.swipeLeftPath?.takeUnless { Paths.samePath(File(it), File(path)) },
            swipeRightPath = p.swipeRightPath?.takeUnless { Paths.samePath(File(it), File(path)) },
            categoryAvatars = p.categoryAvatars.filterNot {
                Paths.samePath(File(it.key), File(path))
            },
        )
        saveFeedPrefs(np)
        if (avFile != null) {
            scope.launch(Dispatchers.IO) {
                try {
                    File(avFile).delete()
                } catch (_: Exception) {
                }
            }
        }
    }

    /** v1.3.0: drop a category's picture (back to the colour letter circle). */
    fun clearCategoryAvatar(categoryPath: String) {
        val p = _feedPrefs.value
        val file = p.categoryAvatars[categoryPath] ?: return
        saveFeedPrefs(p.copy(categoryAvatars = p.categoryAvatars - categoryPath))
        scope.launch(Dispatchers.IO) {
            try {
                File(file).delete()
            } catch (_: Exception) {
            }
        }
    }

    /**
     * v1.5.3 refactor part 4→5: the avatar bookkeeping that used to sit in
     * the facade — deletes the previous picture file and records the new
     * one in FeedPrefs.categoryAvatars (android_prefs.json — NEVER
     * config.json, contract #1). Called by CategoryController's avatar
     * pipeline via the onAvatarSaved lambda.
     */
    fun recordCategoryAvatar(categoryPath: String, avatarFile: String) {
        val old = _feedPrefs.value.categoryAvatars[categoryPath]
        if (old != null && old != avatarFile) {
            try {
                File(old).delete()
            } catch (_: Exception) {
            }
        }
        saveFeedPrefs(
            _feedPrefs.value.copy(
                categoryAvatars = _feedPrefs.value.categoryAvatars +
                    (categoryPath to avatarFile),
            ),
        )
    }
}
