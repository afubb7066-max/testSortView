package com.mohammadjafari.sortview.data.undo

import com.mohammadjafari.sortview.data.store.AtomicJsonStore
import java.io.File
import java.util.UUID
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.serialization.Serializable

@Serializable
private data class UndoJournalDocument(
    val rounds: List<JournalRound> = emptyList(),
)

/**
 * Synchronous, atomic persistence for crash-recovery transfer rounds.
 * Every mutation is write-through: callers must invoke this store on IO,
 * and a successful return means the journal bytes have been fsync/renamed.
 */
class UndoJournalStore(
    filesDir: File,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val maxRounds: Int = MAX_ROUNDS,
    private val retentionMillis: Long = RETENTION_MILLIS,
) {
    private val lock = ReentrantLock()
    private val store = AtomicJsonStore(
        file = File(filesDir, JOURNAL_FILE_NAME),
        serializer = UndoJournalDocument.serializer(),
        defaultFactory = { UndoJournalDocument() },
        currentSchemaVersion = JOURNAL_SCHEMA_VERSION,
    )

    init {
        require(maxRounds > 0) { "maxRounds must be positive" }
        require(retentionMillis > 0L) { "retentionMillis must be positive" }
    }

    /** Current rounds, oldest first; expires entries outside the retention window. */
    fun snapshot(): List<JournalRound> = mutateRounds { it }

    fun findRound(roundId: String): JournalRound? =
        snapshot().firstOrNull { it.roundId == roundId }

    /** Open a write-ahead round before enqueuing any file operation. */
    fun beginRound(
        roundId: String = UUID.randomUUID().toString(),
        createdDirs: List<String> = emptyList(),
    ): JournalRound {
        val rounds = mutateRoundsAtNow { now, current ->
            require(current.none { it.roundId == roundId }) { "roundId already exists: $roundId" }
            current + JournalRound(
                roundId = roundId,
                createdAt = now,
                createdDirs = createdDirs.toList(),
            )
        }
        return rounds.first { it.roundId == roundId }
    }

    /** Persist a PREPARED entry, creating its round on the first worker checkpoint. */
    fun recordPrepared(roundId: String, entry: JournalEntry): JournalRound {
        require(entry.state == JournalEntryState.PREPARED) { "new journal entries must start at PREPARED" }
        val rounds = mutateRoundsAtNow { now, current ->
            val index = current.indexOfFirst { it.roundId == roundId }
            if (index < 0) {
                current + JournalRound(roundId = roundId, createdAt = now, entries = listOf(entry))
            } else {
                val round = current[index]
                require(round.entries.none { it.entryId == entry.entryId }) {
                    "entryId already exists in round $roundId: ${entry.entryId}"
                }
                current.toMutableList().apply {
                    set(index, round.copy(entries = round.entries + entry))
                }
            }
        }
        return rounds.first { it.roundId == roundId }
    }

    /** Update path/mode/fingerprints only while the entry is still PREPARED. */
    fun updatePreparedEntry(
        roundId: String,
        entryId: String,
        transferMode: JournalTransferMode? = null,
        destinationPath: String? = null,
        sourceFingerprint: JournalFileFingerprint? = null,
        destinationFingerprint: JournalFileFingerprint? = null,
    ): JournalEntry = updateRound(roundId) { round ->
        val index = round.entries.indexOfFirst { it.entryId == entryId }
        require(index >= 0) { "unknown entryId in round $roundId: $entryId" }
        val current = round.entries[index]
        require(current.state == JournalEntryState.PREPARED) { "only PREPARED entries can be updated" }
        require(
            transferMode == null || current.transferMode == transferMode ||
                (current.transferMode == JournalTransferMode.UNDECIDED && current.state == JournalEntryState.PREPARED) ||
                (current.transferMode == JournalTransferMode.RENAME && transferMode == JournalTransferMode.COPY &&
                    current.state == JournalEntryState.PREPARED),
        ) { "transfer mode can only be selected or changed to COPY while PREPARED" }
        require(destinationPath == null || destinationPath.isNotBlank()) { "destinationPath must not be blank" }
        val updated = current.copy(
            transferMode = transferMode ?: current.transferMode,
            destinationPath = destinationPath ?: current.destinationPath,
            sourceFingerprint = sourceFingerprint ?: current.sourceFingerprint,
            destinationFingerprint = destinationFingerprint ?: current.destinationFingerprint,
        )
        round.copy(entries = round.entries.toMutableList().apply { set(index, updated) })
    }.entries.first { it.entryId == entryId }

    /** Persist each state transition independently and reject illegal paths. */
    fun transitionEntry(
        roundId: String,
        entryId: String,
        nextState: JournalEntryState,
        destinationFingerprint: JournalFileFingerprint? = null,
        failureReason: String? = null,
    ): JournalEntry = updateRound(roundId) { round ->
        val index = round.entries.indexOfFirst { it.entryId == entryId }
        require(index >= 0) { "unknown entryId in round $roundId: $entryId" }
        val updatedEntry = round.entries[index].transitionTo(
            nextState = nextState,
            destinationFingerprint = destinationFingerprint,
            failureReason = failureReason,
        )
        round.copy(
            entries = round.entries.toMutableList().apply { set(index, updatedEntry) },
        )
    }.entries.first { it.entryId == entryId }

    /** Record a directory created by this round; duplicate recording is harmless. */
    fun recordCreatedDir(roundId: String, path: String): JournalRound {
        require(path.isNotBlank()) { "created directory path must not be blank" }
        return updateRound(roundId) { round ->
            if (path in round.createdDirs) round else round.copy(createdDirs = round.createdDirs + path)
        }
    }

    /** Remove a completed/abandoned round explicitly; age/cap pruning is automatic. */
    fun removeRound(roundId: String): Boolean {
        var removed = false
        mutateRounds { rounds ->
            val next = rounds.filterNot { it.roundId == roundId }
            removed = next.size != rounds.size
            next
        }
        return removed
    }

    private fun updateRound(roundId: String, transform: (JournalRound) -> JournalRound): JournalRound {
        val rounds = mutateRounds { current ->
            val index = current.indexOfFirst { it.roundId == roundId }
            require(index >= 0) { "unknown or expired roundId: $roundId" }
            val original = current[index]
            val updated = transform(original)
            require(updated.roundId == original.roundId && updated.createdAt == original.createdAt) {
                "round identity and creation time are immutable"
            }
            current.toMutableList().apply { set(index, updated) }
        }
        return rounds.first { it.roundId == roundId }
    }

    private fun mutateRounds(transform: (List<JournalRound>) -> List<JournalRound>): List<JournalRound> =
        mutateRoundsAtNow { _, rounds -> transform(rounds) }

    private fun mutateRoundsAtNow(
        transform: (now: Long, rounds: List<JournalRound>) -> List<JournalRound>,
    ): List<JournalRound> = lock.withLock {
        val now = checkedNow()
        val document = store.load()
        val retained = retain(document.rounds, now)
        val updated = retain(transform(now, retained), now)
        if (updated != document.rounds) {
            store.updateAndFlush { it.copy(rounds = updated) }
        }
        updated.map(::detachedCopy)
    }

    private fun retain(rounds: List<JournalRound>, now: Long): List<JournalRound> {
        val cutoff = (now - retentionMillis).coerceAtLeast(0L)
        return rounds.filter { it.createdAt >= cutoff }.takeLast(maxRounds)
    }

    private fun checkedNow(): Long = nowMillis().also {
        require(it >= 0L) { "clock must return a non-negative timestamp" }
    }

    private fun detachedCopy(round: JournalRound): JournalRound = round.copy(
        createdDirs = round.createdDirs.toList(),
        entries = round.entries.map { it.copy() },
    )

    companion object {
        const val JOURNAL_FILE_NAME = "undo_journal.json"
        const val MAX_ROUNDS = 20
        const val RETENTION_MILLIS = 7L * 24 * 60 * 60 * 1000
        private const val JOURNAL_SCHEMA_VERSION = 1
    }
}
