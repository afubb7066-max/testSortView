package com.mohammadjafari.sortview.data.undo

import com.mohammadjafari.sortview.data.store.AtomicJsonStore
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.util.LinkedHashMap
import java.util.LinkedHashSet
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
internal data class UndoJournalDocument(
    val rounds: List<JournalRound> = emptyList(),
    val lastSequence: Long = 0L,
)

@Serializable
internal data class UndoJournalLogRecord(
    val sequence: Long,
    val operation: String,
    val roundId: String,
    val createdAt: Long? = null,
    val createdDirs: List<String> = emptyList(),
    val entries: List<JournalEntry> = emptyList(),
    val entry: JournalEntry? = null,
    val path: String? = null,
)

internal class MutableJournalRound(
    val roundId: String,
    val createdAt: Long,
    val createdDirs: LinkedHashSet<String> = linkedSetOf(),
    val entries: LinkedHashMap<String, JournalEntry> = linkedMapOf(),
) {
    fun snapshot(): JournalRound = JournalRound(
        roundId = roundId,
        createdAt = createdAt,
        createdDirs = createdDirs.toList(),
        entries = entries.values.map { it.copy() },
    )

    companion object {
        fun from(round: JournalRound) = MutableJournalRound(
            roundId = round.roundId,
            createdAt = round.createdAt,
            createdDirs = LinkedHashSet(round.createdDirs),
            entries = LinkedHashMap<String, JournalEntry>().apply {
                round.entries.forEach { put(it.entryId, it.copy()) }
            },
        )
    }
}

/** Append/snapshot byte counters used by the bounded JVM performance regression test. */
internal data class UndoJournalIoStats(
    val appendWrites: Long,
    val appendBytes: Long,
    val snapshotWrites: Long,
    val snapshotBytes: Long,
    val compactions: Long,
) {
    val totalBytes: Long get() = appendBytes + snapshotBytes
}

/** Owns the journal files, line replay and periodic snapshot compaction. */
internal class UndoJournalPersistence(
    filesDir: File,
    private val compactionRecordLimit: Int,
    private val compactionByteLimit: Long,
) {
    private val snapshotFile = File(filesDir, UndoJournalStore.JOURNAL_FILE_NAME)
    private val logFile = File(filesDir, UndoJournalStore.LOG_FILE_NAME)
    private val snapshotStore = AtomicJsonStore(
        file = snapshotFile,
        serializer = UndoJournalDocument.serializer(),
        defaultFactory = { UndoJournalDocument() },
        currentSchemaVersion = AtomicJsonStore.CURRENT_SCHEMA_VERSION,
    )
    private var logRecordCount = 0
    private var logBytes = 0L
    private var writeFailure: IOException? = null
    private var appendWrites = 0L
    private var appendBytes = 0L
    private var snapshotWrites = 0L
    private var snapshotBytes = 0L
    private var compactions = 0L

    fun loadSnapshot(): UndoJournalDocument = snapshotStore.load()

    /** Replay records newer than the snapshot sequence and discard a torn final line. */
    fun replayLog(
        snapshotSequence: Long,
        rounds: LinkedHashMap<String, MutableJournalRound>,
        usedRoundIds: MutableSet<String>,
    ): Long {
        if (!logFile.isFile) return snapshotSequence
        val bytes = logFile.readBytes()
        val validLength = bytes.indexOfLast { it == NEWLINE }.let { it + 1 }
        if (validLength < bytes.size) truncateLog(validLength)
        var offset = 0
        var sequence = snapshotSequence
        var previousLogSequence = 0L
        var replayedRecords = 0
        while (offset < validLength) {
            var end = offset
            while (end < validLength && bytes[end] != NEWLINE) end++
            if (end == validLength) break
            val record = try {
                LOG_JSON.decodeFromString<UndoJournalLogRecord>(bytes.copyOfRange(offset, end).decodeToString())
            } catch (error: Exception) {
                throw IOException("Undo journal log is corrupt at byte $offset", error)
            }
            if (record.sequence <= previousLogSequence) {
                throw IOException("Undo journal log sequence is not increasing at ${record.sequence}")
            }
            previousLogSequence = record.sequence
            replayedRecords++
            if (record.sequence > sequence) {
                val expected = sequence + 1L
                if (record.sequence != expected) {
                    throw IOException("Undo journal log sequence gap: expected $expected, got ${record.sequence}")
                }
                applyRecord(record, rounds, usedRoundIds)
                sequence = record.sequence
            }
            offset = end + 1
        }
        logRecordCount += replayedRecords
        logBytes = validLength.toLong()
        return sequence
    }

    fun appendRecord(record: UndoJournalLogRecord, sequence: Long): Long {
        writeFailure?.let { throw IOException("Undo journal is unavailable after a previous write failure", it) }
        val nextSequence = sequence + 1L
        if (nextSequence <= sequence) throw IOException("Undo journal sequence exhausted")
        val payload = (LOG_JSON.encodeToString(record.copy(sequence = nextSequence)) + '\n').encodeToByteArray()
        try {
            val parent = logFile.parentFile
            if (parent != null && !parent.exists() && !parent.mkdirs() && !parent.isDirectory) {
                throw IOException("Could not create undo journal directory: $parent")
            }
            FileOutputStream(logFile, true).use { output ->
                output.write(payload)
                output.flush()
                output.fd.sync()
            }
        } catch (error: Exception) {
            val failure = error as? IOException ?: IOException("Undo journal append failed", error)
            writeFailure = failure
            throw IOException("Could not append and sync the Undo journal", failure)
        }
        logRecordCount++
        logBytes += payload.size
        appendWrites++
        appendBytes += payload.size
        return nextSequence
    }

    fun compactIfNeeded(
        rounds: LinkedHashMap<String, MutableJournalRound>,
        usedRoundIds: MutableSet<String>,
        sequence: Long,
    ): Boolean {
        if (logRecordCount < compactionRecordLimit && logBytes < compactionByteLimit) return false
        return try {
            snapshotStore.updateAndFlush {
                it.copy(rounds = rounds.values.map(MutableJournalRound::snapshot), lastSequence = sequence)
            }
            snapshotBytes += snapshotFile.length()
            snapshotWrites++
            FileOutputStream(logFile, false).use { it.fd.sync() }
            logRecordCount = 0
            logBytes = 0L
            compactions++
            usedRoundIds.retainAll(rounds.keys)
            true
        } catch (_: Exception) {
            // The synced log remains authoritative if snapshot/compaction cannot complete.
            false
        }
    }

    fun ioStats(): UndoJournalIoStats =
        UndoJournalIoStats(appendWrites, appendBytes, snapshotWrites, snapshotBytes, compactions)

    private fun applyRecord(
        record: UndoJournalLogRecord,
        rounds: LinkedHashMap<String, MutableJournalRound>,
        usedRoundIds: MutableSet<String>,
    ) {
        when (record.operation) {
            UndoJournalStore.OP_ROUND_CREATED -> {
                val createdAt = requireNotNull(record.createdAt) { "round creation is missing createdAt" }
                require(record.roundId !in usedRoundIds) { "duplicate roundId in journal log" }
                val round = MutableJournalRound(record.roundId, createdAt, LinkedHashSet(record.createdDirs))
                rounds[record.roundId] = round
                usedRoundIds += record.roundId
            }
            UndoJournalStore.OP_PREPARED_BATCH -> {
                val round = rounds[record.roundId] ?: run {
                    val createdAt = requireNotNull(record.createdAt) { "new prepared round is missing createdAt" }
                    require(record.roundId !in usedRoundIds) { "duplicate roundId in journal log" }
                    MutableJournalRound(record.roundId, createdAt).also {
                        rounds[record.roundId] = it
                        usedRoundIds += record.roundId
                    }
                }
                if (rounds[record.roundId] !== round) {
                    throw IOException("prepared batch round identity mismatch")
                }
                record.entries.forEach { entry ->
                    if (entry.state != JournalEntryState.PREPARED || round.entries.containsKey(entry.entryId)) {
                        throw IOException("invalid or duplicate PREPARED entry ${entry.entryId}")
                    }
                    round.entries[entry.entryId] = entry
                }
            }
            UndoJournalStore.OP_ENTRY_UPDATED -> {
                val entry = requireNotNull(record.entry) { "entry update is missing its entry" }
                val round = rounds[record.roundId] ?: throw IOException("entry update references an unknown round")
                if (entry.entryId !in round.entries) throw IOException("entry update references an unknown entry")
                round.entries[entry.entryId] = entry
            }
            UndoJournalStore.OP_ENTRY_UPDATED_BATCH -> {
                if (record.entries.isEmpty()) throw IOException("entry update batch is empty")
                val round = rounds[record.roundId] ?: throw IOException("entry update batch references an unknown round")
                val ids = record.entries.map { it.entryId }
                if (record.entries.any { it.state != JournalEntryState.COMMITTED } ||
                    ids.distinct().size != ids.size || ids.any { it !in round.entries }
                ) {
                    throw IOException("entry update batch contains a non-committed, unknown, or duplicate entry")
                }
                record.entries.forEach { entry -> round.entries[entry.entryId] = entry }
            }
            UndoJournalStore.OP_CREATED_DIR_ADDED -> {
                val path = requireNotNull(record.path) { "created-directory record is missing its path" }
                val round = rounds[record.roundId] ?: throw IOException("directory record references an unknown round")
                round.createdDirs += path
            }
            UndoJournalStore.OP_ROUND_REMOVED -> rounds.remove(record.roundId)
            else -> throw IOException("unknown undo journal operation: ${record.operation}")
        }
    }

    private fun truncateLog(length: Int) {
        try {
            RandomAccessFile(logFile, "rw").use {
                it.setLength(length.toLong())
                it.fd.sync()
            }
        } catch (error: Exception) {
            throw IOException("Could not discard a partial Undo journal record", error)
        }
    }

    companion object {
        private val NEWLINE = '\n'.code.toByte()
        private val LOG_JSON: Json = AtomicJsonStore.DEFAULT_JSON
    }
}
