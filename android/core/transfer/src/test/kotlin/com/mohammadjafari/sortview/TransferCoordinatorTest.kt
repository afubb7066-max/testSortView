package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.fs.TransferCoordinator
import com.mohammadjafari.sortview.fs.TransferMessages
import com.mohammadjafari.sortview.fs.TransferProgress
import java.io.File
import java.util.Collections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Pure-JVM tests for [TransferCoordinator] (replacement for the former global
 * `TransferHub` singleton): backlog & acknowledge ordering, lossless `progress`
 * StateFlow mirroring, and `cancelFromService` / `droppedVersion` / `takeDropped`.
 */
class TransferCoordinatorTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun completedMovesEnterBacklogUntilDrainedAndAcknowledgePreventsDuplicates() = runBlocking {
        // Dispatchers.Unconfined guarantees the coordinator's init collectors subscribe
        // synchronously before the first enqueue (TransferEngine workers still run on IO).
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val coordinator = TransferCoordinator(TransferMessages(), scope)
            assertTrue(coordinator.isIdle())

            val srcDir = tmp.newFolder("src")
            val dstDir = tmp.newFolder("dst")
            val a = File(srcDir, "a.jpg").apply { writeText("hello") }
            val b = File(srcDir, "b.jpg").apply { writeText("world") }

            // Pre-acknowledge 'a' as if a live UI collector observed it.
            coordinator.acknowledge(a.absolutePath, File(dstDir, "a.jpg").absolutePath)

            coordinator.engine.enqueue(a.absolutePath, dstDir.absolutePath)
            coordinator.engine.enqueue(b.absolutePath, dstDir.absolutePath)

            val deadline = System.currentTimeMillis() + 5_000L
            while ((!coordinator.isIdle() || !File(dstDir, "b.jpg").exists()) && System.currentTimeMillis() < deadline) {
                delay(15)
            }
            delay(50)

            val drained = coordinator.drainCompleted()
            assertEquals(1, drained.size)
            assertEquals(b.absolutePath, drained[0].src)
            assertEquals(File(dstDir, "b.jpg").absolutePath, drained[0].newPath)
            assertTrue(coordinator.drainCompleted().isEmpty())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun acknowledgeAfterCompletionRemovesPairAlreadyInBacklog() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val coordinator = TransferCoordinator(TransferMessages(), scope)
            val srcDir = tmp.newFolder("src_post")
            val dstDir = tmp.newFolder("dst_post")
            val f = File(srcDir, "late.jpg").apply { writeText("payload") }
            val dst = File(dstDir, "late.jpg")

            coordinator.engine.enqueue(f.absolutePath, dstDir.absolutePath)

            val deadline = System.currentTimeMillis() + 5_000L
            while ((!coordinator.isIdle() || !dst.exists()) && System.currentTimeMillis() < deadline) {
                delay(15)
            }
            delay(50)

            // Acknowledge AFTER the coordinator's collector already buffered the pair.
            coordinator.acknowledge(f.absolutePath, dst.absolutePath)
            assertTrue(coordinator.drainCompleted().isEmpty())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun progressMirrorsQueueStateAndReturnsToIdle() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val coordinator = TransferCoordinator(TransferMessages(), scope)
            assertEquals(TransferProgress(), coordinator.progress.value)
            assertTrue(coordinator.progress.value.idle)

            val snapshots = Collections.synchronizedList(mutableListOf<TransferProgress>())
            val collector = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                coordinator.progress.collect { snapshots.add(it) }
            }

            val srcDir = tmp.newFolder("src_prog")
            val dstDir = tmp.newFolder("dst_prog")
            val files = (1..6).map { i ->
                File(srcDir, "p$i.bin").apply { writeBytes(ByteArray(4096) { i.toByte() }) }
            }
            files.forEach { coordinator.engine.enqueue(it.absolutePath, dstDir.absolutePath) }

            val deadline = System.currentTimeMillis() + 5_000L
            while ((!coordinator.isIdle() || !coordinator.progress.value.idle) && System.currentTimeMillis() < deadline) {
                delay(15)
            }
            delay(50)
            collector.cancel()

            // Final progress settles back to idle with all files moved.
            assertTrue(coordinator.progress.value.idle)
            assertEquals(0, coordinator.progress.value.queued)
            assertEquals(0, coordinator.progress.value.active)
            assertTrue(files.all { File(dstDir, it.name).exists() })
            // Synchronous unconfined mirroring guarantees non-idle snapshots are recorded.
            assertTrue(
                "Expected progress snapshots to record active/queued work: $snapshots",
                snapshots.any { !it.idle || it.batchTotal > 0 },
            )
            // Verify batchDone arithmetic on TransferProgress directly.
            val mid = TransferProgress(queued = 3, active = 1, batchTotal = 10)
            assertFalse(mid.idle)
            assertEquals(6, mid.batchDone)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun cancelFromServiceBuffersDroppedCountAndBumpsDroppedVersion() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val coordinator = TransferCoordinator(TransferMessages(), scope)
            assertEquals(0, coordinator.droppedVersion.value)
            assertEquals(0, coordinator.takeDropped())
            assertEquals(emptyList<String>(), coordinator.takeDroppedSources())

            // Even an idle cancel publishes a queue-cancel signal for app-level batches not yet
            // admitted to the engine; the dropped count itself remains zero.
            assertEquals(0, coordinator.cancelFromService())
            assertEquals(1, coordinator.droppedVersion.value)
            assertEquals(0, coordinator.takeDropped())
            assertEquals(emptyList<String>(), coordinator.takeDroppedSources())

            val srcDir = tmp.newFolder("src_cancel")
            val dstDir = tmp.newFolder("dst_cancel")
            // Enqueue a tight burst of 300 files so cancelFromService deterministically
            // catches pending entries in the channel before the four IO workers drain them.
            val files = (1..300).map { i ->
                File(srcDir, "c$i.bin").apply { writeText("p$i") }
            }
            val dstPath = dstDir.absolutePath
            for (f in files) {
                coordinator.engine.enqueue(f.absolutePath, dstPath)
            }

            val dropped = coordinator.cancelFromService()
            assertTrue("Expected cancelFromService to drop queued items, got $dropped", dropped > 0)
            assertEquals(2, coordinator.droppedVersion.value)

            // Count and source paths are buffered exactly once for ViewModel reconciliation.
            assertEquals(dropped, coordinator.takeDropped())
            assertEquals(dropped, coordinator.takeDroppedSources().size)
            assertEquals(0, coordinator.takeDropped())
            assertEquals(emptyList<String>(), coordinator.takeDroppedSources())

            val deadline = System.currentTimeMillis() + 5_000L
            while (!coordinator.isIdle() && System.currentTimeMillis() < deadline) {
                delay(15)
            }
            assertTrue(coordinator.isIdle())
        } finally {
            scope.cancel()
        }
    }
}
