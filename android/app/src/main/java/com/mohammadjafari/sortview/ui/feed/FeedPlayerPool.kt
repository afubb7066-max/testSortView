package com.mohammadjafari.sortview.ui.feed

import com.mohammadjafari.sortview.core.model.SortFile

/** Small adapter boundary so pool ownership and cleanup can be tested on the JVM. */
internal interface FeedPlayerSlot<P : Any> {
    val player: P
    val hasFailed: Boolean get() = false
    fun prepare(file: SortFile)
    fun play()
    fun pause()
    fun clear()

    /** Stop playback, detach media and release the underlying player instance. */
    fun release()
}

/**
 * Owns at most two feed players: the settled page and its prepared successor.
 * The successor is promoted without preparing its media a second time. All
 * methods are expected to be called on the player application thread.
 */
internal class FeedPlayerPool<P : Any>(
    private val createSlot: () -> FeedPlayerSlot<P>,
) {
    private data class Entry<P : Any>(
        val slot: FeedPlayerSlot<P>,
        var path: String? = null,
    )

    private val entries = mutableListOf<Entry<P>>()
    private var active: Entry<P>? = null
    private var prefetched: Entry<P>? = null

    val activePlayer: P? get() = active?.slot?.player
    val activeHasFailed: Boolean get() = active?.slot?.hasFailed == true
    val activePath: String? get() = active?.path
    val prefetchedPath: String? get() = prefetched?.path
    val playerCount: Int get() = entries.size

    /** Activate [file], reusing the prepared successor whenever it matches. */
    fun activate(file: SortFile, autoplay: Boolean): P {
        val target = entries.firstOrNull { it.path == file.path } ?: reusableEntry()
        val alreadyActive = target === active && target.path == file.path

        if (active !== target) active?.let { runCatching { it.slot.pause() } }
        if (target.path != file.path) load(target, file)

        active = target
        if (prefetched === target) prefetched = null
        if (!alreadyActive) {
            if (autoplay) target.slot.play() else target.slot.pause()
        }
        return target.slot.player
    }

    /** Prepare the immediate next media page without starting playback. */
    fun preload(file: SortFile?): P? {
        if (file == null || file.path == active?.path) {
            clearNonActiveExcept(null)
            prefetched = null
            return null
        }

        val matching = entries.firstOrNull { it.path == file.path }
        if (matching != null) {
            if (matching === active) {
                clearNonActiveExcept(null)
                prefetched = null
                return null
            }
            clearNonActiveExcept(matching)
            runCatching { matching.slot.pause() }
            prefetched = matching
            return matching.slot.player
        }

        val target = prefetched?.takeIf { it !== active }
            ?: entries.firstOrNull { it !== active }
            ?: newEntry()
        clearNonActiveExcept(target)
        load(target, file)
        runCatching { target.slot.pause() }
        prefetched = target
        return target.slot.player
    }

    /**
     * Detach every slot that references [path] before a transfer is queued.
     * The caller's existing 200 ms send-settle window lets ExoPlayer finish
     * releasing its file descriptor before the transfer engine opens the path.
     */
    fun releasePath(path: String): Boolean {
        val matches = entries.filter { it.path == path }
        if (matches.isEmpty()) return false
        matches.forEach(::clearEntry)
        if (matches.any { it === prefetched }) prefetched = null
        return true
    }

    /** Clear the settled slot when the current page is not playable media. */
    fun clearActive(): P? {
        active?.let(::clearEntry)
        return active?.slot?.player
    }

    /** Pause both slots, e.g. while the Activity is paused. */
    fun pauseAll() {
        entries.forEach { runCatching { it.slot.pause() } }
    }

    /**
     * Release every player and forget all slots. Used by both ON_STOP and
     * composition disposal; safe to call repeatedly and players can be rebuilt.
     */
    fun releaseAll() {
        val oldEntries = entries.toList()
        entries.clear()
        active = null
        prefetched = null
        oldEntries.forEach { runCatching { it.slot.release() } }
    }

    /** Lifecycle hooks intentionally share the same idempotent cleanup. */
    fun onStop() = releaseAll()
    fun onDispose() = releaseAll()

    /** Apply player preferences to both the active and prefetched instances. */
    fun forEachPlayer(action: (P) -> Unit) {
        entries.forEach { action(it.slot.player) }
    }

    private fun reusableEntry(): Entry<P> =
        active?.takeIf { it.path == null }
            ?: prefetched?.takeIf { it !== active }
            ?: entries.firstOrNull { it !== active }
            ?: newEntry()

    private fun newEntry(): Entry<P> {
        check(entries.size < MAX_PLAYERS) { "Feed player pool exceeded its two-player limit" }
        return Entry(createSlot()).also(entries::add)
    }

    private fun load(entry: Entry<P>, file: SortFile) {
        clearEntry(entry)
        try {
            entry.slot.prepare(file)
            entry.path = file.path
        } catch (error: Throwable) {
            runCatching { entry.slot.clear() }
            entry.path = null
            throw error
        }
    }

    private fun clearNonActiveExcept(keep: Entry<P>?) {
        entries.filter { it !== active && it !== keep }.forEach(::clearEntry)
        if (prefetched !== keep) prefetched = null
    }

    private fun clearEntry(entry: Entry<P>) {
        if (entry.path == null) return
        runCatching { entry.slot.pause() }
        runCatching { entry.slot.clear() }
        entry.path = null
        if (prefetched === entry) prefetched = null
    }

    private companion object {
        const val MAX_PLAYERS = 2
    }
}
