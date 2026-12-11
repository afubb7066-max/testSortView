package com.mohammadjafari.sortview.data.undo

import java.util.LinkedHashMap
import java.util.LinkedHashSet

/**
 * Collects in-memory COMMITTED transitions so a worker can persist them in one append per round.
 * Callers serialize access with the owning UndoJournalStore lock.
 */
internal class UndoJournalPendingCommitBatcher {
    private data class Key(val roundId: String, val entryId: String)
    private val pending = LinkedHashSet<Key>()

    val hasPending: Boolean get() = pending.isNotEmpty()

    fun add(roundId: String, entryId: String) {
        pending += Key(roundId, entryId)
    }

    fun remove(roundId: String, entryId: String) {
        pending -= Key(roundId, entryId)
    }

    fun removeRound(roundId: String) {
        pending.removeAll { it.roundId == roundId }
    }

    fun clear() = pending.clear()

    fun retainCommitted(rounds: LinkedHashMap<String, MutableJournalRound>) {
        pending.removeAll { key ->
            rounds[key.roundId]?.entries?.get(key.entryId)?.state != JournalEntryState.COMMITTED
        }
    }

    fun flush(
        rounds: LinkedHashMap<String, MutableJournalRound>,
        appendRecord: (UndoJournalLogRecord) -> Unit,
        compactIfNeeded: () -> Unit,
    ): List<Pair<String, JournalEntry>> {
        if (pending.isEmpty()) return emptyList()
        val flushed = mutableListOf<Pair<String, JournalEntry>>()
        for ((roundId, keys) in pending.toList().groupBy(Key::roundId)) {
            val round = rounds[roundId]
            if (round == null) {
                removeRound(roundId)
                continue
            }
            val entries = keys.mapNotNull { key ->
                round.entries[key.entryId]?.takeIf { it.state == JournalEntryState.COMMITTED }
            }
            val committedIds = entries.mapTo(HashSet(), JournalEntry::entryId)
            pending.removeAll { it.roundId == roundId && it.entryId !in committedIds }
            if (entries.isEmpty()) continue

            appendRecord(
                UndoJournalLogRecord(
                    sequence = 0L,
                    operation = UndoJournalStore.OP_ENTRY_UPDATED_BATCH,
                    roundId = roundId,
                    entries = entries.map { it.copy() },
                ),
            )
            pending.removeAll { it.roundId == roundId && it.entryId in committedIds }
            entries.forEach { flushed += roundId to it.copy() }
        }
        compactIfNeeded()
        return flushed
    }
}
