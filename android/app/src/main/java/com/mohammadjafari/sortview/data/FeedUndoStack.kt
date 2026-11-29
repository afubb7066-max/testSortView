package com.mohammadjafari.sortview.data

/**
 * v1.3.0: the feed's "sent files" stack behind the rail Undo button.
 *
 * The v1.2.0 rail Undo was wired to the file CURRENTLY on screen — but
 * after every send the pager auto-advances, so the visible file was never
 * the sent one and `undo.popRoundContaining(currentFile.path)` found
 * nothing forever ("nothing to undo" on every press). The fix is a tiny
 * ordered stack of the paths actually sent from the feed (newest last):
 *
 *  - [push] on every feed send (a re-send of the same path moves it to
 *    the top instead of duplicating it);
 *  - [pop] for the rail Undo (restore the MOST RECENTLY SENT file);
 *  - [remove] for the Snackbar Undo of one specific file, so the rail
 *    button can never restore the same file twice.
 *
 * Kept as a pure, thread-safe class (no Android imports) so the ordering
 * contract is unit-testable on the JVM alongside UndoCoordinator.
 */
class FeedUndoStack {

    private val stack = ArrayDeque<String>()

    /** Number of files that can still be restored, newest first. */
    val size: Int
        get() = synchronized(this) { stack.size }

    /** Record a send; a duplicate path moves to the top (newest). */
    fun push(path: String) {
        synchronized(this) {
            stack.remove(path)
            stack.addLast(path)
        }
    }

    /** Take the most recently sent path, or null when nothing was sent. */
    fun pop(): String? = synchronized(this) { stack.removeLastOrNull() }

    /** Drop one specific path (Snackbar Undo); true when it was present. */
    fun remove(path: String): Boolean = synchronized(this) { stack.remove(path) }

    /** Forget everything (used when the feed list is fully rebuilt). */
    fun clear() = synchronized(this) { stack.clear() }
}
