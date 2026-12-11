package com.mohammadjafari.sortview.integrity

import com.mohammadjafari.sortview.media.probe.FileProbe
import com.mohammadjafari.sortview.media.probe.IntegrityScanner
import com.mohammadjafari.sortview.media.probe.InMemoryProbeCacheStorage
import com.mohammadjafari.sortview.media.probe.ProbeCache
import com.mohammadjafari.sortview.scan.FileMeta
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FeedQualityProbeCoordinatorTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun requestedQuickScanPublishesProgressAndMakesFreshCachedResultAvailable() = runBlocking {
        val mediaFile = File(temporaryFolder.root, "quality-sample.bin").apply {
            writeBytes(ByteArray(1_024) { it.toByte() })
            setLastModified(System.currentTimeMillis() - IntegrityScanner.RECENT_MODIFICATION_WINDOW_MS - 5_000L)
        }
        val cache = ProbeCache(InMemoryProbeCacheStorage())
        val scanner = IntegrityScanner(fileProbe = FileProbe(cache = cache), cache = cache, parallelism = 1)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val coordinator = FeedQualityProbeCoordinator(scope, scanner, cache)
        try {
            coordinator.request(listOf(mediaFile.path), TEST_VOLUME)
            val finished = withTimeout(5_000L) { scanner.state.first { it.done } }
            val metadata = FileMeta.read(mediaFile) ?: error("test file metadata unavailable")
            val results = coordinator.readCachedResults(
                filePaths = listOf(mediaFile.path),
                fileMetadata = mapOf(mediaFile.path to metadata),
                volumeId = TEST_VOLUME,
            )

            assertTrue(finished.scanned > 0)
            assertTrue(coordinator.isCompleteFor(listOf(mediaFile.path), TEST_VOLUME))
            assertEquals(finished, coordinator.stateFor(listOf(mediaFile.path), TEST_VOLUME))
            assertTrue(results.containsKey(mediaFile.path))
        } finally {
            scope.cancel()
        }
    }

    companion object {
        private const val TEST_VOLUME = "quality-volume"
    }
}
