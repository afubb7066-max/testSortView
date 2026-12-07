package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.core.model.TransferJournalMilestone
import com.mohammadjafari.sortview.core.model.TransferJournalPort
import com.mohammadjafari.sortview.core.model.TransferJournalTicket
import com.mohammadjafari.sortview.core.model.TransferJournalUpdate
import com.mohammadjafari.sortview.fs.DestinationPathValidator
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.fs.TransferEngine
import com.mohammadjafari.sortview.fs.TransferEvent
import com.mohammadjafari.sortview.fs.TransferFailureKind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * JVM regression tests for the real transfer queue (v1.2.0). The engine
 * constructor now takes the four status strings instead of a Context, so
 * the actual worker pool runs against temporary folders — this pins the
 * data-safety guarantees the desktop parity depends on:
 *
 *  1. a send to the SAME folder is rejected with an Error event and the
 *     source stays untouched (the v1.1.0 feed bug hid the file locally on
 *     exactly this path and it vanished forever);
 *  2. a normal move delivers Finished(src -> dst) with the content intact;
 *  3. an existing destination file is NEVER overwritten — the move lands
 *     as "name (1).ext" (unique_destination);
 *  4. a 100+ file batch moves every single file exactly once.
 *
 * The event flow has NO replay, so every test blocks until the collector
 * has actually SUBSCRIBED (CompletableDeferred + onSubscription — onStart
 * fires BEFORE the SharedFlow subscription and loses early events) before
 * the first enqueue — otherwise events emitted before subscription would be lost and
 * the test would race the dispatcher, not the engine.
 */
class TransferEngineTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun newEngine(
        destinationValidator: DestinationPathValidator = object : DestinationPathValidator {
            override fun isValidDestination(destination: File): Boolean = destination.isAbsolute
        },
        journalPort: TransferJournalPort = TransferJournalPort { },
    ): TransferEngine = TransferEngine(
        CoroutineScope(Dispatchers.IO),
        msgCancelled = "cancelled",
        msgSourceMissing = "source missing",
        msgAlreadyInDestination = "already in destination",
        msgSizeMismatch = "size mismatch",
        msgInvalidDestination = "invalid destination",
        destinationValidator = destinationValidator,
        journalPort = journalPort,
    )

    /** Block until the queue drained, then give the event collector a beat. */
    private fun awaitIdle(engine: TransferEngine, timeoutMs: Long = 30_000) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!engine.isIdle() && System.currentTimeMillis() < deadline) {
            Thread.sleep(20)
        }
        assertTrue("engine did not drain in time", engine.isIdle())
        Thread.sleep(250)
    }

    @Test
    fun `same folder send is rejected and the source stays intact`() = runBlocking {
        val dir = tmp.newFolder("same")
        val f = File(dir, "a.txt").apply { writeText("hello") }
        val engine = newEngine()
        val events = java.util.Collections.synchronizedList(mutableListOf<TransferEvent>())
        val subscribed = CompletableDeferred<Unit>()
        val collector = launch(Dispatchers.IO) {
            engine.events
                .onSubscription { subscribed.complete(Unit) }
                .collect { events += it }
        }
        try {
            subscribed.await()
            engine.enqueue(f.absolutePath, dir.absolutePath)
            awaitIdle(engine)
        } finally {
            collector.cancelAndJoin()
        }
        assertTrue(
            "an already-in-destination send must report an Error",
            events.any { it is TransferEvent.Error && it.src == f.absolutePath },
        )
        assertTrue("the source file must survive a same-folder send", f.isFile)
        assertEquals("hello", f.readText())
    }

    @Test
    fun `move to another folder delivers Finished with intact content`() = runBlocking {
        val srcDir = tmp.newFolder("src")
        val dstDir = tmp.newFolder("dst")
        val f = File(srcDir, "b.txt").apply { writeText("world") }
        val engine = newEngine()
        val events = java.util.Collections.synchronizedList(mutableListOf<TransferEvent>())
        val subscribed = CompletableDeferred<Unit>()
        val collector = launch(Dispatchers.IO) {
            engine.events
                .onSubscription { subscribed.complete(Unit) }
                .collect { events += it }
        }
        try {
            subscribed.await()
            engine.enqueue(f.absolutePath, dstDir.absolutePath)
            awaitIdle(engine)
        } finally {
            collector.cancelAndJoin()
        }
        val dst = File(dstDir, "b.txt")
        val finished = events.filterIsInstance<TransferEvent.Finished>()
        assertEquals(1, finished.size)
        assertEquals(dst.absolutePath, finished.single().newPath)
        assertFalse("the source must be gone after the move", f.exists())
        assertTrue(dst.isFile)
        assertEquals("world", dst.readText())
    }

    @Test
    fun `existing destination file is never overwritten`() = runBlocking {
        val srcDir = tmp.newFolder("src2")
        val dstDir = tmp.newFolder("dst2")
        val src = File(srcDir, "f.txt").apply { writeText("new-content") }
        val existing = File(dstDir, "f.txt").apply { writeText("old-content") }
        val engine = newEngine()
        val events = java.util.Collections.synchronizedList(mutableListOf<TransferEvent>())
        val subscribed = CompletableDeferred<Unit>()
        val collector = launch(Dispatchers.IO) {
            engine.events
                .onSubscription { subscribed.complete(Unit) }
                .collect { events += it }
        }
        try {
            subscribed.await()
            engine.enqueue(src.absolutePath, dstDir.absolutePath)
            awaitIdle(engine)
        } finally {
            collector.cancelAndJoin()
        }
        assertEquals("old-content", existing.readText())
        val renamed = File(dstDir, "f (1).txt")
        assertTrue("the moved file must land as 'f (1).txt'", renamed.isFile)
        assertEquals("new-content", renamed.readText())
        assertFalse(src.exists())
    }

    @Test
    fun `a 120 file batch moves every file exactly once`() = runBlocking {
        val srcDir = tmp.newFolder("src3")
        val dstDir = tmp.newFolder("dst3")
        val n = 120
        val sources = (0 until n).map { i ->
            File(srcDir, "file_%03d.txt".format(i)).apply { writeText("payload-$i") }
        }
        val engine = newEngine()
        val finished = java.util.Collections.synchronizedList(mutableListOf<TransferEvent.Finished>())
        val subscribed = CompletableDeferred<Unit>()
        val collector = launch(Dispatchers.IO) {
            engine.events
                .onSubscription { subscribed.complete(Unit) }
                .collect { if (it is TransferEvent.Finished) finished += it }
        }
        try {
            subscribed.await()
            sources.forEach { engine.enqueue(it.absolutePath, dstDir.absolutePath) }
            awaitIdle(engine)
            // The collector may still be draining its buffer; wait for the
            // exact count with a bounded settle loop.
            val deadline = System.currentTimeMillis() + 10_000
            while (finished.size < n && System.currentTimeMillis() < deadline) Thread.sleep(50)
        } finally {
            collector.cancelAndJoin()
        }
        assertEquals(n, finished.size)
        assertEquals(n, finished.map { it.src }.toSet().size)
        (0 until n).forEach { i ->
            val dst = File(dstDir, "file_%03d.txt".format(i))
            assertTrue("missing $dst", dst.isFile)
            assertEquals("payload-$i", dst.readText())
        }
        assertEquals(0, srcDir.listFiles()?.size ?: -1)
    }

    @Test
    fun `invalid destination is classified before mkdir and source is preserved`() = runBlocking {
        val srcDir = tmp.newFolder("invalid-destination-src")
        val src = File(srcDir, "keep.txt").apply { writeText("original") }
        val dst = File(tmp.root, "invalid-destination")
        val validator = object : DestinationPathValidator {
            override fun isValidDestination(destination: File): Boolean = false
        }
        val engine = newEngine(validator)
        val errors = java.util.Collections.synchronizedList(mutableListOf<TransferEvent.Error>())
        val subscribed = CompletableDeferred<Unit>()
        val collector = launch(Dispatchers.IO) {
            engine.events
                .onSubscription { subscribed.complete(Unit) }
                .collect { if (it is TransferEvent.Error) errors += it }
        }
        try {
            subscribed.await()
            engine.enqueue(src.absolutePath, dst.absolutePath)
            awaitIdle(engine)
        } finally {
            collector.cancelAndJoin()
        }

        assertEquals(1, errors.size)
        assertEquals(TransferFailureKind.INVALID_DESTINATION, errors.single().kind)
        assertEquals("invalid destination", errors.single().message)
        assertFalse(dst.exists())
        assertTrue(src.isFile)
        assertEquals("original", src.readText())
    }

    @Test
    fun `copy checkpoints are write-ahead and survive a post-delete journal error`() = runBlocking {
        val srcDir = tmp.newFolder("journal-copy-src")
        val src = File(srcDir, "payload.bin").apply { writeText("copy payload") }
        val sharedMemory = File("/dev/shm")
        org.junit.Assume.assumeTrue("requires a second filesystem", sharedMemory.isDirectory)
        val dstDir = java.nio.file.Files.createTempDirectory(sharedMemory.toPath(), "undo-journal-").toFile()
        try {
            org.junit.Assume.assumeTrue(Paths.storageVolumeId(srcDir) != Paths.storageVolumeId(dstDir))
            val updates = java.util.Collections.synchronizedList(mutableListOf<TransferJournalUpdate>())
            val observations = mutableMapOf<TransferJournalMilestone, Pair<Boolean, Boolean>>()
            val port = TransferJournalPort { update ->
                updates += update
                val target = update.destinationPath?.let { File(it) } ?: File(dstDir, src.name)
                observations[update.milestone] = src.exists() to target.exists()
                if (update.milestone == TransferJournalMilestone.SOURCE_REMOVED) {
                    throw IllegalStateException("simulated journal write failure")
                }
            }
            val engine = newEngine(journalPort = port)
            val events = java.util.Collections.synchronizedList(mutableListOf<TransferEvent>())
            val subscribed = CompletableDeferred<Unit>()
            val collector = launch(Dispatchers.IO) {
                engine.events
                    .onSubscription { subscribed.complete(Unit) }
                    .collect { events += it }
            }
            try {
                subscribed.await()
                engine.enqueue(
                    src.absolutePath,
                    dstDir.absolutePath,
                    TransferJournalTicket("round-copy", "entry-copy"),
                )
                awaitIdle(engine)
            } finally {
                collector.cancelAndJoin()
            }

            val milestones = updates.map { it.milestone }
            assertEquals(
                listOf(
                    TransferJournalMilestone.PREPARED,
                    TransferJournalMilestone.DESTINATION_RESERVED,
                    TransferJournalMilestone.RENAME_PREPARED,
                    TransferJournalMilestone.COPYING,
                    TransferJournalMilestone.VERIFIED,
                    TransferJournalMilestone.SOURCE_REMOVED,
                    TransferJournalMilestone.COMMITTED,
                ),
                milestones,
            )
            assertEquals(true to false, observations[TransferJournalMilestone.PREPARED])
            assertEquals(true to false, observations[TransferJournalMilestone.RENAME_PREPARED])
            assertEquals(true to false, observations[TransferJournalMilestone.COPYING])
            assertEquals(true to true, observations[TransferJournalMilestone.VERIFIED])
            assertEquals(false to true, observations[TransferJournalMilestone.SOURCE_REMOVED])
            assertEquals(1, events.filterIsInstance<TransferEvent.Finished>().size)
            assertTrue(events.none { it is TransferEvent.Error })
            val destination = File(dstDir, src.name)
            assertFalse(src.exists())
            assertEquals("copy payload", destination.readText())
        } finally {
            dstDir.deleteRecursively()
        }
    }

    @Test
    fun `prepared journal failure prevents filesystem mutation`() = runBlocking {
        val srcDir = tmp.newFolder("journal-failure-src")
        val dstDir = tmp.newFolder("journal-failure-dst")
        val src = File(srcDir, "keep.bin").apply { writeText("keep") }
        val port = TransferJournalPort { update ->
            if (update.milestone == TransferJournalMilestone.PREPARED) {
                throw IllegalStateException("simulated write-ahead failure")
            }
        }
        val engine = newEngine(journalPort = port)
        val events = java.util.Collections.synchronizedList(mutableListOf<TransferEvent>())
        val subscribed = CompletableDeferred<Unit>()
        val collector = launch(Dispatchers.IO) {
            engine.events
                .onSubscription { subscribed.complete(Unit) }
                .collect { events += it }
        }
        try {
            subscribed.await()
            engine.enqueue(
                src.absolutePath,
                dstDir.absolutePath,
                TransferJournalTicket("round-failure", "entry-failure"),
            )
            awaitIdle(engine)
        } finally {
            collector.cancelAndJoin()
        }
        assertTrue(src.isFile)
        assertEquals("keep", src.readText())
        assertFalse(File(dstDir, src.name).exists())
        val error = events.filterIsInstance<TransferEvent.Error>().single()
        assertEquals(TransferFailureKind.JOURNAL_WRITE, error.kind)
        assertTrue(error.message.contains("Undo journal could not be saved"))
        assertTrue(events.none { it is TransferEvent.Finished })
    }
}
