package com.mohammadjafari.sortview.data.undo

import java.util.LinkedHashSet

internal fun UndoJournalStore.requireRound(roundId: String): MutableJournalRound =
    rounds[roundId] ?: throw IllegalArgumentException("unknown or expired roundId: $roundId")

internal fun UndoJournalStore.ensureLoaded() {
    if (loaded) return
    val document = persistence.loadSnapshot()
    require(document.lastSequence >= 0L) { "undo journal snapshot sequence must be non-negative" }
    sequence = document.lastSequence
    document.rounds.forEach { round ->
        require(round.roundId !in usedRoundIds) { "duplicate roundId in undo journal snapshot" }
        val mutable = MutableJournalRound.from(round)
        rounds[round.roundId] = mutable
        usedRoundIds += round.roundId
    }
    sequence = persistence.replayLog(sequence, rounds, usedRoundIds)
    pruneRounds(checkedNow())
    loaded = true
}

internal fun UndoJournalStore.appendRecord(record: UndoJournalLogRecord) {
    sequence = persistence.appendRecord(record, sequence)
}

internal fun UndoJournalStore.compactIfNeeded() {
    if (persistence.compactIfNeeded(rounds, usedRoundIds, sequence)) {
        // The atomic snapshot includes the current in-memory COMMITTED state.
        pendingCommitBatcher.clear()
    }
}

internal fun UndoJournalStore.pruneRounds(now: Long) {
    val cutoff = (now - retentionMillis).coerceAtLeast(0L)
    val iterator = rounds.entries.iterator()
    while (iterator.hasNext()) {
        if (iterator.next().value.createdAt < cutoff) iterator.remove()
    }
    while (rounds.size > maxRounds) rounds.remove(rounds.keys.first())
    pendingCommitBatcher.retainCommitted(rounds)
}

internal fun UndoJournalStore.checkedNow(): Long = nowMillis().also {
    require(it >= 0L) { "clock must return a non-negative timestamp" }
}
