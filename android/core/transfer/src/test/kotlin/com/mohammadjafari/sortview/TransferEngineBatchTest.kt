package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.core.model.TransferEnqueueRequest
import com.mohammadjafari.sortview.core.model.TransferJournalMilestone
import com.mohammadjafari.sortview.core.model.TransferJournalPort
import com.mohammadjafari.sortview.core.model.TransferJournalTicket
import com.mohammadjafari.sortview.core.model.TransferJournalUpdate
import com.mohammadjafari.sortview.fs.DestinationPathValidator
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.fs.TransferEngine
import com.mohammadjafari.sortview.fs.TransferEvent
import com.mohammadjafari.sortview.fs.TransferFailureKind
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** High-count queue, cancellation and safety-checkpoint regressions. */
class TransferEngineBatchTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun newEngine(
        scope: CoroutineScope,
        journalPort: TransferJournalPort = TransferJournalPort { },
        destinationValidator: DestinationPathValidator = object : DestinationPathValidator {
            override fun isValidDestination(destination: File): Boolean = destination.isAbsolute
        },
    ): TransferEngine = TransferEngine(
        scope = scope,
        msgCancelled = "cancelled",
        msgSourceMissing = "source missing",
        msgAlreadyInDestination = "already in destination",
        msgSizeMismatch = "size mismatch",
        msgInvalidDestination = "invalid destination",
        destinationValidator = destinationValidator,
        journalPort = journalPort,
    )

    private fun awaitIdle(engine: TransferEngine, timeoutMs: Long = 30_000) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!engine.isIdle() && System.currentTimeMillis() < deadline) Thread.sleep(20)
        assertTrue("engine did not drain in time", engine.isIdle())
        Thread.sleep(250)
    }

    @Test
    fun `500 file enqueue batch moves every source exactly once`() = runBlocking {
        val srcDir = tmp.newFolder("src-500")
        val dstDir = tmp.newFolder("dst-500")
        val count = 500
        val sources = (0 until count).map { index ->
            File(srcDir, "batch_%04d.bin".format(index)).apply { writeText("payload-$index") }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val engine = newEngine(scope)
        val finished = java.util.Collections.synchronizedList(mutableListOf<TransferEvent.Finished>())
        val subscribed = CompletableDeferred<Unit>()
        val collector = launch(Dispatchers.IO) {
            engine.events
                .onSubscription { subscribed.complete(Unit) }
                .collect { if (it is TransferEvent.Finished) finished += it }
        }
        try {
            subscribed.await()
            val accepted = engine.enqueueBatch(
                sources.map { TransferEnqueueRequest(it.absolutePath, dstDir.absolutePath) },
            )
            assertEquals(count, accepted.count { it })
            awaitIdle(engine)
            val deadline = System.currentTimeMillis() + 10_000
            while (finished.size < count && System.currentTimeMillis() < deadline) Thread.sleep(20)

            assertEquals(count, finished.size)
            assertEquals(count, finished.map { it.src }.toSet().size)
            sources.forEachIndexed { index, source ->
                val destination = File(dstDir, source.name)
                assertFalse("source remained: $source", source.exists())
                assertEquals("payload-$index", destination.readText())
            }
        } finally {
            collector.cancelAndJoin()
            scope.cancel()
        }
    }

    @Test
    fun `date directories are created lazily and recorded in transfer round`() = runBlocking {
        val srcDir = tmp.newFolder("dated-source")
        val dstDir = tmp.newFolder("dated-category")
        val source = File(srcDir, "photo.jpg").apply { writeText("payload") }
        val ticket = TransferJournalTicket("dated-round", "dated-entry")
        val created = java.util.Collections.synchronizedList(mutableListOf<Pair<String, String>>())
        val port = object : TransferJournalPort {
            override fun record(update: TransferJournalUpdate) = Unit
            override fun recordCreatedDirectory(roundId: String, path: String) {
                created += roundId to path
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val engine = newEngine(scope, port)
        val events = java.util.Collections.synchronizedList(mutableListOf<TransferEvent>())
        val subscribed = CompletableDeferred<Unit>()
        val collector = launch(Dispatchers.IO) {
            engine.events.onSubscription { subscribed.complete(Unit) }.collect { events += it }
        }
        try {
            subscribed.await()
            assertFalse(File(dstDir, "2024").exists())
            assertTrue(engine.enqueue(source.absolutePath, File(dstDir, "2024/03").absolutePath, ticket))
            awaitIdle(engine)

            assertFalse(source.exists())
            assertEquals("payload", File(dstDir, "2024/03/photo.jpg").readText())
            assertEquals(
                listOf(File(dstDir, "2024").absolutePath, File(dstDir, "2024/03").absolutePath),
                created.filter { it.first == ticket.roundId }.map { it.second },
            )
            assertTrue(events.any { it is TransferEvent.Finished && it.journalTicket == ticket })
        } finally {
            collector.cancelAndJoin()
            scope.cancel()
        }
    }

    @Test
    fun `cancel counts items in a batch held by the journal dispatcher`() = runBlocking {
        val srcDir = tmp.newFolder("cancel-batch-src")
        val dstDir = tmp.newFolder("cancel-batch-dst")
        val sources = (0 until 8).map { index ->
            File(srcDir, "cancel-$index.bin").apply { writeText("keep-$index") }
        }
        val enteredJournal = CountDownLatch(1)
        val releaseJournal = CountDownLatch(1)
        val journalReturned = CountDownLatch(1)
        val port = object : TransferJournalPort {
            override fun record(update: TransferJournalUpdate) = Unit

            override fun recordBatch(updates: List<TransferJournalUpdate>) {
                try {
                    assertEquals(sources.size, updates.size)
                    enteredJournal.countDown()
                    check(releaseJournal.await(5, TimeUnit.SECONDS)) { "test did not release journal" }
                } finally {
                    journalReturned.countDown()
                }
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val engine = newEngine(scope, port)
        val events = java.util.Collections.synchronizedList(mutableListOf<TransferEvent>())
        val subscribed = CompletableDeferred<Unit>()
        val collector = launch(Dispatchers.IO) {
            engine.events
                .onSubscription { subscribed.complete(Unit) }
                .collect { events += it }
        }
        try {
            try {
                subscribed.await()
                val accepted = engine.enqueueBatch(
                    sources.mapIndexed { index, file ->
                        TransferEnqueueRequest(
                            file.absolutePath,
                            dstDir.absolutePath,
                            TransferJournalTicket("cancel-round", "entry-$index"),
                        )
                    },
                )
                assertEquals(sources.size, accepted.count { it })
                assertTrue("journal dispatcher did not take the batch", enteredJournal.await(5, TimeUnit.SECONDS))
                val cancelled = engine.cancelAllPending()
                assertEquals("all not-yet-started specs should be reported as dropped", sources.size, cancelled.droppedCount)
                assertEquals(sources.map { it.absolutePath }.toSet(), cancelled.droppedSources.toSet())
                assertFalse("a cancellation-blocked journal dispatch is still active", engine.isIdle())
            } finally {
                releaseJournal.countDown()
            }
            assertTrue("journal dispatcher did not return", journalReturned.await(5, TimeUnit.SECONDS))
            awaitIdle(engine)
            assertEquals(sources.size, events.filterIsInstance<TransferEvent.Cancelled>().size)
            assertTrue("cancelled batch must not start workers", events.none { it is TransferEvent.Started })
            sources.forEachIndexed { index, source ->
                assertEquals("keep-$index", source.readText())
                assertFalse(File(dstDir, source.name).exists())
            }
        } finally {
            releaseJournal.countDown()
            collector.cancelAndJoin()
            scope.cancel()
        }
    }

    @Test
    fun `cancellation during copy setup removes the uncommitted destination and keeps the source`() = runBlocking {
        val srcDir = tmp.newFolder("cancel-copy-src")
        val src = File(srcDir, "keep.bin").apply { writeText("source survives cancellation") }
        val sharedMemory = File("/dev/shm")
        Assume.assumeTrue("requires a second filesystem", sharedMemory.isDirectory)
        val dstDir = java.nio.file.Files
            .createTempDirectory(sharedMemory.toPath(), "undo-cancel-copy-")
            .toFile()
        val enteredCopy = CountDownLatch(1)
        val releaseCopy = CountDownLatch(1)
        val port = object : TransferJournalPort {
            override fun record(update: TransferJournalUpdate) {
                if (update.milestone == TransferJournalMilestone.COPYING) {
                    enteredCopy.countDown()
                    check(releaseCopy.await(5, TimeUnit.SECONDS)) { "test did not release copy checkpoint" }
                }
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            Assume.assumeTrue(Paths.storageVolumeId(srcDir) != Paths.storageVolumeId(dstDir))
            val engine = newEngine(scope, port)
            assertTrue(
                engine.enqueue(
                    src.absolutePath,
                    dstDir.absolutePath,
                    TransferJournalTicket("cancel-copy-round", "cancel-copy-entry"),
                ),
            )
            assertTrue("copy worker did not reach its checkpoint", enteredCopy.await(5, TimeUnit.SECONDS))
            engine.cancelAll()
            assertFalse("active copy must remain accounted for until cleanup finishes", engine.isIdle())
            releaseCopy.countDown()
            awaitIdle(engine)

            assertEquals("source survives cancellation", "source survives cancellation", src.readText())
            assertTrue("uncommitted destination must be removed", dstDir.listFiles().orEmpty().isEmpty())
        } finally {
            releaseCopy.countDown()
            dstDir.deleteRecursively()
            scope.cancel()
        }
    }

    @Test
    fun `verified checkpoint failure preserves source and cleans copied destination`() = runBlocking {
        val srcDir = tmp.newFolder("journal-verified-failure-src")
        val src = File(srcDir, "preserve.bin").apply { writeText("source remains") }
        val sharedMemory = File("/dev/shm")
        Assume.assumeTrue("requires a second filesystem", sharedMemory.isDirectory)
        val dstDir = java.nio.file.Files
            .createTempDirectory(sharedMemory.toPath(), "undo-verified-failure-")
            .toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            Assume.assumeTrue(Paths.storageVolumeId(srcDir) != Paths.storageVolumeId(dstDir))
            val port = TransferJournalPort { update ->
                if (update.milestone == TransferJournalMilestone.VERIFIED) {
                    throw IllegalStateException("simulated durable VERIFIED failure")
                }
            }
            val engine = newEngine(scope, port)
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
                    TransferJournalTicket("round-verified-failure", "entry-verified-failure"),
                )
                awaitIdle(engine)
            } finally {
                collector.cancelAndJoin()
            }

            assertTrue("source must remain until VERIFIED is durable", src.isFile)
            assertEquals("source remains", src.readText())
            assertTrue("uncommitted copied destination must be cleaned", dstDir.listFiles().orEmpty().isEmpty())
            val error = events.filterIsInstance<TransferEvent.Error>().single()
            assertEquals(TransferJournalTicket("round-verified-failure", "entry-verified-failure"), error.journalTicket)
            assertEquals(TransferFailureKind.JOURNAL_WRITE, error.kind)
            assertTrue(error.message.contains("Undo journal could not be saved"))
            assertTrue(events.none { it is TransferEvent.Finished })
        } finally {
            dstDir.deleteRecursively()
            scope.cancel()
        }
    }
}
