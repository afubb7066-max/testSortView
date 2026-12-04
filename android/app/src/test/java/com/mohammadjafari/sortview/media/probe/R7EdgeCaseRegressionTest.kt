package com.mohammadjafari.sortview.media.probe

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * R7 regression tests covering:
 * - Encrypted Office OLE2 files (.docx/.xlsx/.pptx) -> UNSUPPORTED (never DEFINITELY_CORRUPT)
 * - Legacy OLE2 (.doc) -> UNSUPPORTED and OLE2 renamed as .jpg -> WRONG_EXTENSION
 * - JPEG without EOI (FF D9) -> DEFINITELY_CORRUPT / TRUNCATED_JPEG vs valid & Motion Photo JPEG -> OK
 * - MP4 with Samsung SEFT / non-ASCII trailer after moov -> OK
 * - FLAC with leading ID3v2 tag -> WRONG_EXTENSION (healthy, never corrupt)
 */
class R7EdgeCaseRegressionTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val probe = FileProbe(platform = NoOpPlatformProbeDelegate, cache = null)

    @Test
    fun encryptedOfficeOle2UnderZipExtensionsReturnsUnsupportedInQuickAndDeep() {
        val olePayload = buildOle2Stub()
        for (ext in listOf("docx", "xlsx", "pptx", "zip")) {
            val f = tmp.newFile("encrypted.$ext").apply { writeBytes(olePayload) }
            val quick = probe.probe(f, ProbeDepth.QUICK)
            val deep = probe.probe(f, ProbeDepth.DEEP)
            assertEquals("quick .$ext", IntegrityStatus.UNSUPPORTED, quick.status)
            assertEquals("quick .$ext format", "ole", quick.detectedFormat)
            assertEquals("deep .$ext", IntegrityStatus.UNSUPPORTED, deep.status)
            assertEquals("deep .$ext format", "ole", deep.detectedFormat)
        }
    }

    @Test
    fun legacyOleDocIsUnsupportedAndOleRenamedAsJpgIsWrongExtension() {
        val olePayload = buildOle2Stub()
        val legacyDoc = tmp.newFile("legacy.doc").apply { writeBytes(olePayload) }
        val docRes = probe.probe(legacyDoc, ProbeDepth.QUICK)
        assertEquals(IntegrityStatus.UNSUPPORTED, docRes.status)
        assertEquals("ole", docRes.detectedFormat)

        val oleAsJpg = tmp.newFile("misnamed.jpg").apply { writeBytes(olePayload) }
        val jpgRes = probe.probe(oleAsJpg, ProbeDepth.QUICK)
        assertEquals(IntegrityStatus.WRONG_EXTENSION, jpgRes.status)
        assertEquals("ole", jpgRes.detectedFormat)
    }

    @Test
    fun jpegWithoutEoiIsTruncatedWhileValidAndMotionPhotoJpegAreOk() {
        // Minimal valid JPEG header: SOI + APP0 (16B) + SOS (8B) + entropy payload (no FF D9).
        val jpegNoEoi = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(),
            0xFF.toByte(), 0xE0.toByte(), 0x00, 0x08, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01,
            0xFF.toByte(), 0xDA.toByte(), 0x00, 0x06, 0x01, 0x01, 0x00, 0x3F,
            0x11, 0x22, 0x33, 0x44, 0x55, 0x66,
        )
        val truncatedFile = tmp.newFile("no_eoi.jpg").apply { writeBytes(jpegNoEoi) }
        val truncRes = probe.probe(truncatedFile, ProbeDepth.QUICK)
        assertEquals(IntegrityStatus.DEFINITELY_CORRUPT, truncRes.status)
        assertEquals(ProbeReason.TRUNCATED_JPEG, truncRes.reason)

        val validJpeg = tmp.newFile("valid.jpg").apply {
            writeBytes(jpegNoEoi + byteArrayOf(0xFF.toByte(), 0xD9.toByte()))
        }
        assertEquals(IntegrityStatus.OK, probe.probe(validJpeg, ProbeDepth.QUICK).status)

        val motionPhoto = tmp.newFile("motion_photo.jpg").apply {
            writeBytes(
                jpegNoEoi + byteArrayOf(0xFF.toByte(), 0xD9.toByte()) +
                    "MotionPhoto_Data".toByteArray(Charsets.US_ASCII) + ByteArray(64) { 0x5A },
            )
        }
        assertEquals(IntegrityStatus.OK, probe.probe(motionPhoto, ProbeDepth.QUICK).status)
    }

    @Test
    fun mp4WithSamsungSeftTrailerAfterMoovIsHealthy() {
        val ftyp = mp4Box("ftyp", "mp42\u0000\u0000\u0000\u0000mp42isom".toByteArray(Charsets.US_ASCII))
        val mdat = mp4Box("mdat", ByteArray(48) { 0x22 })
        val moov = mp4Box("moov", ByteArray(32) { 0x33 })
        // Samsung SEFT camera trailer containing non-ASCII binary header + "SEFT" footer.
        val samsungTrailer = byteArrayOf(
            0x00, 0x00, 0x00, 0x10, 0x89.toByte(), 0xAB.toByte(), 0xCD.toByte(), 0xEF.toByte(),
        ) + "Samsung_SEF_DataSEFT".toByteArray(Charsets.US_ASCII)

        val f = tmp.newFile("samsung_seft.mp4").apply {
            writeBytes(ftyp + mdat + moov + samsungTrailer)
        }
        assertEquals(IntegrityStatus.OK, probe.probe(f, ProbeDepth.QUICK).status)
        assertEquals(IntegrityStatus.OK, probe.probe(f, ProbeDepth.DEEP).status)
    }

    @Test
    fun flacWithLeadingId3TagIsNeverMarkedCorrupt() {
        val id3Header = byteArrayOf(
            'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(),
            0x03, 0x00, 0x00, 0x00, 0x00, 0x00, 0x10,
        ) + ByteArray(16) { 0x20 }
        val flacBody = "fLaC".toByteArray(Charsets.US_ASCII) + ByteArray(64) { 0x11 }
        val f = tmp.newFile("tagged_id3.flac").apply { writeBytes(id3Header + flacBody) }

        val quick = probe.probe(f, ProbeDepth.QUICK)
        val deep = probe.probe(f, ProbeDepth.DEEP)
        assertEquals(IntegrityStatus.WRONG_EXTENSION, quick.status)
        assertEquals(IntegrityStatus.WRONG_EXTENSION, deep.status)
    }

    @Test
    fun bmpWithWrongBfSizeIsHealthyAndTruncatedPixelsIsMaxSuspect() {
        // Valid 2x2 24-bit BI_RGB BMP (each row = 8 bytes padded -> 16 pixel bytes + 54 header = 70 bytes)
        // with deliberately bogus oversized bfSize = 999_999.
        val validWithBogusBfSize = buildBmp24(width = 2, height = 2, bfSize = 999_999, pixelBytes = 16)
        val okBmp = tmp.newFile("bogus_bfsize.bmp").apply { writeBytes(validWithBogusBfSize) }
        assertEquals(IntegrityStatus.OK, probe.probe(okBmp, ProbeDepth.QUICK).status)

        // Truncated uncompressed pixel payload (only 8 of 16 pixel bytes) -> max SUSPECT, never DEFINITELY_CORRUPT.
        val truncPixels = buildBmp24(width = 2, height = 2, bfSize = 70, pixelBytes = 8)
        val suspectBmp = tmp.newFile("trunc_pixels.bmp").apply { writeBytes(truncPixels) }
        assertEquals(IntegrityStatus.SUSPECT, probe.probe(suspectBmp, ProbeDepth.QUICK).status)

        // Truncated DIB header (< 26 bytes) -> DEFINITELY_CORRUPT.
        val tinyBmp = tmp.newFile("tiny_hdr.bmp").apply { writeBytes("BM".toByteArray() + ByteArray(14) { 1 }) }
        assertEquals(IntegrityStatus.DEFINITELY_CORRUPT, probe.probe(tinyBmp, ProbeDepth.QUICK).status)
    }

    @Test
    fun jpegMissingEoiDowngradesToSuspectWhenApi28DecoderConfirmsCompleteImage() {
        val jpegNoEoi = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(),
            0xFF.toByte(), 0xE0.toByte(), 0x00, 0x08, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01,
            0xFF.toByte(), 0xDA.toByte(), 0x00, 0x06, 0x01, 0x01, 0x00, 0x3F,
            0x11, 0x22, 0x33, 0x44, 0x55, 0x66,
        )
        val noEoiFile = tmp.newFile("missing_eoi_only.jpg").apply { writeBytes(jpegNoEoi) }

        // API 28+ ImageDecoder completes with partial == false -> SUSPECT (not DEFINITELY_CORRUPT).
        val completeApi28 = FileProbe(
            platform = fakeImageDelegate(
                ImagePlatformOutcome(ok = true, width = 600, height = 600, partialOrFailed = false, checkedCompleteDecode = true),
            ),
        )
        val downgraded = completeApi28.probe(noEoiFile, ProbeDepth.QUICK)
        assertEquals(IntegrityStatus.SUSPECT, downgraded.status)
        assertEquals(ProbeReason.TRUNCATED_JPEG, downgraded.reason)
        assertEquals(600, downgraded.width)

        // API 28+ ImageDecoder reports partial/failed decode -> stays DEFINITELY_CORRUPT.
        val partialApi28 = FileProbe(
            platform = fakeImageDelegate(
                ImagePlatformOutcome(ok = false, width = 600, height = 600, partialOrFailed = true, checkedCompleteDecode = true),
            ),
        )
        assertEquals(IntegrityStatus.DEFINITELY_CORRUPT, partialApi28.probe(noEoiFile, ProbeDepth.QUICK).status)

        // API 26-27 (checkedCompleteDecode == false) -> keeps DEFINITELY_CORRUPT.
        val api26Fallback = FileProbe(
            platform = fakeImageDelegate(
                ImagePlatformOutcome(ok = true, width = 600, height = 600, partialOrFailed = false, checkedCompleteDecode = false),
            ),
        )
        assertEquals(IntegrityStatus.DEFINITELY_CORRUPT, api26Fallback.probe(noEoiFile, ProbeDepth.QUICK).status)

        // Broken header (truncated BEFORE SOS) -> ALWAYS DEFINITELY_CORRUPT even if decoder claims ok.
        val brokenHeader = tmp.newFile("broken_hdr.jpg").apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x20, 0x4A, 0x46))
        }
        assertEquals(IntegrityStatus.DEFINITELY_CORRUPT, completeApi28.probe(brokenHeader, ProbeDepth.QUICK).status)
    }

    @Test
    fun deepVideoFrameFailureAndDeepPdfPageFailureStaySuspectNeverDefinitelyCorrupt() {
        val failingDeepPlatform = object : PlatformProbeDelegate {
            override fun probeImage(file: java.io.File, depth: ProbeDepth) = ImagePlatformOutcome(ok = true)
            override fun probeVideo(file: java.io.File, depth: ProbeDepth) =
                if (depth == ProbeDepth.DEEP) {
                    MediaPlatformOutcome(ok = false, reason = ProbeReason.DECODE_FAILED)
                } else {
                    MediaPlatformOutcome(ok = true, durationMs = 5_000L)
                }
            override fun probeAudio(file: java.io.File) = MediaPlatformOutcome(ok = true)
            override fun probePdf(file: java.io.File) = PdfPlatformOutcome.OK
            override fun probePdf(file: java.io.File, depth: ProbeDepth) =
                if (depth == ProbeDepth.DEEP) PdfPlatformOutcome.RENDER_FAILED else PdfPlatformOutcome.OK
        }
        val deepProbe = FileProbe(platform = failingDeepPlatform)

        val mp4 = tmp.newFile("sample.mp4").apply {
            writeBytes(
                mp4Box("ftyp", "mp42\u0000\u0000\u0000\u0000mp42isom".toByteArray(Charsets.US_ASCII)) +
                    mp4Box("moov", ByteArray(24) { 0x11 }),
            )
        }
        assertEquals(IntegrityStatus.OK, deepProbe.probe(mp4, ProbeDepth.QUICK).status)
        assertEquals(IntegrityStatus.SUSPECT, deepProbe.probe(mp4, ProbeDepth.DEEP).status)

        val pdf = tmp.newFile("sample.pdf").apply {
            writeBytes("%PDF-1.7\n1 0 obj\n<<>>\nendobj\n%%EOF\n".toByteArray(Charsets.US_ASCII))
        }
        assertEquals(IntegrityStatus.OK, deepProbe.probe(pdf, ProbeDepth.QUICK).status)
        assertEquals(IntegrityStatus.SUSPECT, deepProbe.probe(pdf, ProbeDepth.DEEP).status)
    }

    private fun fakeImageDelegate(outcome: ImagePlatformOutcome) = object : PlatformProbeDelegate {
        override fun probeImage(file: java.io.File, depth: ProbeDepth) = outcome
        override fun probeVideo(file: java.io.File, depth: ProbeDepth) = MediaPlatformOutcome(ok = true)
        override fun probeAudio(file: java.io.File) = MediaPlatformOutcome(ok = true)
        override fun probePdf(file: java.io.File) = PdfPlatformOutcome.OK
    }

    private fun buildBmp24(width: Int, height: Int, bfSize: Int, pixelBytes: Int): ByteArray {
        val bb = ByteBuffer.allocate(54 + pixelBytes).order(ByteOrder.LITTLE_ENDIAN)
        // BITMAPFILEHEADER (14 bytes)
        bb.put('B'.code.toByte()).put('M'.code.toByte())
        bb.putInt(bfSize)
        bb.putShort(0).putShort(0)
        bb.putInt(54) // bfOffBits
        // BITMAPINFOHEADER (40 bytes)
        bb.putInt(40) // dibSize
        bb.putInt(width).putInt(height)
        bb.putShort(1) // planes
        bb.putShort(24) // bitCount
        bb.putInt(0) // BI_RGB
        bb.putInt(pixelBytes)
        bb.putInt(2835).putInt(2835).putInt(0).putInt(0)
        bb.put(ByteArray(pixelBytes) { 0x55 })
        return bb.array()
    }

    private fun buildOle2Stub(): ByteArray {
        val oleMagic = byteArrayOf(
            0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(),
            0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte(),
        )
        return oleMagic + ByteArray(504) { 0x00 }
    }

    private fun mp4Box(type: String, payload: ByteArray): ByteArray {
        val bb = ByteBuffer.allocate(8 + payload.size).order(ByteOrder.BIG_ENDIAN)
        bb.putInt(8 + payload.size)
        bb.put(type.toByteArray(Charsets.US_ASCII))
        bb.put(payload)
        return bb.array()
    }
}
