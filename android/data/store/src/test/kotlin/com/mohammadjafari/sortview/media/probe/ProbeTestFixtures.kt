package com.mohammadjafari.sortview.media.probe

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32

/** Minimal synthetic media byte fixtures for `:data:store` probe integration tests. */
internal object ProbeTestFixtures {

    fun buildMinimalJpeg(): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte())) // SOI
        out.write(byteArrayOf(0xFF.toByte(), 0xE0.toByte(), 0x00, 0x06, 0x4A, 0x46, 0x49, 0x46)) // APP0
        out.write(byteArrayOf(0xFF.toByte(), 0xDA.toByte(), 0x00, 0x04, 0x01, 0x00)) // SOS
        out.write(byteArrayOf(0x11, 0x22, 0x33, 0x44))
        out.write(byteArrayOf(0xFF.toByte(), 0xD9.toByte())) // EOI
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

    fun buildValidMp4(moovAtEnd: Boolean): ByteArray {
        val ftyp = box("ftyp", "isom\u0000\u0000\u0000\u0001".toByteArray())
        val moov = box("moov", ByteArray(16) { 0x22 })
        val mdat = box("mdat", ByteArray(32) { 0x33 })
        return if (moovAtEnd) ftyp + mdat + moov else ftyp + moov + mdat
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

    private fun box(type: String, payload: ByteArray): ByteArray {
        val bb = ByteBuffer.allocate(8 + payload.size).order(ByteOrder.BIG_ENDIAN)
        bb.putInt(8 + payload.size)
        bb.put(type.toByteArray(Charsets.US_ASCII))
        bb.put(payload)
        return bb.array()
    }
}
