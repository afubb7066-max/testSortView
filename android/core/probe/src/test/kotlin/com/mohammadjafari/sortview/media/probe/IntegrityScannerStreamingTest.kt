package com.mohammadjafari.sortview.media.probe

import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class IntegrityScannerStreamingTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun publishesRunningStateAndFindingsBeforeDiscoveryFinishes() = runBlocking {
        val nowMs = 1_800_000_000_000L
        val oldMtime = nowMs - 10L * 60L * 1000L
        val first = corruptFile("first.jpg", oldMtime)
        val second = corruptFile("second.jpg", oldMtime)
        val unsupported = tmp.newFile("opaque.foo").apply {
            writeBytes(ByteArray(32) { (it + 1).toByte() })
            setLastModified(oldMtime)
        }
        val scanner = scanner(clock = { nowMs })
        val firstPathEmitted = CompletableDeferred<Unit>()
        val continueDiscovery = CompletableDeferred<Unit>()

        val scan = async {
            scanner.scanDiscovered { emit ->
                assertTrue("scanner must publish running before enumeration", scanner.state.value.running)
                assertTrue(scanner.state.value.discovering)
                emit(first)
                firstPathEmitted.complete(Unit)
                continueDiscovery.await()
                emit(second)
                emit(unsupported)
            }
        }

        firstPathEmitted.await()
        withTimeout(5_000L) {
            while (scanner.state.value.definitelyCorrupt.none { it.path == first.absolutePath }) {
                delay(10L)
            }
        }
        // A finding is visible while the source is still blocked and has not
        // emitted the second file.
        assertEquals(1, scanner.state.value.definitelyCorrupt.size)
        assertTrue(scanner.state.value.running)
        assertTrue(scanner.state.value.discovering)

        continueDiscovery.complete(Unit)
        val finalState = scan.await()
        assertTrue(finalState.done)
        assertEquals(3, finalState.discovered)
        assertEquals(3, finalState.processed)
        assertEquals(nowMs, finalState.startedAtMs)
        assertEquals(3, finalState.total)
        assertEquals(3, finalState.scanned)
        assertEquals(1, finalState.unsupportedCount)
        assertEquals(setOf(first.absolutePath, second.absolutePath), finalState.definitelyCorrupt.map { it.path }.toSet())
        assertTrue(finalState.suspect.isEmpty())
    }

    @Test
    fun removingFindingSuppressesItsLaterStreamingAndFinalSnapshots() = runBlocking {
        val file = corruptFile("dismissed.jpg", System.currentTimeMillis() - 10L * 60L * 1000L)
        val scanner = scanner(clock = System::currentTimeMillis)
        val findingPublished = CompletableDeferred<Unit>()
        val finishDiscovery = CompletableDeferred<Unit>()
        val scan = async {
            scanner.scanDiscovered { emit ->
                emit(file)
                findingPublished.complete(Unit)
                finishDiscovery.await()
            }
        }

        findingPublished.await()
        withTimeout(5_000L) {
            while (scanner.state.value.definitelyCorrupt.none { it.path == file.absolutePath }) delay(10L)
        }
        scanner.removePaths(setOf(file.absolutePath))
        assertTrue(scanner.state.value.definitelyCorrupt.isEmpty())

        finishDiscovery.complete(Unit)
        val finalState = scan.await()
        assertTrue(finalState.done)
        assertTrue("dismissed paths must not reappear in the terminal snapshot", finalState.definitelyCorrupt.isEmpty())
    }

    @Test
    fun environmentalPauseSurvivesScanStartAndManualResumeUntilConstraintsClear() = runBlocking {
        val file = corruptFile("paused.jpg", System.currentTimeMillis() - 10L * 60L * 1000L)
        val scanner = scanner(clock = System::currentTimeMillis)
        scanner.setPausedByConstraints(true)

        val scan = async {
            scanner.scanDiscovered { emit -> emit(file) }
        }
        withTimeout(5_000L) {
            while (!scanner.state.value.running || !scanner.state.value.paused) delay(10L)
        }
        assertFalse(scanner.state.value.done)

        scanner.resume()
        assertTrue("manual resume must not override an active system constraint", scanner.state.value.paused)
        scanner.pause()
        scanner.setPausedByConstraints(false)
        assertTrue("clearing constraints must not override a manual pause", scanner.state.value.paused)
        scanner.resume()

        val finalState = scan.await()
        assertTrue(finalState.done)
        assertFalse(finalState.paused)
    }

    @Test
    fun recentWriteIsMeasuredAgainstClockWhenCandidateIsReached() = runBlocking {
        val scanStart = 1_800_000_000_000L
        val now = AtomicLong(scanStart)
        val oldCorrupt = corruptFile("old.jpg", scanStart - 30L * 60L * 1000L)
        val recentWrite = tmp.newFile("recent.mp4").apply {
            writeBytes(ByteArray(0))
            setLastModified(scanStart + 9L * 60L * 1000L + 30_000L)
        }
        val scanner = scanner(clock = now::get)

        val finalState = scanner.scanDiscovered { emit ->
            emit(oldCorrupt)
            // Simulate a long folder walk: a file modified after scan start
            // is now only 30 seconds old when the scanner reaches it.
            now.set(scanStart + 10L * 60L * 1000L)
            emit(recentWrite)
        }

        assertEquals(1, finalState.deferredCount)
        assertEquals(2, finalState.discovered)
        assertEquals(2, finalState.processed)
        assertEquals(1, finalState.total)
        assertEquals(1, finalState.scanned)
        assertEquals(listOf(oldCorrupt.absolutePath), finalState.definitelyCorrupt.map { it.path })
    }

    @Test
    fun fileChangedDuringProbeIsCountedAsDeferredNotCorrupt() = runBlocking {
        val nowMs = 1_800_000_000_000L
        val file = tmp.newFile("changing.mp3").apply {
            writeBytes(byteArrayOf(0x49, 0x44, 0x33) + ByteArray(32) { 1 })
            setLastModified(nowMs - 10L * 60L * 1000L)
        }
        val mutatingPlatform = object : PlatformProbeDelegate {
            override fun probeImage(file: File, depth: ProbeDepth) = ImagePlatformOutcome(ok = true)
            override fun probeVideo(file: File, depth: ProbeDepth) = MediaPlatformOutcome(ok = true)
            override fun probeAudio(file: File): MediaPlatformOutcome {
                file.appendBytes(byteArrayOf(1))
                return MediaPlatformOutcome(ok = true)
            }
            override fun probePdf(file: File) = PdfPlatformOutcome.OK
        }
        val scanner = IntegrityScanner(
            fileProbe = FileProbe(platform = mutatingPlatform, cache = null),
            ioDispatcher = Dispatchers.IO,
            parallelism = 1,
            clockMs = { nowMs },
        )

        val finalState = scanner.scan(listOf(file.absolutePath))

        assertEquals(1, finalState.deferredCount)
        assertEquals(1, finalState.discovered)
        assertEquals(1, finalState.processed)
        assertEquals(0, finalState.total)
        assertEquals(0, finalState.scanned)
        assertTrue(finalState.definitelyCorrupt.isEmpty())
        assertTrue(finalState.suspect.isEmpty())
    }

    private fun scanner(clock: () -> Long) = IntegrityScanner(
        fileProbe = FileProbe(platform = NoOpPlatformProbeDelegate, cache = null),
        ioDispatcher = Dispatchers.IO,
        parallelism = 2,
        clockMs = clock,
    )

    private fun corruptFile(name: String, modifiedAt: Long): File = tmp.newFile(name).apply {
        writeBytes(ByteArray(0))
        setLastModified(modifiedAt)
    }
}
