package com.mohammadjafari.sortview.media.probe

import com.mohammadjafari.sortview.data.integrity.createDiskProbeCache
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * v1.6.2 R7 anti-false-positive regression suite covering all real-world edge
 * cases found on SortView_integrity_samples:
 * - MP4/M4A trailing bytes & Samsung SEFH/SEFT trailer vs 70%/80% truncation
 * - SVG with <?xml prolog
 * - Streaming/recorder WAV (riffSize == 0 / 0xFFFFFFFF) vs 60% truncation
 * - PDF with leading prefix bytes before %PDF-
 * - ZIP trailing zeros/data, SFX prefix, empty 22-byte ZIP, 60% truncation
 * - Deep ZIP with PKWARE encryption, AES, bzip2, LZMA vs 1-byte payload corruption
 * - PROBE_VERSION == 8 cache invalidation, including stale version-7 entries
 */
class ZipAndRegressionProbeTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val probe = FileProbe(platform = NoOpPlatformProbeDelegate, cache = null)

    @Test
    fun mp4AndM4aWithTrailingBytesOrSamsungTrailerAreOk_whileTruncated70And80AreDefinitelyCorrupt() {
        val completeMoovStart = ProbeTestFixtures.buildValidMp4(moovAtEnd = false)
        val completeMoovEnd = ProbeTestFixtures.buildValidMp4(moovAtEnd = true)

        // 1) Complete MP4 + 100 pseudo-random trailing bytes -> OK
        val randomTrail = ByteArray(100) { ((it * 73 + 19) and 0xFF).toByte() }
        assertEquals(
            IntegrityStatus.OK,
            probe.probeSource(ByteArrayProbeSource(completeMoovStart + randomTrail), "mp4").status,
        )
        assertEquals(
            IntegrityStatus.OK,
            probe.probeSource(ByteArrayProbeSource(completeMoovEnd + randomTrail), "mp4").status,
        )

        // 2) Complete MP4 + Samsung-like SEFH...SEFT trailer -> OK
        val samsungTrailer = "SEFH\u0000\u0000\u0000\u0010MotionPhoto_Data_Payload_SEFT".toByteArray(Charsets.ISO_8859_1)
        assertEquals(
            IntegrityStatus.OK,
            probe.probeSource(ByteArrayProbeSource(completeMoovStart + samsungTrailer), "mp4").status,
        )
        assertEquals(
            IntegrityStatus.OK,
            probe.probeSource(ByteArrayProbeSource(completeMoovEnd + samsungTrailer), "mp4").status,
        )

        // 3) Complete M4A + trailing bytes (e.g. ID3v1 TAG or padding) -> OK
        val m4aTrailing = "TAGTitle\u0000\u0000\u0000\u0000Artist".toByteArray(Charsets.ISO_8859_1) + ByteArray(64)
        assertEquals(
            IntegrityStatus.OK,
            probe.probeSource(ByteArrayProbeSource(completeMoovStart + m4aTrailing), "m4a").status,
        )

        // 4) Real MP4 truncated at 70% and 80% (both moov-at-start and moov-at-end) -> DEFINITELY_CORRUPT
        val bigMoovStart = box("ftyp", "isom\u0000\u0000\u0000\u0001".toByteArray()) +
            box("moov", ByteArray(40) { 0x22 }) +
            box("mdat", ByteArray(400) { 0x33 })
        val bigMoovEnd = box("ftyp", "isom\u0000\u0000\u0000\u0001".toByteArray()) +
            box("mdat", ByteArray(400) { 0x33 }) +
            box("moov", ByteArray(40) { 0x22 })

        for (pct in listOf(70, 80)) {
            val cutStart = bigMoovStart.copyOf(bigMoovStart.size * pct / 100)
            assertEquals(
                "moov-start truncated at $pct% must stay DEFINITELY_CORRUPT",
                IntegrityStatus.DEFINITELY_CORRUPT,
                probe.probeSource(ByteArrayProbeSource(cutStart), "mp4").status,
            )
            val cutEnd = bigMoovEnd.copyOf(bigMoovEnd.size * pct / 100)
            assertEquals(
                "moov-end truncated at $pct% must stay DEFINITELY_CORRUPT",
                IntegrityStatus.DEFINITELY_CORRUPT,
                probe.probeSource(ByteArrayProbeSource(cutEnd), "mp4").status,
            )
        }
    }

    @Test
    fun svgWithXmlPrologIsUnsupportedNeverCorrupt() {
        val svgXml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><svg xmlns=\"http://www.w3.org/2000/svg\"></svg>".toByteArray()
        val res = probe.probeSource(ByteArrayProbeSource(svgXml), "svg")
        assertEquals(IntegrityStatus.UNSUPPORTED, res.status)

        val svgBare = "<svg width=\"100\" height=\"100\"></svg>".toByteArray()
        assertEquals(IntegrityStatus.UNSUPPORTED, probe.probeSource(ByteArrayProbeSource(svgBare), "svg").status)
    }

    @Test
    fun wavPipeAndZeroSizeAreOk_whileTruncated60PctWavIsDefinitelyCorrupt() {
        // ffmpeg pipe WAV: riffSize = 0xFFFFFFFF -> OK
        val pipeWav = buildWavWithRawRiffSize(0xFFFFFFFFL, actualPayload = 128)
        assertEquals(IntegrityStatus.OK, probe.probeSource(ByteArrayProbeSource(pipeWav), "wav").status)

        // Voice recorder WAV: riffSize = 0 -> OK
        val zeroSizeWav = buildWavWithRawRiffSize(0L, actualPayload = 128)
        assertEquals(IntegrityStatus.OK, probe.probeSource(ByteArrayProbeSource(zeroSizeWav), "wav").status)

        // Normal WAV truncated at 60% -> DEFINITELY_CORRUPT
        val normalWav = buildWavWithRawRiffSize(4L + 1000L, actualPayload = 1000)
        val trunc60 = normalWav.copyOf(normalWav.size * 60 / 100)
        val truncRes = probe.probeSource(ByteArrayProbeSource(trunc60), "wav")
        assertEquals(IntegrityStatus.DEFINITELY_CORRUPT, truncRes.status)
        assertEquals(ProbeReason.INVALID_RIFF_STRUCTURE, truncRes.reason)
    }

    @Test
    fun pdfWithLeadingBytesBeforeHeaderIsNotDefinitelyCorrupt() {
        val prefix = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            "Leading noise before header\n".toByteArray()
        val pdfBody = "%PDF-1.7\n1 0 obj<<>>endobj\n%%EOF\n".toByteArray()
        val res = probe.probeSource(ByteArrayProbeSource(prefix + pdfBody), "pdf")
        assertEquals(IntegrityStatus.OK, res.status)

        // Leading bytes > 1024 with no %PDF- in first 1024 bytes -> DEFINITELY_CORRUPT
        val tooFar = ByteArray(1100) { 0x20 } + pdfBody
        val badRes = probe.probeSource(ByteArrayProbeSource(tooFar), "pdf")
        assertEquals(IntegrityStatus.DEFINITELY_CORRUPT, badRes.status)
        assertEquals(ProbeReason.PDF_MISSING_HEADER, badRes.reason)
    }

    @Test
    fun zipQuickHandlesTrailingDataPrefixSfxEmpty22BytesAnd60PctTruncation() {
        val validZip = buildStandardZipBytes("hello.txt", "SortView quick zip test payload!".toByteArray())

        // 1) ZIP + trailing zeros -> OK
        assertEquals(
            IntegrityStatus.OK,
            probe.probeSource(ByteArrayProbeSource(validZip + ByteArray(64)), "zip").status,
        )

        // 2) ZIP + arbitrary trailing data -> OK
        val trailing = "EXTRA_TRAILER_SIGNATURE_1234567890".toByteArray()
        assertEquals(
            IntegrityStatus.OK,
            probe.probeSource(ByteArrayProbeSource(validZip + trailing), "zip").status,
        )

        // 3) ZIP with prefix (SFX-like) -> OK
        val sfxPrefix = "MZ\u0090\u0000SFX_STUB_HEADER_BYTES_1234567890".toByteArray(Charsets.ISO_8859_1)
        assertEquals(
            IntegrityStatus.OK,
            probe.probeSource(ByteArrayProbeSource(sfxPrefix + validZip), "zip").status,
        )

        // 4) Empty 22-byte ZIP (bare EOCD) -> OK
        val emptyZip = ByteArray(22).apply {
            this[0] = 0x50; this[1] = 0x4B; this[2] = 0x05; this[3] = 0x06
        }
        assertEquals(
            IntegrityStatus.OK,
            probe.probeSource(ByteArrayProbeSource(emptyZip), "zip").status,
        )

        // 5) ZIP truncated at 60% -> DEFINITELY_CORRUPT
        val trunc60 = validZip.copyOf(validZip.size * 60 / 100)
        val truncRes = probe.probeSource(ByteArrayProbeSource(trunc60), "zip")
        assertEquals(IntegrityStatus.DEFINITELY_CORRUPT, truncRes.status)
        assertEquals(ProbeReason.ZIP_INVALID_STRUCTURE, truncRes.reason)
    }

    @Test
    fun zipDeepSkipsEncryptedAesBzip2Lzma_andCatchesSingleBitCorruption() {
        // 1) Traditional PKWARE encrypted (GPBF bit 0 set, method 0) -> NOT DEFINITELY_CORRUPT
        val pkwareEnc = tmp.newFile("pkware_enc.zip").apply {
            writeBytes(buildSyntheticSingleEntryZip("secret.txt", "encryptedbytes".toByteArray(), method = 0, flags = 0x0001))
        }
        assertNotEquals(
            IntegrityStatus.DEFINITELY_CORRUPT,
            probe.probe(pkwareEnc, ProbeDepth.DEEP).status,
        )

        // 2) WinZip AES encrypted (GPBF bit 0 set, method 99) -> NOT DEFINITELY_CORRUPT
        val aesEnc = tmp.newFile("aes_enc.zip").apply {
            writeBytes(buildSyntheticSingleEntryZip("secret.txt", "aesencrypted".toByteArray(), method = 99, flags = 0x0001))
        }
        assertNotEquals(
            IntegrityStatus.DEFINITELY_CORRUPT,
            probe.probe(aesEnc, ProbeDepth.DEEP).status,
        )

        // 3) bzip2 compressed (method 12) -> NOT DEFINITELY_CORRUPT
        val bzip2Zip = tmp.newFile("bzip2.zip").apply {
            writeBytes(buildSyntheticSingleEntryZip("doc.txt", "BZh9dummy".toByteArray(), method = 12, flags = 0))
        }
        assertNotEquals(
            IntegrityStatus.DEFINITELY_CORRUPT,
            probe.probe(bzip2Zip, ProbeDepth.DEEP).status,
        )

        // 4) LZMA compressed (method 14) -> NOT DEFINITELY_CORRUPT
        val lzmaZip = tmp.newFile("lzma.zip").apply {
            writeBytes(buildSyntheticSingleEntryZip("doc.txt", byteArrayOf(9, 20, 5, 0, 0x5D, 0, 0, 1, 0), method = 14, flags = 0))
        }
        assertNotEquals(
            IntegrityStatus.DEFINITELY_CORRUPT,
            probe.probe(lzmaZip, ProbeDepth.DEEP).status,
        )

        // 5) Standard unencrypted STORED ZIP with 1 flipped byte in data -> DEFINITELY_CORRUPT
        val payload = "SortView CRC integrity payload bytes!".toByteArray()
        val storedBytes = buildSyntheticSingleEntryZip("data.txt", payload, method = 0, flags = 0)
        val nameLen = "data.txt".length
        // Flip one byte inside the local file data (starts at offset 30 + nameLen)
        storedBytes[30 + nameLen + 5] = (storedBytes[30 + nameLen + 5].toInt() xor 0xFF).toByte()
        val corruptedStored = tmp.newFile("corrupt_stored.zip").apply { writeBytes(storedBytes) }
        val corruptRes = probe.probe(corruptedStored, ProbeDepth.DEEP)
        assertEquals(IntegrityStatus.DEFINITELY_CORRUPT, corruptRes.status)
        assertEquals(ProbeReason.ZIP_CRC_MISMATCH, corruptRes.reason)
    }

    @Test
    fun probeVersionIs8AndInvalidatesLegacyCacheEntries() {
        assertEquals(8, PROBE_VERSION)
        val cacheFile = File(tmp.root, "legacy_v1_to_v7_cache.json")
        val legacyV1 = "abc123"
        val legacyV2 = "def456"
        val legacyV5 = "mno345"
        val legacyV6 = "pqr678"
        val legacyV7 = "stu901"
        cacheFile.writeText(
            """{"schemaVersion":7,"entries":{"$legacyV1":{"kind":"IMAGE","status":"DEFINITELY_CORRUPT","reason":"ZERO_BYTES","probeVersion":1},"$legacyV2":{"kind":"ARCHIVE","status":"DEFINITELY_CORRUPT","reason":"ZIP_CRC_MISMATCH","probeVersion":2},"$legacyV5":{"kind":"IMAGE","status":"DEFINITELY_CORRUPT","reason":"TRUNCATED_JPEG","probeVersion":5},"$legacyV6":{"kind":"VIDEO","status":"SUSPECT","reason":"DECODE_FAILED","probeVersion":6},"$legacyV7":{"kind":"VIDEO","status":"OK","reason":"OK","probeVersion":7}}}""",
        )
        val cache = createDiskProbeCache(cacheFile)
        assertNull(cache.get(legacyV1))
        assertNull(cache.get(legacyV2))
        assertNull(cache.get(legacyV5))
        assertNull(cache.get(legacyV6))
        assertNull(cache.get(legacyV7))
    }

    companion object {
        private fun box(type: String, payload: ByteArray): ByteArray {
            val bb = ByteBuffer.allocate(8 + payload.size).order(ByteOrder.BIG_ENDIAN)
            bb.putInt(8 + payload.size)
            bb.put(type.toByteArray(Charsets.US_ASCII))
            bb.put(payload)
            return bb.array()
        }

        private fun buildWavWithRawRiffSize(riffSize: Long, actualPayload: Int): ByteArray {
            val dataLen = maxOf(0, actualPayload - 32)
            val bb = ByteBuffer.allocate(12 + 24 + 8 + dataLen).order(ByteOrder.LITTLE_ENDIAN)
            bb.put("RIFF".toByteArray(Charsets.US_ASCII))
            bb.putInt(riffSize.toInt())
            bb.put("WAVE".toByteArray(Charsets.US_ASCII))
            bb.put("fmt ".toByteArray(Charsets.US_ASCII))
            bb.putInt(16)
            bb.put(ByteArray(16) { 1 })
            bb.put("data".toByteArray(Charsets.US_ASCII))
            bb.putInt(dataLen)
            bb.put(ByteArray(dataLen) { 0x44 })
            return bb.array()
        }

        private fun buildStandardZipBytes(name: String, content: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            ZipOutputStream(out).use { zos ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(content)
                zos.closeEntry()
            }
            return out.toByteArray()
        }

        /**
         * Builds a valid minimal ZIP archive with explicit compression [method] and
         * general-purpose bit [flags] so encrypted (PKWARE/AES) and non-standard
         * (bzip2/LZMA) archives can be tested deterministically on the JVM.
         */
        private fun buildSyntheticSingleEntryZip(
            name: String,
            data: ByteArray,
            method: Int,
            flags: Int,
        ): ByteArray {
            val nameBytes = name.toByteArray(Charsets.UTF_8)
            val crc = CRC32().apply { update(data) }.value.toInt()
            val out = ByteArrayOutputStream()

            // Local File Header (30 + nameLen)
            val lfh = ByteBuffer.allocate(30 + nameBytes.size).order(ByteOrder.LITTLE_ENDIAN)
            lfh.putInt(0x04034B50) // signature
            lfh.putShort(20) // version needed
            lfh.putShort(flags.toShort())
            lfh.putShort(method.toShort())
            lfh.putShort(0) // mod time
            lfh.putShort(0) // mod date
            lfh.putInt(crc)
            lfh.putInt(data.size) // compressed size
            lfh.putInt(data.size) // uncompressed size
            lfh.putShort(nameBytes.size.toShort())
            lfh.putShort(0) // extra len
            lfh.put(nameBytes)
            out.write(lfh.array())
            out.write(data)

            val cdOffset = out.size()

            // Central Directory Header (46 + nameLen)
            val cdh = ByteBuffer.allocate(46 + nameBytes.size).order(ByteOrder.LITTLE_ENDIAN)
            cdh.putInt(0x02014B50) // signature
            cdh.putShort(20) // version made by
            cdh.putShort(20) // version needed
            cdh.putShort(flags.toShort())
            cdh.putShort(method.toShort())
            cdh.putShort(0) // mod time
            cdh.putShort(0) // mod date
            cdh.putInt(crc)
            cdh.putInt(data.size)
            cdh.putInt(data.size)
            cdh.putShort(nameBytes.size.toShort())
            cdh.putShort(0) // extra len
            cdh.putShort(0) // comment len
            cdh.putShort(0) // disk number
            cdh.putShort(0) // internal attrs
            cdh.putInt(0) // external attrs
            cdh.putInt(0) // local header offset
            cdh.put(nameBytes)
            out.write(cdh.array())

            val cdSize = out.size() - cdOffset

            // End of Central Directory (22 bytes)
            val eocd = ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN)
            eocd.putInt(0x06054B50)
            eocd.putShort(0) // disk number
            eocd.putShort(0) // cd start disk
            eocd.putShort(1) // entries on disk
            eocd.putShort(1) // total entries
            eocd.putInt(cdSize)
            eocd.putInt(cdOffset)
            eocd.putShort(0) // comment len
            out.write(eocd.array())

            return out.toByteArray()
        }
    }
}
