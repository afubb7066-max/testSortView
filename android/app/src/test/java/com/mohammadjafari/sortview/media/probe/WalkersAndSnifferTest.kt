package com.mohammadjafari.sortview.media.probe

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Pure JVM tests for [Sniffer], [JpegWalker], [PngWalker], [RiffWalker],
 * [Mp4AtomWalker], [ZipTailReader], and [PdfStructureWalker] (S21/S22/R7).
 */
class WalkersAndSnifferTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val probe = FileProbe(platform = NoOpPlatformProbeDelegate, cache = null)

    @Test
    fun zeroByteKnownMediaIsDefinitelyCorrupt_butNomediaAndUnknownAreUnsupported() {
        val emptyJpg = probe.probeSource(ByteArrayProbeSource(ByteArray(0)), "jpg")
        assertEquals(IntegrityStatus.DEFINITELY_CORRUPT, emptyJpg.status)
        assertEquals(ProbeReason.ZERO_BYTES, emptyJpg.reason)

        val emptyMp4 = probe.probeSource(ByteArrayProbeSource(ByteArray(0)), "mp4")
        assertEquals(IntegrityStatus.DEFINITELY_CORRUPT, emptyMp4.status)

        val nomedia = probe.probeSource(ByteArrayProbeSource(ByteArray(0)), "nomedia")
        assertEquals(IntegrityStatus.UNSUPPORTED, nomedia.status)

        val unknown = probe.probeSource(ByteArrayProbeSource(ByteArray(0)), "customext")
        assertEquals(IntegrityStatus.UNSUPPORTED, unknown.status)
    }

    @Test
    fun allZeroHeaderInKnownBinaryIsDefinitelyCorrupt() {
        val zeros = ByteArray(4096)
        val res = probe.probeSource(ByteArrayProbeSource(zeros), "mp4")
        assertEquals(IntegrityStatus.DEFINITELY_CORRUPT, res.status)
        assertEquals(ProbeReason.ALL_ZERO_HEADER, res.reason)
    }

    @Test
    fun htmlErrorPageSavedAsJpgIsDefinitelyCorrupt() {
        val html = "<!DOCTYPE html><html><body>404 Not Found</body></html>".toByteArray()
        val res = probe.probeSource(ByteArrayProbeSource(html), "jpg")
        assertEquals(IntegrityStatus.DEFINITELY_CORRUPT, res.status)
        assertEquals(ProbeReason.HTML_OR_TEXT_IN_BINARY, res.reason)
    }

    @Test
    fun validPngSavedWithJpgExtensionIsWrongExtensionNotCorrupt() {
        val pngBytes = buildMinimalPng(corruptCrc = false)
        val res = probe.probeSource(ByteArrayProbeSource(pngBytes), "jpg")
        assertEquals(IntegrityStatus.WRONG_EXTENSION, res.status)
        assertEquals("png", res.detectedFormat)
    }

    @Test
    fun jpegValid_motionPhotoWithTrailingMp4_andTruncated() {
        val validJpeg = buildMinimalJpeg()
        assertEquals(
            IntegrityStatus.OK,
            probe.probeSource(ByteArrayProbeSource(validJpeg), "jpg").status,
        )

        // Motion Photo: valid JPEG ending in FF D9 followed by embedded MP4 bytes -> MUST stay OK!
        val motionPhoto = validJpeg + buildValidMp4(moovAtEnd = false)
        assertEquals(
            IntegrityStatus.OK,
            probe.probeSource(ByteArrayProbeSource(motionPhoto), "jpg").status,
        )

        // Truncated JPEG (missing EOI FF D9) -> DEFINITELY_CORRUPT
        val truncated = validJpeg.copyOf(validJpeg.size - 2)
        val truncRes = probe.probeSource(ByteArrayProbeSource(truncated), "jpg")
        assertEquals(IntegrityStatus.DEFINITELY_CORRUPT, truncRes.status)
        assertEquals(ProbeReason.TRUNCATED_JPEG, truncRes.reason)
    }

    @Test
    fun pngValid_missingIend_andBadCrcInDeepOnly() {
        val goodPng = buildMinimalPng(corruptCrc = false)
        assertEquals(
            IntegrityStatus.OK,
            probe.probeSource(ByteArrayProbeSource(goodPng), "png", depth = ProbeDepth.QUICK).status,
        )
        assertEquals(
            IntegrityStatus.OK,
            probe.probeSource(ByteArrayProbeSource(goodPng), "png", depth = ProbeDepth.DEEP).status,
        )

        // Truncate off the IEND chunk -> DEFINITELY_CORRUPT
        val noIend = goodPng.copyOf(goodPng.size - 12)
        val noIendRes = probe.probeSource(ByteArrayProbeSource(noIend), "png")
        assertEquals(IntegrityStatus.DEFINITELY_CORRUPT, noIendRes.status)
        assertEquals(ProbeReason.MISSING_PNG_IEND, noIendRes.reason)

        // Flip a CRC byte -> Quick is OK, Deep marks SUSPECT (R7)
        val badCrcPng = buildMinimalPng(corruptCrc = true)
        assertEquals(
            IntegrityStatus.OK,
            probe.probeSource(ByteArrayProbeSource(badCrcPng), "png", depth = ProbeDepth.QUICK).status,
        )
        val deepBad = probe.probeSource(ByteArrayProbeSource(badCrcPng), "png", depth = ProbeDepth.DEEP)
        assertEquals(IntegrityStatus.SUSPECT, deepBad.status)
        assertEquals(ProbeReason.BAD_PNG_CRC, deepBad.reason)
    }

    @Test
    fun webpAndWavRiffValidation() {
        val validWebp = buildRiff("WEBP", declaredPayload = 20, actualPayload = 20)
        assertEquals(IntegrityStatus.OK, probe.probeSource(ByteArrayProbeSource(validWebp), "webp").status)

        val truncWebp = buildRiff("WEBP", declaredPayload = 500, actualPayload = 20)
        val truncRes = probe.probeSource(ByteArrayProbeSource(truncWebp), "webp")
        assertEquals(IntegrityStatus.DEFINITELY_CORRUPT, truncRes.status)
        assertEquals(ProbeReason.INVALID_RIFF_STRUCTURE, truncRes.reason)

        val validWav = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            put(ByteArray(16) { 1 })
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(0)
        }.array()
        assertEquals(IntegrityStatus.OK, probe.probeSource(ByteArrayProbeSource(validWav), "wav").status)
    }

    @Test
    fun mp4AtomWalker_handlesMoovStartEndFragmentedLargeSizeAndMissingMoov() {
        val moovStart = buildValidMp4(moovAtEnd = false)
        assertEquals(IntegrityStatus.OK, probe.probeSource(ByteArrayProbeSource(moovStart), "mp4").status)

        val moovEnd = buildValidMp4(moovAtEnd = true)
        assertEquals(IntegrityStatus.OK, probe.probeSource(ByteArrayProbeSource(moovEnd), "mp4").status)

        // Fragmented MP4: ftyp + moov + moof + mdat -> OK
        val frag = box("ftyp", "isom\u0000\u0000\u0000\u0001".toByteArray()) +
            box("moov", ByteArray(16) { 1 }) +
            box("moof", ByteArray(16) { 2 }) +
            box("mdat", ByteArray(32) { 3 })
        assertEquals(IntegrityStatus.OK, probe.probeSource(ByteArrayProbeSource(frag), "mp4").status)

        // 64-bit largesize box -> OK
        val largeFtyp = box64("ftyp", "isom\u0000\u0000\u0000\u0001".toByteArray()) +
            box("moov", ByteArray(16) { 1 })
        assertEquals(IntegrityStatus.OK, probe.probeSource(ByteArrayProbeSource(largeFtyp), "mp4").status)

        // Incomplete download without moov -> DEFINITELY_CORRUPT(MP4_MISSING_MOOV)
        val missingMoov = box("ftyp", "isom\u0000\u0000\u0000\u0001".toByteArray()) +
            box("mdat", ByteArray(64) { 7 })
        val noMoovRes = probe.probeSource(ByteArrayProbeSource(missingMoov), "mp4")
        assertEquals(IntegrityStatus.DEFINITELY_CORRUPT, noMoovRes.status)
        assertEquals(ProbeReason.MP4_MISSING_MOOV, noMoovRes.reason)

        // Truncated atom length past EOF -> DEFINITELY_CORRUPT(MP4_INVALID_ATOM)
        val truncatedAtom = missingMoov.copyOf(missingMoov.size - 10)
        val truncAtomRes = probe.probeSource(ByteArrayProbeSource(truncatedAtom), "mp4")
        assertEquals(IntegrityStatus.DEFINITELY_CORRUPT, truncAtomRes.status)
        assertEquals(ProbeReason.MP4_INVALID_ATOM, truncAtomRes.reason)
    }

    @Test
    fun zipQuickAndDeepVerification() {
        val validZipFile = tmp.newFile("good.zip")
        ZipOutputStream(validZipFile.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("hello.txt"))
            zos.write("SortView integrity test content!".toByteArray())
            zos.closeEntry()
        }
        assertEquals(IntegrityStatus.OK, probe.probe(validZipFile, ProbeDepth.QUICK).status)
        assertEquals(IntegrityStatus.OK, probe.probe(validZipFile, ProbeDepth.DEEP).status)

        // Truncate EOCD -> Quick catches it immediately
        val truncZip = tmp.newFile("trunc.zip")
        val raw = validZipFile.readBytes()
        truncZip.writeBytes(raw.copyOf(raw.size - 24))
        val truncRes = probe.probe(truncZip, ProbeDepth.QUICK)
        assertEquals(IntegrityStatus.DEFINITELY_CORRUPT, truncRes.status)
        assertEquals(ProbeReason.ZIP_INVALID_STRUCTURE, truncRes.reason)
    }

    @Test
    fun pdfHeaderAndEofChecks() {
        val okPdf = "%PDF-1.7\n1 0 obj<<>>endobj\n%%EOF\n".toByteArray()
        assertEquals(IntegrityStatus.OK, probe.probeSource(ByteArrayProbeSource(okPdf), "pdf").status)

        val noEofPdf = "%PDF-1.7\n1 0 obj<<>>endobj\n".toByteArray()
        val suspect = probe.probeSource(ByteArrayProbeSource(noEofPdf), "pdf")
        assertEquals(IntegrityStatus.SUSPECT, suspect.status)
        assertEquals(ProbeReason.PDF_MISSING_EOF, suspect.reason)

        val garbage = byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09)
        val badHeader = probe.probeSource(ByteArrayProbeSource(garbage), "pdf")
        assertEquals(IntegrityStatus.DEFINITELY_CORRUPT, badHeader.status)
        assertEquals(ProbeReason.PDF_MISSING_HEADER, badHeader.reason)
    }

    companion object {
        fun buildMinimalJpeg(): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte())) // SOI
            // APP0 segment (length = 6 including length field)
            out.write(byteArrayOf(0xFF.toByte(), 0xE0.toByte(), 0x00, 0x06, 0x4A, 0x46, 0x49, 0x46))
            // SOS segment (length = 4)
            out.write(byteArrayOf(0xFF.toByte(), 0xDA.toByte(), 0x00, 0x04, 0x01, 0x00))
            // Entropy-coded payload
            out.write(byteArrayOf(0x11, 0x22, 0x33, 0x44))
            // EOI
            out.write(byteArrayOf(0xFF.toByte(), 0xD9.toByte()))
            return out.toByteArray()
        }

        fun buildMinimalPng(corruptCrc: Boolean): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
            out.write(pngChunk("IHDR", ByteArray(13) { 1 }, corruptCrc = false))
            out.write(pngChunk("IDAT", byteArrayOf(0x08, 0x1D, 0x01, 0x02), corruptCrc = corruptCrc))
            out.write(pngChunk("IEND", ByteArray(0), corruptCrc = false))
            return out.toByteArray()
        }

        private fun pngChunk(type: String, data: ByteArray, corruptCrc: Boolean): ByteArray {
            val typeBytes = type.toByteArray(Charsets.US_ASCII)
            val crc = CRC32().apply {
                update(typeBytes)
                update(data)
            }.value
            val finalCrc = if (corruptCrc) crc xor 0xFFL else crc
            val bb = ByteBuffer.allocate(12 + data.size).order(ByteOrder.BIG_ENDIAN)
            bb.putInt(data.size)
            bb.put(typeBytes)
            bb.put(data)
            bb.putInt(finalCrc.toInt())
            return bb.array()
        }

        private fun buildRiff(form: String, declaredPayload: Int, actualPayload: Int): ByteArray {
            val bb = ByteBuffer.allocate(12 + actualPayload).order(ByteOrder.LITTLE_ENDIAN)
            bb.put("RIFF".toByteArray(Charsets.US_ASCII))
            bb.putInt(4 + declaredPayload)
            bb.put(form.toByteArray(Charsets.US_ASCII))
            bb.put(ByteArray(actualPayload) { 0x55 })
            return bb.array()
        }

        fun buildValidMp4(moovAtEnd: Boolean): ByteArray {
            val ftyp = box("ftyp", "isom\u0000\u0000\u0000\u0001".toByteArray())
            val moov = box("moov", ByteArray(16) { 0x22 })
            val mdat = box("mdat", ByteArray(32) { 0x33 })
            return if (moovAtEnd) ftyp + mdat + moov else ftyp + moov + mdat
        }

        private fun box(type: String, payload: ByteArray): ByteArray {
            val bb = ByteBuffer.allocate(8 + payload.size).order(ByteOrder.BIG_ENDIAN)
            bb.putInt(8 + payload.size)
            bb.put(type.toByteArray(Charsets.US_ASCII))
            bb.put(payload)
            return bb.array()
        }

        private fun box64(type: String, payload: ByteArray): ByteArray {
            val bb = ByteBuffer.allocate(16 + payload.size).order(ByteOrder.BIG_ENDIAN)
            bb.putInt(1)
            bb.put(type.toByteArray(Charsets.US_ASCII))
            bb.putLong(16L + payload.size)
            bb.put(payload)
            return bb.array()
        }
    }
}
