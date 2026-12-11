package com.mohammadjafari.sortview.data

import com.mohammadjafari.sortview.core.model.TransferJournalTicket

/** One completed file move, optionally linked to its durable journal entry. */
data class UndoMove(
    val sourcePath: String,
    val destinationPath: String,
    val journalTicket: TransferJournalTicket? = null,
) {
    val pair: Pair<String, String> get() = sourcePath to destinationPath
}

/** A grouped undo batch; one UI undo restores all of its successful file moves. */
data class UndoBatch(val moves: List<UndoMove>) {
    val pairs: List<Pair<String, String>> get() = moves.map(UndoMove::pair)

    init {
        require(moves.map(UndoMove::pair).distinct().size == moves.size) { "undo moves must be unique" }
    }
}

/**
 * Undo bookkeeping for the active process, backed by the durable transfer journal on startup.
 * The batch waits until the queue drained AND every expected file reported back; dropped files
 * never report. Completed batches retain their per-entry journal tickets so crash recovery and
 * pre-Undo validation can address the exact persisted operation.
 */
class UndoCoordinator {

    private val stack = ArrayDeque<UndoBatch>()
    private var pending: MutableList<UndoMove> = mutableListOf()
    private var batchOpen = false
    private var expected = 0
    private var done = 0
    private var busy = false

    val hasRounds: Boolean get() = stack.isNotEmpty()
    val isActive: Boolean get() = busy
    val hasOpenBatch: Boolean get() = batchOpen

    fun openBatchIfClosed() {
        if (!batchOpen) {
            batchOpen = true
            pending = mutableListOf()
            expected = 0
            done = 0
        }
    }

    fun expect(n: Int) {
        expected += n
    }

    /** Returns false for a duplicate pair or when no batch is open. */
    fun record(src: String, dst: String, ticket: TransferJournalTicket? = null): Boolean {
        if (!batchOpen) return false
        if (pending.any { it.sourcePath == src && it.destinationPath == dst }) return false
        pending.add(UndoMove(src, dst, ticket))
        done++
        return true
    }

    fun alreadyRecorded(src: String, dst: String): Boolean =
        batchOpen && pending.any { it.sourcePath == src && it.destinationPath == dst }

    fun reportBackWithoutPair() {
        if (batchOpen) done++
    }

    fun adjustDropped(dropped: Int) {
        expected = maxOf(0, expected - dropped)
    }

    fun sealIfQueueIdle(): Boolean {
        if (!batchOpen || done < expected) return false
        close()
        return true
    }

    private fun close() {
        batchOpen = false
        if (pending.isNotEmpty()) {
            stack.addLast(UndoBatch(pending.toList()))
            if (stack.size > MAX_ROUNDS) stack.removeFirst()
        }
        pending = mutableListOf()
    }

    fun setBusy(b: Boolean) {
        busy = b
    }

    /** Add recovered durable rounds oldest-first, without duplicating a round on re-attach. */
    fun restorePersistedRounds(rounds: List<UndoBatch>) {
        val knownTickets = stack.flatMap { it.moves }.mapNotNull { it.journalTicket }.toMutableSet()
        rounds.forEach { round ->
            val untracked = round.moves.filter { move ->
                val ticket = move.journalTicket
                ticket != null && ticket !in knownTickets
            }
            if (untracked.isNotEmpty()) {
                stack.addLast(UndoBatch(untracked))
                untracked.mapNotNullTo(knownTickets) { it.journalTicket }
                if (stack.size > MAX_ROUNDS) stack.removeFirst()
            }
        }
    }

    fun popBatch(): UndoBatch? = stack.removeLastOrNull()

    /** Pop the newest batch, or null when the stack is empty. */
    fun popRound(): List<Pair<String, String>>? = popBatch()?.pairs

    fun popBatchContaining(src: String): UndoBatch? {
        for (i in stack.indices.reversed()) {
            val round = stack[i]
            if (round.moves.any { it.sourcePath == src }) {
                stack.removeAt(i)
                return round
            }
        }
        return null
    }

    /**
     * Pop only moves from the exact durable round identified by a Snackbar. If the in-memory
     * bucket also contains other rounds or sources, leave those moves in place for their own Undo.
     */
    fun popBatchForJournalRound(
        roundId: String,
        sourcePaths: Set<String>? = null,
    ): UndoBatch? {
        if (roundId.isBlank() || sourcePaths?.isEmpty() == true) return null
        for (i in stack.indices.reversed()) {
            val bucket = stack[i]
            val selected = bucket.moves.filter { move ->
                move.journalTicket?.roundId == roundId &&
                    (sourcePaths == null || move.sourcePath in sourcePaths)
            }
            if (selected.isEmpty()) continue
            val selectedSet = selected.toHashSet()
            val remaining = bucket.moves.filterNot { it in selectedSet }
            if (remaining.isEmpty()) {
                stack.removeAt(i)
            } else {
                stack[i] = UndoBatch(remaining)
            }
            return UndoBatch(selected)
        }
        return null
    }

    /** Pop the newest round that moved [src], preserving the feed's exact-send contract. */
    fun popRoundContaining(src: String): List<Pair<String, String>>? = popBatchContaining(src)?.pairs

    /** Requeue only moves whose destination still exists, preserving journal identity. */
    fun requeueRetry(retry: UndoBatch) {
        if (retry.moves.isEmpty()) return
        stack.addLast(retry)
        if (stack.size > MAX_ROUNDS) stack.removeFirst()
    }

    /** Backward-compatible helper for non-journal callers and existing tests. */
    fun requeueRetry(retry: List<Pair<String, String>>) {
        if (retry.isEmpty()) return
        stack.addLast(UndoBatch(retry.map { (src, dst) -> UndoMove(src, dst) }))
        if (stack.size > MAX_ROUNDS) stack.removeFirst()
    }

    companion object {
        /** Last in-memory rounds; journal retention is independently bounded to 20 rounds. */
        const val MAX_ROUNDS = 50
    }
}
