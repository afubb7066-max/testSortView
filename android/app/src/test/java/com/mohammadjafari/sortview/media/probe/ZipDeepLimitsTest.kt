package com.mohammadjafari.sortview.media.probe

import com.mohammadjafari.sortview.media.MediaGroup
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * S24b JVM tests for [ZipTailReader] Deep Zip-bomb ceilings (`zipUse@` return
 * fix), injectable [ZipDeepLimits], corrupted DEFLATED payloads, and
 * encrypted/unsupported entry verdicts.
 */
class ZipDeepLimitsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val probe = FileProbe(platform = NoOpPlatformProbeDelegate, cache = null)

    @Test
    fun highRatio5MbZeroZipReturnsSuspectZipBombNeverDefinitelyCorrupt() {
        val highRatioZip = tmp.newFile("zip_highratio.zip")
        ZipOutputStream(highRatioZip.outputStream()).use { zos ->
            zos.setLevel(Deflater.BEST_COMPRESSION)
            zos.putNextEntry(ZipEntry("zeros.bin"))
            val chunk = ByteArray(64 * 1024) // all zeros -> ratio >> 100x
            repeat(80) { zos.write(chunk) } // 5 MB total
            zos.closeEntry()
        }

        val res = probe.probe(highRatioZip, ProbeDepth.DEEP)
        assertEquals(IntegrityStatus.SUSPECT, res.status)
        assertEquals(ProbeReason.ZIP_BOMB_LIMIT, res.reason)
    }

    @Test
    fun healthyZipExceedingInjectedUncompressedCeilingReturnsSuspectZipBomb() {
        val storedZip = tmp.newFile("large_healthy.zip")
        val data = ByteArray(200 * 1024) { ((it * 31 + 7) and 0xFF).toByte() }
        val crc = CRC32().apply { update(data) }.value
        ZipOutputStream(storedZip.outputStream()).use { zos ->
            val entry = ZipEntry("blob.bin").apply {
                method = ZipEntry.STORED
                size = data.size.toLong()
                compressedSize = data.size.toLong()
                this.crc = crc
            }
            zos.putNextEntry(entry)
            zos.write(data)
            zos.closeEntry()
        }

        val smallCeiling = ZipDeepLimits(maxUncompressedBytes = 64L * 1024)
        val res = FileProbeSource(storedZip).use { src ->
            ZipTailReader.verify(src, storedZip, MediaGroup.ARCHIVE, ProbeDepth.DEEP, limits = smallCeiling)
        }
        assertEquals(IntegrityStatus.SUSPECT, res.status)
        assertEquals(ProbeReason.ZIP_BOMB_LIMIT, res.reason)
    }

    @Test
    fun deflatedZipWithSingleFlippedDataByteReturnsDefinitelyCorrupt() {
        val deflatedZip = tmp.newFile("corrupt_deflated.zip")
        val payload = ByteArray(1024) { ((it * 73 + (it ushr 3) * 19 + 11) and 0xFF).toByte() }
        val raw = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("notes.bin"))
                zos.write(payload)
                zos.closeEntry()
            }
        }.toByteArray()

        // Local header is 30 + "notes.bin".length = 39 bytes; flip a byte inside compressed payload.
        val flipOffset = 30 + "notes.bin".length + 20
        raw[flipOffset] = (raw[flipOffset].toInt() xor 0xFF).toByte()
        deflatedZip.writeBytes(raw)

        val res = probe.probe(deflatedZip, ProbeDepth.DEEP)
        assertEquals(IntegrityStatus.DEFINITELY_CORRUPT, res.status)
        assertEquals(ProbeReason.ZIP_CRC_MISMATCH, res.reason)
    }

    @Test
    fun encryptedAndUnsupportedCompressionZipsReturnUnsupported() {
        val cases = listOf(
            "enc_pkware.zip" to buildEntryZip("a.txt", "secret".toByteArray(), method = 0, flags = 0x0001),
            "enc_aes.zip" to buildEntryZip("a.txt", "aesdata".toByteArray(), method = 99, flags = 0x0001),
            "bzip2.zip" to buildEntryZip("a.txt", "BZh9data".toByteArray(), method = 12, flags = 0),
            "lzma.zip" to buildEntryZip("a.txt", byteArrayOf(9, 20, 5, 0, 0x5D, 0, 0, 1, 0), method = 14, flags = 0),
        )
        for ((name, bytes) in cases) {
            val f = tmp.newFile(name).apply { writeBytes(bytes) }
            val res = probe.probe(f, ProbeDepth.DEEP)
            assertEquals("$name must return UNSUPPORTED", IntegrityStatus.UNSUPPORTED, res.status)
        }
    }

    @Test
    fun rf64BroadcastWavIsHealthyNeverCorrupt() {
        val rf64 = ByteBuffer.allocate(96).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RF64".toByteArray(Charsets.US_ASCII))
            putInt(-1) // 0xFFFFFFFF size sentinel per EBU Tech 3306
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("ds64".toByteArray(Charsets.US_ASCII))
            putInt(28)
            put(ByteArray(28))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            put(ByteArray(16) { 1 })
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(-1)
            put(ByteArray(16) { 0x22 })
        }.array()
        val f = tmp.newFile("broadcast_4gb.wav").apply { writeBytes(rf64) }
        val quick = probe.probe(f, ProbeDepth.QUICK)
        val deep = probe.probe(f, ProbeDepth.DEEP)
        assertEquals(IntegrityStatus.OK, quick.status)
        assertEquals(IntegrityStatus.OK, deep.status)
    }

    private fun buildEntryZip(name: String, data: ByteArray, method: Int, flags: Int): ByteArray {
        val nb = name.toByteArray(Charsets.UTF_8)
        val crc = CRC32().apply { update(data) }.value.toInt()
        val out = ByteArrayOutputStream()

        val lfh = ByteBuffer.allocate(30 + nb.size).order(ByteOrder.LITTLE_ENDIAN)
        lfh.putInt(0x04034B50).putShort(20).putShort(flags.toShort()).putShort(method.toShort())
        lfh.putShort(0).putShort(0).putInt(crc).putInt(data.size).putInt(data.size)
        lfh.putShort(nb.size.toShort()).putShort(0).put(nb)
        out.write(lfh.array())
        out.write(data)

        val cdOff = out.size()
        val cdh = ByteBuffer.allocate(46 + nb.size).order(ByteOrder.LITTLE_ENDIAN)
        cdh.putInt(0x02014B50).putShort(20).putShort(20).putShort(flags.toShort()).putShort(method.toShort())
        cdh.putShort(0).putShort(0).putInt(crc).putInt(data.size).putInt(data.size)
        cdh.putShort(nb.size.toShort()).putShort(0).putShort(0).putShort(0).putShort(0)
        cdh.putInt(0).putInt(0).put(nb)
        out.write(cdh.array())

        val cdSize = out.size() - cdOff
        val eocd = ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN)
        eocd.putInt(0x06054B50).putShort(0).putShort(0).putShort(1).putShort(1)
        eocd.putInt(cdSize).putInt(cdOff).putShort(0)
        out.write(eocd.array())
        return out.toByteArray()
    }
}
