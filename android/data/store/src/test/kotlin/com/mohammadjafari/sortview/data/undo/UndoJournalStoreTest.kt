package com.mohammadjafari.sortview.data.undo

import com.mohammadjafari.sortview.data.store.AtomicJsonStore
import java.io.File
import java.io.FileOutputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UndoJournalStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun copyAndRenameEntriesPersistIndependentStateAndFingerprints() {
        val filesDir = tmp.newFolder("files")
        val now = 10_000L
        val store = UndoJournalStore(filesDir, nowMillis = { now }, compactionRecordLimit = 3)
        store.beginRound(roundId = "round-1", createdDirs = listOf("/category/new"))
        store.recordPrepared("round-1", entry("copy", JournalTransferMode.COPY))
        store.recordPrepared("round-1", entry("rename", JournalTransferMode.RENAME))

        store.transitionEntry("round-1", "copy", JournalEntryState.COPYING)
        assertEquals(
            JournalEntryState.PREPARED,
            store.findRound("round-1")!!.entries.first { it.entryId == "rename" }.state,
        )
        val copyFingerprint = JournalFileFingerprint(size = 128L, mtime = 20_000L)
        store.transitionEntry(
            "round-1",
            "copy",
            JournalEntryState.VERIFIED,
            destinationFingerprint = copyFingerprint,
        )
        store.transitionEntry("round-1", "copy", JournalEntryState.SOURCE_REMOVED)
        store.transitionEntry("round-1", "copy", JournalEntryState.COMMITTED)

        val renameFingerprint = JournalFileFingerprint(size = 64L, mtime = 21_000L)
        store.transitionEntry(
            "round-1",
            "rename",
            JournalEntryState.RENAMED,
            destinationFingerprint = renameFingerprint,
        )
        store.transitionEntry("round-1", "rename", JournalEntryState.COMMITTED)
        store.recordCreatedDir("round-1", "/category/second")
        store.recordCreatedDir("round-1", "/category/second")

        val journalFile = File(filesDir, UndoJournalStore.JOURNAL_FILE_NAME)
        assertTrue(journalFile.isFile)
        val json = Json.parseToJsonElement(journalFile.readText()).jsonObject
        assertEquals(1, json[AtomicJsonStore.SCHEMA_VERSION_KEY]?.jsonPrimitive?.intOrNull)

        val reopened = UndoJournalStore(filesDir, nowMillis = { now })
        val round = reopened.snapshot().single()
        assertEquals("round-1", round.roundId)
        assertEquals(now, round.createdAt)
        assertEquals(listOf("/category/new", "/category/second"), round.createdDirs)
        assertEquals(JournalEntryState.COMMITTED, round.entries[0].state)
        assertEquals(copyFingerprint, round.entries[0].destinationFingerprint)
        assertEquals(JournalTransferMode.RENAME, round.entries[1].transferMode)
        assertEquals(JournalEntryState.COMMITTED, round.entries[1].state)
        assertEquals(renameFingerprint, round.entries[1].destinationFingerprint)
    }

    @Test
    fun stateMachineAcceptsOnlyStrategySpecificTransitions() {
        val copy = entry("copy", JournalTransferMode.COPY)
        val copying = copy.transitionTo(JournalEntryState.COPYING)
        val verified = copying.transitionTo(
            JournalEntryState.VERIFIED,
            destinationFingerprint = JournalFileFingerprint(5L, 7L),
        )
        val removed = verified.transitionTo(JournalEntryState.SOURCE_REMOVED)
        assertEquals(JournalEntryState.COMMITTED, removed.transitionTo(JournalEntryState.COMMITTED).state)
        assertThrows(IllegalArgumentException::class.java) { copy.transitionTo(JournalEntryState.VERIFIED) }
        assertThrows(IllegalArgumentException::class.java) { copying.transitionTo(JournalEntryState.RENAMED) }
        assertThrows(IllegalArgumentException::class.java) {
            removed.transitionTo(JournalEntryState.FAILED, failureReason = "source is already removed")
        }

        val undecided = entry("undecided", JournalTransferMode.UNDECIDED)
        assertEquals(
            JournalEntryState.FAILED,
            undecided.transitionTo(JournalEntryState.FAILED, failureReason = "source missing").state,
        )
        assertThrows(IllegalArgumentException::class.java) { undecided.transitionTo(JournalEntryState.COPYING) }

        val rename = entry("rename", JournalTransferMode.RENAME)
        val renamed = rename.transitionTo(
            JournalEntryState.RENAMED,
            destinationFingerprint = JournalFileFingerprint(9L, 11L),
        )
        assertEquals(JournalEntryState.COMMITTED, renamed.transitionTo(JournalEntryState.COMMITTED).state)
        assertThrows(IllegalArgumentException::class.java) { rename.transitionTo(JournalEntryState.COPYING) }
        assertThrows(IllegalArgumentException::class.java) {
            JournalEntry("invalid", "/src", "/dst", JournalTransferMode.RENAME, JournalEntryState.VERIFIED)
        }
        assertEquals(
            JournalEntryState.FAILED,
            copy.transitionTo(JournalEntryState.FAILED, failureReason = "copy failed").state,
        )
    }

    @Test
    fun rejectsDuplicateEntriesAndKeepsCreatedDirectoryRecordingIdempotent() {
        val store = UndoJournalStore(tmp.newFolder("files"), nowMillis = { 1_000L })
        store.beginRound(roundId = "round")
        val prepared = entry("file", JournalTransferMode.COPY)
        store.recordPrepared("round", prepared)

        assertThrows(IllegalArgumentException::class.java) { store.recordPrepared("round", prepared) }
        assertThrows(IllegalArgumentException::class.java) {
            store.recordPrepared("round", prepared.copy(state = JournalEntryState.COPYING))
        }
        store.recordCreatedDir("round", "/category/new")
        store.recordCreatedDir("round", "/category/new")
        assertEquals(listOf("/category/new"), store.findRound("round")!!.createdDirs)
        assertEquals(JournalEntryState.PREPARED, store.findRound("round")!!.entries.single().state)
    }

    @Test
    fun keepsOnlyTheNewestRoundsAndExpiresEntriesOlderThanTheRetentionWindow() {
        var now = 1_000L
        val store = UndoJournalStore(
            filesDir = tmp.newFolder("files"),
            nowMillis = { now },
            maxRounds = 2,
            retentionMillis = 100L,
        )
        store.beginRound(roundId = "first")
        now = 1_001L
        store.beginRound(roundId = "second")
        now = 1_002L
        store.beginRound(roundId = "third")
        assertEquals(listOf("second", "third"), store.snapshot().map { it.roundId })
        assertNull(store.findRound("first"))

        now = 1_102L // third is exactly 100 ms old and remains inside the inclusive window.
        assertEquals(listOf("third"), store.snapshot().map { it.roundId })
        now = 1_103L
        assertTrue(store.snapshot().isEmpty())
    }

    @Test
    fun `jsonl replay follows compacted snapshot and truncates an incomplete tail`() {
        val filesDir = tmp.newFolder("replay-files")
        val store = UndoJournalStore(filesDir, nowMillis = { 1_000L }, compactionRecordLimit = 3)
        store.beginRound("replay-round") // record 1
        val entry = entry("replay-entry", JournalTransferMode.UNDECIDED)
        store.recordPrepared("replay-round", entry) // record 2
        store.transitionEntry("replay-round", "replay-entry", JournalEntryState.FAILED, failureReason = "test")

        val snapshotFile = File(filesDir, UndoJournalStore.JOURNAL_FILE_NAME)
        val snapshotBeforeReplay = snapshotFile.readText()
        val logFile = File(filesDir, UndoJournalStore.LOG_FILE_NAME)
        assertTrue(snapshotFile.isFile)
        assertTrue(logFile.isFile)
        assertTrue("third record should compact the snapshot", logFile.readText().isEmpty())

        store.recordCreatedDir("replay-round", "/category/new")
        FileOutputStream(logFile, true).bufferedWriter().use { it.append("{partial") }
        val reopened = UndoJournalStore(filesDir, nowMillis = { 1_000L }, compactionRecordLimit = 3)
        val recovered = reopened.findRound("replay-round")!!

        assertEquals(listOf("/category/new"), recovered.createdDirs)
        assertEquals(JournalEntryState.FAILED, recovered.entries.single().state)
        assertEquals(snapshotBeforeReplay, snapshotFile.readText())
        assertFalse(logFile.readText().endsWith("{partial"))
    }

    @Test
    fun corruptJournalIsQuarantinedAndStoreCanBeRewritten() {
        val filesDir = tmp.newFolder("files")
        val file = File(filesDir, UndoJournalStore.JOURNAL_FILE_NAME).apply {
            writeText("{ definitely not valid json")
        }
        val store = UndoJournalStore(filesDir, nowMillis = { 1_000L })

        assertTrue(store.snapshot().isEmpty())
        val corrupt = File(filesDir, UndoJournalStore.JOURNAL_FILE_NAME + AtomicJsonStore.CORRUPT_SUFFIX)
        assertTrue(corrupt.isFile)
        assertEquals("{ definitely not valid json", corrupt.readText())
        assertFalse(file.exists())

        store.beginRound(roundId = "recovered")
        assertEquals("recovered", UndoJournalStore(filesDir, nowMillis = { 1_000L }).snapshot().single().roundId)
    }

    @Test
    fun defaultsMatchTwentyRoundsAndSevenDays() {
        assertEquals(20, UndoJournalStore.MAX_ROUNDS)
        assertEquals(7L * 24 * 60 * 60 * 1000, UndoJournalStore.RETENTION_MILLIS)

        var now = 100_000L
        val store = UndoJournalStore(tmp.newFolder("files"), nowMillis = { now })
        repeat(UndoJournalStore.MAX_ROUNDS + 1) { index ->
            now += 1L
            store.beginRound(roundId = "round-$index")
        }
        assertEquals(UndoJournalStore.MAX_ROUNDS, store.snapshot().size)
        assertFalse(store.snapshot().any { it.roundId == "round-0" })
    }

    private fun entry(id: String, mode: JournalTransferMode) = JournalEntry(
        entryId = id,
        sourcePath = "/source/$id.bin",
        destinationPath = "/destination/$id.bin",
        transferMode = mode,
        sourceFingerprint = JournalFileFingerprint(size = 50L, mtime = 100L),
    )
}
