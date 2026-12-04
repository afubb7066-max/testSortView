package com.mohammadjafari.sortview.media.probe

import com.mohammadjafari.sortview.data.integrity.IntegrityIgnoreStore
import com.mohammadjafari.sortview.data.integrity.createDiskProbeCache
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Pure JVM tests for [FileProbe] anti-false-positive rules (R7), [ProbeCache]
 * invalidation/recovery, [IntegrityIgnoreStore], and [IntegrityScanner] (S20/S23/S24/S25).
 */
class FileProbeAndScannerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun decoderFailureAloneProducesSuspectNeverDefinitelyCorrupt() {
        val failingPlatform = object : PlatformProbeDelegate {
            override fun probeImage(file: File, depth: ProbeDepth) =
                ImagePlatformOutcome(ok = false, partialOrFailed = true)
            override fun probeVideo(file: File, depth: ProbeDepth) =
                MediaPlatformOutcome(ok = false, reason = ProbeReason.DECODE_FAILED)
            override fun probeAudio(file: File) =
                MediaPlatformOutcome(ok = false, reason = ProbeReason.DECODE_FAILED)
            override fun probePdf(file: File) = PdfPlatformOutcome.PASSWORD_PROTECTED
        }
        val probe = FileProbe(platform = failingPlatform, cache = null)

        val validJpg = tmp.newFile("photo.jpg").apply { writeBytes(WalkersAndSnifferTest.buildMinimalJpeg()) }
        val jpgRes = probe.probe(validJpg, ProbeDepth.QUICK)
        assertEquals(IntegrityStatus.SUSPECT, jpgRes.status)
        assertEquals(ProbeReason.DECODE_FAILED, jpgRes.reason)

        val validMp4 = tmp.newFile("clip.mp4").apply { writeBytes(WalkersAndSnifferTest.buildValidMp4(false)) }
        val mp4Res = probe.probe(validMp4, ProbeDepth.QUICK)
        assertEquals(IntegrityStatus.SUSPECT, mp4Res.status)

        // Password-protected PDF -> UNSUPPORTED (never corrupt!)
        val protectedPdf = tmp.newFile("locked.pdf").apply {
            writeBytes("%PDF-1.7\n1 0 obj<<>>endobj\n%%EOF\n".toByteArray())
        }
        val pdfRes = probe.probe(protectedPdf, ProbeDepth.QUICK)
        assertEquals(IntegrityStatus.UNSUPPORTED, pdfRes.status)
        assertEquals(ProbeReason.PASSWORD_PROTECTED_PDF, pdfRes.reason)

        // Valid HEIC with failing platform decoder -> SUSPECT (never DEFINITELY_CORRUPT!)
        val heic = tmp.newFile("iphone.heic").apply {
            writeBytes(
                byteArrayOf(0, 0, 0, 24) + "ftypheic\u0000\u0000\u0000\u0000mif1heic".toByteArray() +
                    byteArrayOf(0, 0, 0, 16) + "meta\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000".toByteArray() +
                    byteArrayOf(0, 0, 0, 16) + "mdat\u0001\u0002\u0003\u0004\u0005\u0006\u0007\u0008".toByteArray(),
            )
        }
        val heicRes = probe.probe(heic, ProbeDepth.QUICK)
        assertEquals(IntegrityStatus.SUSPECT, heicRes.status)

        // RAW DNG -> UNSUPPORTED (never corrupt!)
        val rawDng = tmp.newFile("photo.dng").apply {
            writeBytes(byteArrayOf(0x49, 0x49, 0x2A, 0x00, 0x08, 0x00, 0x00, 0x00) + ByteArray(32) { 1 })
        }
        val dngRes = probe.probe(rawDng, ProbeDepth.QUICK)
        assertEquals(IntegrityStatus.UNSUPPORTED, dngRes.status)
    }

    @Test
    fun probeCacheHitsPersistsInvalidatesAndRecoversFromCorruptJson() {
        val cacheFile = File(tmp.root, "probe_cache.json")
        val cache1 = createDiskProbeCache(cacheFile)
        val file = tmp.newFile("sample.jpg").apply { writeBytes(WalkersAndSnifferTest.buildMinimalJpeg()) }

        var platformCalls = 0
        val countingPlatform = object : PlatformProbeDelegate {
            override fun probeImage(file: File, depth: ProbeDepth): ImagePlatformOutcome {
                platformCalls++
                return ImagePlatformOutcome(ok = true, width = 100, height = 80)
            }
            override fun probeVideo(file: File, depth: ProbeDepth) = MediaPlatformOutcome(ok = true)
            override fun probeAudio(file: File) = MediaPlatformOutcome(ok = true)
            override fun probePdf(file: File) = PdfPlatformOutcome.OK
        }
        val probe1 = FileProbe(platform = countingPlatform, cache = cache1)
        val r1 = probe1.probe(file, ProbeDepth.QUICK, volumeId = "volA")
        assertEquals(IntegrityStatus.OK, r1.status)
        assertEquals(100, r1.width)
        assertEquals(1, platformCalls)

        // Second call with identical file + volumeId + depth hits cache
        val r2 = probe1.probe(file, ProbeDepth.QUICK, volumeId = "volA")
        assertEquals(100, r2.width)
        assertEquals(1, platformCalls)

        // Different volumeId or depth misses cache
        probe1.probe(file, ProbeDepth.DEEP, volumeId = "volA")
        assertEquals(2, platformCalls)
        probe1.probe(file, ProbeDepth.QUICK, volumeId = "volB")
        assertEquals(3, platformCalls)

        // Flush + reload from disk
        cache1.flush()
        val cache2 = createDiskProbeCache(cacheFile)
        val probe2 = FileProbe(platform = countingPlatform, cache = cache2)
        probe2.probe(file, ProbeDepth.QUICK, volumeId = "volA")
        assertEquals(3, platformCalls)

        // Modify file -> automatic cache invalidation
        file.writeBytes(ByteArray(0))
        val r3 = probe2.probe(file, ProbeDepth.QUICK, volumeId = "volA")
        assertEquals(IntegrityStatus.DEFINITELY_CORRUPT, r3.status)

        // Corrupt cache file on disk -> safely treated as miss
        cacheFile.writeText("{not valid json!!!")
        val cache3 = createDiskProbeCache(cacheFile)
        val key = cache3.keyFor("volA", file.canonicalPath, 0L, file.lastModified(), ProbeDepth.QUICK)
        assertNull(cache3.get(key))
    }

    @Test
    fun ignoreStorePersistsAndInvalidatesWhenFileChanges() {
        val storeFile = File(tmp.root, "integrity_ignore.json")
        val target = tmp.newFile("weird.jpg").apply { writeBytes(ByteArray(0)) }

        val store1 = IntegrityIgnoreStore(storeFile)
        assertFalse(store1.isIgnored(target))
        store1.ignore(target)
        assertTrue(store1.isIgnored(target))
        assertEquals(1, store1.count())

        // Reload in a fresh store instance
        val store2 = IntegrityIgnoreStore(storeFile)
        assertTrue(store2.isIgnored(target))

        // Rewrite file with different size -> old ignore key no longer matches
        target.writeBytes(byteArrayOf(1, 2, 3, 4, 5))
        assertFalse(store2.isIgnored(target))
    }

    @Test
    fun scannerFindsCorruptSeparatesWrongExtSkipsIgnoredAndDefersRecentOrPart() = runBlocking {
        val nowMs = 1_700_000_000_000L
        val oldMtime = nowMs - 10L * 60L * 1000L // 10 min ago

        val healthyJpg = tmp.newFile("ok.jpg").apply {
            writeBytes(WalkersAndSnifferTest.buildMinimalJpeg())
            setLastModified(oldMtime)
        }
        val emptyCorrupt = tmp.newFile("broken.jpg").apply {
            writeBytes(ByteArray(0))
            setLastModified(oldMtime)
        }
        val ignoredCorrupt = tmp.newFile("ignored.jpg").apply {
            writeBytes(ByteArray(0))
            setLastModified(oldMtime)
        }
        val wrongExtPng = tmp.newFile("actually_png.jpg").apply {
            writeBytes(WalkersAndSnifferTest.buildMinimalPng(false))
            setLastModified(oldMtime)
        }
        val suspectPdf = tmp.newFile("no_eof.pdf").apply {
            writeBytes("%PDF-1.7\n1 0 obj<<>>endobj\n".toByteArray())
            setLastModified(oldMtime)
        }
        val downloadingPart = tmp.newFile("movie.mp4.part").apply {
            writeBytes(ByteArray(0))
            setLastModified(oldMtime)
        }
        val recentWrite = tmp.newFile("fresh.mp4").apply {
            writeBytes(ByteArray(0))
            setLastModified(nowMs - 30_000L) // 30 seconds ago (< 2 min window)
        }

        val ignoreStore = IntegrityIgnoreStore(File(tmp.root, "ignore.json")).apply {
            ignore(ignoredCorrupt)
        }
        val cache = createDiskProbeCache(File(tmp.root, "cache.json"))
        val scanner = IntegrityScanner(
            fileProbe = FileProbe(platform = NoOpPlatformProbeDelegate, cache = cache),
            ignoreStore = ignoreStore,
            cache = cache,
            clockMs = { nowMs },
        )

        val allPaths = listOf(
            healthyJpg, emptyCorrupt, ignoredCorrupt, wrongExtPng,
            suspectPdf, downloadingPart, recentWrite,
        ).map { it.absolutePath }

        val finalState = scanner.scan(allPaths, ProbeDepth.QUICK)
        assertTrue(finalState.done)
        assertFalse(finalState.running)
        assertEquals(2, finalState.deferredCount) // .part + recentWrite
        assertEquals(1, finalState.ignoredCount) // ignoredCorrupt
        assertEquals(4, finalState.total) // healthy + emptyCorrupt + wrongExtPng + suspectPdf
        assertEquals(4, finalState.scanned)
        assertEquals(listOf(emptyCorrupt.absolutePath), finalState.definitelyCorrupt.map { it.path })
        assertEquals(listOf(suspectPdf.absolutePath), finalState.suspect.map { it.path })
        assertEquals(listOf(wrongExtPng.absolutePath), finalState.wrongExtension.map { it.path })

        // Removing moved paths updates StateFlow immediately
        scanner.removePaths(setOf(emptyCorrupt.absolutePath))
        assertTrue(scanner.state.value.definitelyCorrupt.isEmpty())
        assertNotNull(scanner.state.value.suspect.firstOrNull())
    }
}
