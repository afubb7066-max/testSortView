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
class TransferEngineDestinationCacheTest {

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
    fun `shared destination is validated once for a batch of small files`() = runBlocking {
        val sourceDir = tmp.newFolder("destination-cache-source")
        val destinationDir = tmp.newFolder("destination-cache-target")
        val sources = (0 until 24).map { index ->
            File(sourceDir, "cache-$index.bin").apply { writeText("payload-$index") }
        }
        val validationCalls = AtomicInteger()
        val validator = object : DestinationPathValidator {
            override fun isValidDestination(destination: File): Boolean {
                validationCalls.incrementAndGet()
                return destination.isAbsolute
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val engine = newEngine(scope, destinationValidator = validator)
        try {
            val accepted = engine.enqueueBatch(
                sources.map { TransferEnqueueRequest(it.absolutePath, destinationDir.absolutePath) },
            )
            assertEquals(sources.size, accepted.count { it })
            awaitIdle(engine)
            assertEquals("the shared target should use the short-lived validation cache", 1, validationCalls.get())
            sources.forEach { source -> assertTrue(File(destinationDir, source.name).isFile) }
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `a transfer failure invalidates the cached destination decision`() = runBlocking {
        val sourceDir = tmp.newFolder("destination-cache-invalidation-source")
        val destinationDir = tmp.newFolder("destination-cache-invalidation-target")
        val validationCalls = AtomicInteger()
        val validator = object : DestinationPathValidator {
            override fun isValidDestination(destination: File): Boolean {
                validationCalls.incrementAndGet()
                return destination.isAbsolute
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val engine = newEngine(scope, destinationValidator = validator)
        try {
            val first = File(sourceDir, "first.bin").apply { writeText("first") }
            assertTrue(engine.enqueue(first.absolutePath, destinationDir.absolutePath))
            awaitIdle(engine)
            assertEquals(1, validationCalls.get())

            // Missing-source failure drops the cached decision. The next real operation rechecks
            // destination/mount writability instead of trusting an old successful probe.
            assertTrue(engine.enqueue(File(sourceDir, "missing.bin").absolutePath, destinationDir.absolutePath))
            awaitIdle(engine)
            val second = File(sourceDir, "second.bin").apply { writeText("second") }
            assertTrue(engine.enqueue(second.absolutePath, destinationDir.absolutePath))
            awaitIdle(engine)
            assertEquals(2, validationCalls.get())
            assertTrue(File(destinationDir, second.name).isFile)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `four workers can overlap small-file destination checkpoints`() = runBlocking {
        val sourceDir = tmp.newFolder("four-worker-source")
        val destinationDir = tmp.newFolder("four-worker-target")
        val sources = (0 until 8).map { index ->
            File(sourceDir, "worker-$index.bin").apply { writeText("payload-$index") }
        }
        val enteredCheckpoint = CountDownLatch(TransferEngine.WORKERS)
        val releaseCheckpoint = CountDownLatch(1)
        val arrivals = AtomicInteger()
        val journal = object : TransferJournalPort {
            override fun record(update: TransferJournalUpdate) {
                if (update.milestone == TransferJournalMilestone.RENAME_PREPARED &&
                    arrivals.getAndIncrement() < TransferEngine.WORKERS
                ) {
                    enteredCheckpoint.countDown()
                    check(releaseCheckpoint.await(5, TimeUnit.SECONDS)) { "test did not release workers" }
                }
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val engine = newEngine(scope, journal)
        try {
            val accepted = engine.enqueueBatch(
                sources.mapIndexed { index, file ->
                    TransferEnqueueRequest(
                        file.absolutePath,
                        destinationDir.absolutePath,
                        TransferJournalTicket("four-worker-round", "entry-$index"),
                    )
                },
            )
            assertEquals(sources.size, accepted.count { it })
            assertTrue("expected four simultaneous worker checkpoints", enteredCheckpoint.await(5, TimeUnit.SECONDS))
        } finally {
            releaseCheckpoint.countDown()
            awaitIdle(engine)
            scope.cancel()
        }
        sources.forEach { assertTrue(File(destinationDir, it.name).isFile) }
    }
}
