package com.mohammadjafari.sortview.ui

import com.mohammadjafari.sortview.integrity.AutoQuickScanCoordinator
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.data.FeedPrefs
import com.mohammadjafari.sortview.media.groupForExtension
import com.mohammadjafari.sortview.media.probe.FileProbe
import com.mohammadjafari.sortview.media.probe.IntegrityScanner
import com.mohammadjafari.sortview.media.probe.NoOpPlatformProbeDelegate
import com.mohammadjafari.sortview.media.probe.ProbeCache
import com.mohammadjafari.sortview.media.probe.ProbeDepth
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AutoQuickScanCoordinatorTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `background quick scan waits for opt in and completed folder listing`() = runBlocking {
        val nowMs = 1_800_000_000_000L
        val folder = tmp.newFolder("source")
        val corrupt = File(folder, "broken.jpg").apply {
            writeBytes(ByteArray(0))
            setLastModified(nowMs - 10L * 60L * 1000L)
        }
        val state = MutableStateFlow(
            SortUiState(
                candidateFolder = folder.absolutePath,
                files = listOf(SortFile(corrupt.absolutePath, corrupt.name, groupForExtension("jpg"))),
            ),
        )
        val prefs = MutableStateFlow(FeedPrefs())
        val scanner = IntegrityScanner(
            fileProbe = FileProbe(platform = NoOpPlatformProbeDelegate, cache = ProbeCache()),
            ioDispatcher = Dispatchers.IO,
            parallelism = 1,
            clockMs = { nowMs },
        )
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        val coordinator = AutoQuickScanCoordinator(scope, state, prefs, scanner)
        try {
            coordinator.onScanStarted(folder.absolutePath)
            coordinator.onListingReady(folder.absolutePath)
            delay(50L)
            assertFalse("the default-off preference must not start a scan", scanner.state.value.running)
            assertFalse(scanner.state.value.done)

            prefs.value = prefs.value.copy(autoQuickScanEnabled = true)
            val finalState = withTimeout(5_000L) { coordinator.scanState.first { it.done } }

            assertEquals(ProbeDepth.QUICK, finalState.depth)
            assertEquals(1, finalState.scanned)
            assertEquals(listOf(corrupt.absolutePath), finalState.definitelyCorrupt.map { it.path })
            assertTrue(finalState.done)
        } finally {
            scope.cancel()
        }
    }
}
