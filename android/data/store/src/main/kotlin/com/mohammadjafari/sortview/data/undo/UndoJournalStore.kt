package com.mohammadjafari.sortview.data.undo

import java.io.File
import java.util.HashSet
import java.util.LinkedHashMap
import java.util.LinkedHashSet
import java.util.UUID
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Durable transfer journal backed by an append-only log and periodic atomic snapshots.
 * Each entry update touches one in-memory map slot; full rounds are materialized only for
 * read snapshots and compaction. Synchronous file IO must be called from a worker thread.
 */
class UndoJournalStore(
    filesDir: File,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val maxRounds: Int = MAX_ROUNDS,
    private val retentionMillis: Long = RETENTION_MILLIS,
    private val compactionRecordLimit: Int = COMPACTION_RECORD_LIMIT,
    private val compactionByteLimit: Long = COMPACTION_BYTE_LIMIT,
) {
    private val lock = ReentrantLock()
    private val persistence = UndoJournalPersistence(filesDir, compactionRecordLimit, compactionByteLimit)
    private val rounds = LinkedHashMap<String, MutableJournalRound>()
    private val usedRoundIds = HashSet<String>()
    private var loaded = false
    private var sequence = 0L

    init {
        require(maxRounds > 0) { "maxRounds must be positive" }
        require(retentionMillis > 0L) { "retentionMillis must be positive" }
        require(compactionRecordLimit > 0) { "compactionRecordLimit must be positive" }
        require(compactionByteLimit > 0L) { "compactionByteLimit must be positive" }
    }

    /** Current rounds, oldest first; expired rounds are hidden immediately. */
    fun snapshot(): List<JournalRound> = lock.withLock {
        ensureLoaded()
        pruneRounds(checkedNow())
        rounds.values.map(MutableJournalRound::snapshot)
    }

    fun findRound(roundId: String): JournalRound? = lock.withLock {
        ensureLoaded()
        pruneRounds(checkedNow())
        rounds[roundId]?.snapshot()
    }

    /** Read one entry without materializing/copying its entire transfer round. */
    fun findEntry(roundId: String, entryId: String): JournalEntry? = lock.withLock {
        ensureLoaded()
        pruneRounds(checkedNow())
        rounds[roundId]?.entries?.get(entryId)?.copy()
    }

    /** Open a round before enqueueing any file operation. */
    fun beginRound(
        roundId: String = UUID.randomUUID().toString(),
        createdDirs: List<String> = emptyList(),
    ): JournalRound = lock.withLock {
        ensureLoaded()
        val now = checkedNow()
        pruneRounds(now)
        require(roundId !in usedRoundIds) { "roundId already exists: $roundId" }
        require(createdDirs.none(String::isBlank)) { "createdDirs must not contain blank paths" }
        require(createdDirs.distinct().size == createdDirs.size) { "createdDirs must be unique" }
        appendRecord(
            UndoJournalLogRecord(
                sequence = 0L,
                operation = OP_ROUND_CREATED,
                roundId = roundId,
                createdAt = now,
                createdDirs = createdDirs,
            ),
        )
        val round = MutableJournalRound(roundId, now, LinkedHashSet(createdDirs))
        rounds[roundId] = round
        usedRoundIds += roundId
        pruneRounds(now)
        compactIfNeeded()
        round.snapshot()
    }

    /** Add all PREPARED entries for one enqueue batch with one append and fsync. */
    fun recordPreparedBatch(roundId: String, entries: List<JournalEntry>): Unit = lock.withLock {
        require(entries.isNotEmpty()) { "prepared batch must not be empty" }
        require(entries.all { it.state == JournalEntryState.PREPARED }) {
            "new journal entries must start at PREPARED"
        }
        require(entries.map { it.entryId }.distinct().size == entries.size) {
            "entryId values must be unique in a prepared batch"
        }
        ensureLoaded()
        val now = checkedNow()
        pruneRounds(now)
        val current = rounds[roundId]
        if (current == null) {
            require(roundId !in usedRoundIds) { "roundId already exists: $roundId" }
        } else {
            require(entries.none { it.entryId in current.entries }) {
                "entryId already exists in round $roundId"
            }
        }
        appendRecord(
            UndoJournalLogRecord(
                sequence = 0L,
                operation = OP_PREPARED_BATCH,
                roundId = roundId,
                createdAt = if (current == null) now else null,
                entries = entries.map { it.copy() },
            ),
        )
        val round = current ?: MutableJournalRound(roundId, now).also {
            rounds[roundId] = it
            usedRoundIds += roundId
        }
        entries.forEach { round.entries[it.entryId] = it.copy() }
        pruneRounds(now)
        compactIfNeeded()
    }

    /** Persist a single PREPARED entry; batch callers should use [recordPreparedBatch]. */
    fun recordPrepared(roundId: String, entry: JournalEntry): JournalRound {
        recordPreparedBatch(roundId, listOf(entry))
        return requireNotNull(findRound(roundId)) { "prepared round was pruned: $roundId" }
    }

    /** Update path/mode/fingerprints while PREPARED and durably append the changed entry. */
    fun updatePreparedEntry(
        roundId: String,
        entryId: String,
        transferMode: JournalTransferMode? = null,
        destinationPath: String? = null,
        sourceFingerprint: JournalFileFingerprint? = null,
        destinationFingerprint: JournalFileFingerprint? = null,
        recoveryMarkerPath: String? = null,
    ): JournalEntry = updatePreparedEntryInternal(
        roundId,
        entryId,
        transferMode,
        destinationPath,
        sourceFingerprint,
        destinationFingerprint,
        recoveryMarkerPath,
        durable = true,
    )

    /** Update a non-destructive in-flight detail without forcing a journal write. */
    fun updatePreparedEntryInMemory(
        roundId: String,
        entryId: String,
        transferMode: JournalTransferMode? = null,
        destinationPath: String? = null,
        sourceFingerprint: JournalFileFingerprint? = null,
        destinationFingerprint: JournalFileFingerprint? = null,
        recoveryMarkerPath: String? = null,
    ): JournalEntry = updatePreparedEntryInternal(
        roundId,
        entryId,
        transferMode,
        destinationPath,
        sourceFingerprint,
        destinationFingerprint,
        recoveryMarkerPath,
        durable = false,
    )

    private fun updatePreparedEntryInternal(
        roundId: String,
        entryId: String,
        transferMode: JournalTransferMode?,
        destinationPath: String?,
        sourceFingerprint: JournalFileFingerprint?,
        destinationFingerprint: JournalFileFingerprint?,
        recoveryMarkerPath: String?,
        durable: Boolean,
    ): JournalEntry = updateEntry(roundId, entryId, durable) { current ->
        require(current.state == JournalEntryState.PREPARED) { "only PREPARED entries can be updated" }
        require(
            transferMode == null || current.transferMode == transferMode ||
                current.transferMode == JournalTransferMode.UNDECIDED ||
                (current.transferMode == JournalTransferMode.RENAME && transferMode == JournalTransferMode.COPY),
        ) { "transfer mode can only be selected or changed to COPY while PREPARED" }
        require(destinationPath == null || destinationPath.isNotBlank()) { "destinationPath must not be blank" }
        require(recoveryMarkerPath == null || recoveryMarkerPath.isNotBlank()) {
            "recoveryMarkerPath must not be blank"
        }
        current.copy(
            transferMode = transferMode ?: current.transferMode,
            destinationPath = destinationPath ?: current.destinationPath,
            sourceFingerprint = sourceFingerprint ?: current.sourceFingerprint,
            destinationFingerprint = destinationFingerprint ?: current.destinationFingerprint,
            recoveryMarkerPath = recoveryMarkerPath ?: current.recoveryMarkerPath,
        )
    }

    /** Persist a state transition as a single-entry log record. */
    fun transitionEntry(
        roundId: String,
        entryId: String,
        nextState: JournalEntryState,
        destinationFingerprint: JournalFileFingerprint? = null,
        failureReason: String? = null,
    ): JournalEntry = transitionEntryInternal(
        roundId, entryId, nextState, destinationFingerprint, failureReason, durable = true,
    )

    /** Update non-destructive progress in memory; the next durable checkpoint captures it. */
    fun transitionEntryInMemory(
        roundId: String,
        entryId: String,
        nextState: JournalEntryState,
        destinationFingerprint: JournalFileFingerprint? = null,
        failureReason: String? = null,
    ): JournalEntry = transitionEntryInternal(
        roundId, entryId, nextState, destinationFingerprint, failureReason, durable = false,
    )

    private fun transitionEntryInternal(
        roundId: String,
        entryId: String,
        nextState: JournalEntryState,
        destinationFingerprint: JournalFileFingerprint?,
        failureReason: String?,
        durable: Boolean,
    ): JournalEntry = updateEntry(roundId, entryId, durable) { current ->
        current.transitionTo(nextState, destinationFingerprint, failureReason)
    }

    /** Record a directory created by this round; duplicate recording is harmless. */
    fun recordCreatedDir(roundId: String, path: String): JournalRound = lock.withLock {
        require(path.isNotBlank()) { "created directory path must not be blank" }
        ensureLoaded()
        pruneRounds(checkedNow())
        val round = requireRound(roundId)
        if (path in round.createdDirs) return@withLock round.snapshot()
        appendRecord(
            UndoJournalLogRecord(
                sequence = 0L,
                operation = OP_CREATED_DIR_ADDED,
                roundId = roundId,
                path = path,
            ),
        )
        round.createdDirs += path
        compactIfNeeded()
        round.snapshot()
    }

    /** Remove a completed/abandoned round explicitly; age/cap pruning is automatic. */
    fun removeRound(roundId: String): Boolean = lock.withLock {
        ensureLoaded()
        pruneRounds(checkedNow())
        if (rounds[roundId] == null) return@withLock false
        appendRecord(
            UndoJournalLogRecord(
                sequence = 0L,
                operation = OP_ROUND_REMOVED,
                roundId = roundId,
            ),
        )
        rounds.remove(roundId)
        compactIfNeeded()
        true
    }

    /** Durably record the exact restore target before an Undo mutates files. */
    fun prepareUndo(roundId: String, entryId: String, undoDestinationPath: String): JournalEntry {
        require(undoDestinationPath.isNotBlank()) { "undoDestinationPath must not be blank" }
        return updateEntry(roundId, entryId, durable = true) { current ->
            when (current.state) {
                JournalEntryState.COMMITTED -> current.transitionTo(
                    JournalEntryState.UNDOING,
                    undoDestinationPath = undoDestinationPath,
                )
                JournalEntryState.UNDOING -> {
                    require(current.undoDestinationPath == undoDestinationPath) {
                        "Undo target cannot change while recovery is pending"
                    }
                    current
                }
                else -> throw IllegalArgumentException("only COMMITTED entries can be undone")
            }
        }
    }

    /** Complete or abandon an Undo only after the caller has inspected the filesystem. */
    fun completeUndo(roundId: String, entryId: String): JournalEntry =
        transitionEntry(roundId, entryId, JournalEntryState.UNDONE)

    fun revertUndo(roundId: String, entryId: String): JournalEntry =
        transitionEntry(roundId, entryId, JournalEntryState.COMMITTED)

    private fun updateEntry(
        roundId: String,
        entryId: String,
        durable: Boolean,
        transform: (JournalEntry) -> JournalEntry,
    ): JournalEntry = lock.withLock {
        ensureLoaded()
        pruneRounds(checkedNow())
        val round = requireRound(roundId)
        val current = round.entries[entryId]
            ?: throw IllegalArgumentException("unknown entryId in round $roundId: $entryId")
        val updated = transform(current)
        if (updated != current) {
            if (durable) {
                appendRecord(
                    UndoJournalLogRecord(
                        sequence = 0L,
                        operation = OP_ENTRY_UPDATED,
                        roundId = roundId,
                        entry = updated.copy(),
                    ),
                )
            }
            round.entries[entryId] = updated
            if (durable) compactIfNeeded()
        }
        updated.copy()
    }

    private fun requireRound(roundId: String): MutableJournalRound =
        rounds[roundId] ?: throw IllegalArgumentException("unknown or expired roundId: $roundId")

    private fun ensureLoaded() {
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

    private fun appendRecord(record: UndoJournalLogRecord) {
        sequence = persistence.appendRecord(record, sequence)
    }

    private fun compactIfNeeded() = persistence.compactIfNeeded(rounds, usedRoundIds, sequence)

    private fun pruneRounds(now: Long) {
        val cutoff = (now - retentionMillis).coerceAtLeast(0L)
        val iterator = rounds.entries.iterator()
        while (iterator.hasNext()) {
            if (iterator.next().value.createdAt < cutoff) iterator.remove()
        }
        while (rounds.size > maxRounds) rounds.remove(rounds.keys.first())
    }

    private fun checkedNow(): Long = nowMillis().also {
        require(it >= 0L) { "clock must return a non-negative timestamp" }
    }

    internal fun ioStats(): UndoJournalIoStats = lock.withLock { persistence.ioStats() }

    companion object {
        const val JOURNAL_FILE_NAME = "undo_journal.json"
        const val LOG_FILE_NAME = "undo_journal.jsonl"
        const val MAX_ROUNDS = 20
        const val RETENTION_MILLIS = 7L * 24 * 60 * 60 * 1000
        const val COMPACTION_RECORD_LIMIT = 4_096
        const val COMPACTION_BYTE_LIMIT = 8L * 1024 * 1024
        internal const val OP_ROUND_CREATED = "round-created"
        internal const val OP_PREPARED_BATCH = "prepared-batch"
        internal const val OP_ENTRY_UPDATED = "entry-updated"
        internal const val OP_CREATED_DIR_ADDED = "created-dir-added"
        internal const val OP_ROUND_REMOVED = "round-removed"
    }
}
