package com.mohammadjafari.sortview.data

/**
 * Ordered feed undo actions. A single-file send is a one-path entry; a range
 * send is one entry containing its paths in feed order, so one rail Undo action maps
 * to one transfer batch.
 *
 * Actions retain a stable ID so a delayed Snackbar can undo the exact journal
 * round that produced it. Re-sending a path moves it to the newest action
 * without duplicating it in an older action.
 */
class FeedUndoStack {

    private data class Action(val id: String, val paths: List<String>)

    private val stack = ArrayDeque<Action>()
    private var nextGeneratedId = 0L

    /** Number of undo actions (single sends or grouped range sends). */
    val size: Int
        get() = synchronized(this) { stack.size }

    /** Record one send as a one-path action. */
    fun push(path: String): String = push(listOf(path))

    /** Record a send batch as one action; duplicate paths are kept once. */
    fun push(paths: List<String>): String = push(paths, actionId = null)

    /** Record a batch against a durable journal round, when one is available. */
    fun push(paths: List<String>, actionId: String?): String {
        val batch = paths.distinct().toList()
        if (batch.isEmpty()) return actionId.orEmpty()
        return synchronized(this) {
            val id = actionId?.takeIf(String::isNotBlank) ?: "feed-${++nextGeneratedId}"
            val newPaths = batch.toHashSet()
            val retained = stack.mapNotNull { oldAction ->
                val remaining = oldAction.paths.filterNot { it in newPaths }
                remaining.takeIf { it.isNotEmpty() }?.let { oldAction.copy(paths = it) }
            }
            stack.clear()
            stack.addAll(retained.filterNot { it.id == id })
            stack.addLast(Action(id, batch))
            id
        }
    }

    /** Take the most recent action, or null when nothing was sent. */
    fun pop(): List<String>? = synchronized(this) { stack.removeLastOrNull()?.paths }

    /** Drop the whole containing action; true when [path] was present. */
    fun remove(path: String): Boolean = synchronized(this) {
        val retained = stack.filterNot { path in it.paths }
        if (retained.size == stack.size) {
            false
        } else {
            stack.clear()
            stack.addAll(retained)
            true
        }
    }

    /** Drop the exact action linked to [actionId], without touching a later resend. */
    fun removeAction(actionId: String): Boolean = synchronized(this) {
        val retained = stack.filterNot { it.id == actionId }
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
