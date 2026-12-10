package com.mohammadjafari.sortview.data

/**
 * Ordered feed undo actions. A single-file send is a one-path entry; a range
 * send is one entry containing its paths in feed order, so one rail Undo action maps
 * to one transfer batch.
 *
 * The stack is pure JVM and thread-safe. Re-sending a path moves it to the
 * newest action without duplicating it in an older action. Removing a path
 * for Snackbar Undo removes its whole containing action because the transfer
 * undo coordinator restores a batch atomically.
 */
class FeedUndoStack {

    private val stack = ArrayDeque<List<String>>()

    /** Number of undo actions (single sends or grouped range sends). */
    val size: Int
        get() = synchronized(this) { stack.size }

    /** Record one send as a one-path action. */
    fun push(path: String) = push(listOf(path))

    /** Record a send batch as one action; duplicate paths are kept once. */
    fun push(paths: List<String>) {
        val batch = paths.distinct().toList()
        if (batch.isEmpty()) return
        synchronized(this) {
            val newPaths = batch.toHashSet()
            val retained = stack.mapNotNull { oldAction ->
                oldAction.filterNot { it in newPaths }.takeIf { it.isNotEmpty() }
            }
            stack.clear()
            stack.addAll(retained)
            stack.addLast(batch)
        }
    }

    /** Take the most recent action, or null when nothing was sent. */
    fun pop(): List<String>? = synchronized(this) { stack.removeLastOrNull() }

    /** Drop the whole containing action; true when [path] was present. */
    fun remove(path: String): Boolean = synchronized(this) {
        val retained = stack.filterNot { path in it }
        if (retained.size == stack.size) {
            false
        } else {
            stack.clear()
            stack.addAll(retained)
            true
        }
    }

    /** Forget all undo actions (used when the feed list is fully rebuilt). */
    fun clear() = synchronized(this) { stack.clear() }
}
