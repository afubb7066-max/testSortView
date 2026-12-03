package com.mohammadjafari.sortview.media.probe

import java.io.File
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * JVM tests for the S19 ProbeSource contract. Both implementations must
 * behave IDENTICALLY — the S21-S24 walkers are written against the
 * interface and tested on bytes, then run on real files — so every
 * behavioural rule is asserted on both sources, plus an equivalence sweep
 * with randomized offsets. Also covers the ProbeResult invariants that
 * keep future probe producers honest (R7).
 */
class ProbeSourceTest {

    @get:Rule
    val tmp = TemporaryFolder()

    /** Buffer marker: pre-filled reads must never leak stale bytes. */
    private val marker = 0x5A.toByte()

    /** 4097 bytes (odd size so EOF-crossing reads never align neatly). */
    private val content = ByteArray(4097) { i -> (i % 251).toByte() }

    private fun newFile(): File {
        val f = File(tmp.root, "probe.bin")
        f.writeBytes(content)
        return f
    }

    private fun newSources(): List<ProbeSource> =
        listOf(FileProbeSource(newFile()), ByteArrayProbeSource(content))

    // ---------- length ----------

    @Test
    fun `length matches the underlying size`() {
        for (s in newSources()) s.use { assertEquals(4097L, it.length()) }
    }

    @Test
    fun `length of an empty source is zero`() {
        assertEquals(
            0L,
            FileProbeSource(File(tmp.root, "empty.bin").apply { writeBytes(ByteArray(0)) }).length(),
        )
        assertEquals(0L, ByteArrayProbeSource(ByteArray(0)).length())
    }

    // ---------- readAt happy paths ----------

    @Test
    fun `readAt returns the exact bytes at the requested offset`() {
        for (s in newSources()) s.use { src ->
            val buf = ByteArray(100) { marker }
            assertEquals(100, src.readAt(0, buf, 100))
            assertArrayEquals(content.copyOfRange(0, 100), buf)
            buf.fill(marker)
            assertEquals(100, src.readAt(333, buf, 100))
            assertArrayEquals(content.copyOfRange(333, 433), buf)
        }
    }

    @Test
    fun `readAt of the very last byte returns exactly one byte`() {
        for (s in newSources()) s.use { src ->
            val buf = ByteArray(16)
            assertEquals(1, src.readAt(4096, buf, 16))
            assertEquals(content[4096], buf[0])
        }
    }

    @Test
    fun `readAt crossing EOF returns the remaining bytes only`() {
        for (s in newSources()) s.use { src ->
            val buf = ByteArray(500)
            assertEquals(97, src.readAt(4000, buf, 500))
            assertArrayEquals(content.copyOfRange(4000, 4097), buf.copyOf(97))
        }
    }

    @Test
    fun `readAt at or beyond EOF returns minus one`() {
        for (s in newSources()) s.use { src ->
            val buf = ByteArray(8)
            assertEquals(-1, src.readAt(4097, buf, 8))
            assertEquals(-1, src.readAt(4098, buf, 8))
        }
    }

    // ---------- readAt argument validation ----------

    @Test
    fun `readAt rejects a negative offset`() {
        for (s in newSources()) s.use { src ->
            assertThrows(IllegalArgumentException::class.java) {
                src.readAt(-1, ByteArray(1), 1)
            }
        }
    }

    @Test
    fun `readAt rejects zero and negative len`() {
        for (s in newSources()) s.use { src ->
            assertThrows(IllegalArgumentException::class.java) {
                src.readAt(0, ByteArray(1), 0)
            }
            assertThrows(IllegalArgumentException::class.java) {
                src.readAt(0, ByteArray(1), -5)
            }
        }
    }

    @Test
    fun `readAt rejects len larger than the buffer`() {
        for (s in newSources()) s.use { src ->
            assertThrows(IllegalArgumentException::class.java) {
                src.readAt(0, ByteArray(4), 8)
            }
        }
    }

    // ---------- close semantics ----------

    @Test
    fun `file source is unusable after close and close is idempotent`() {
        val src = FileProbeSource(newFile())
        src.close()
        assertThrows(IllegalStateException::class.java) { src.length() }
        assertThrows(IllegalStateException::class.java) { src.readAt(0, ByteArray(1), 1) }
        src.close() // second close must not throw
    }

    @Test
    fun `byte source close is a no-op and stays usable`() {
        val src = ByteArrayProbeSource(content)
        src.close()
        assertEquals(4097L, src.length())
        val buf = ByteArray(10)
        assertEquals(10, src.readAt(0, buf, 10))
        assertArrayEquals(content.copyOfRange(0, 10), buf)
    }

    // ---------- readBytesAt helper ----------

    @Test
    fun `readBytesAt fills a full header and trims near EOF`() {
        for (s in newSources()) s.use { src ->
            assertArrayEquals(content.copyOfRange(0, 16), src.readBytesAt(0, 16))
            assertArrayEquals(content.copyOfRange(4000, 4097), src.readBytesAt(4000, 200))
            assertTrue(src.readBytesAt(4097, 16).isEmpty())
        }
    }

    // ---------- cross-implementation equivalence ----------

    @Test
    fun `file and byte sources agree on randomized reads`() {
        val rng = Random(42)
        FileProbeSource(newFile()).use { fileSrc ->
            val byteSrc = ByteArrayProbeSource(content)
            repeat(200) {
                val offset = rng.nextLong(0, 4098) // includes the EOF boundary
                val len = rng.nextInt(1, 300)
                val a = ByteArray(len) { marker }
                val b = ByteArray(len) { marker }
                assertEquals(byteSrc.readAt(offset, b, len), fileSrc.readAt(offset, a, len))
                assertArrayEquals(b, a)
            }
        }
    }

    // ---------- ProbeResult invariants ----------

    @Test
    fun `ok result carries no reason and non-ok always does`() {
        val ok = ProbeResult(kind = ProbeKind.IMAGE, integrity = IntegrityStatus.OK)
        assertEquals(ProbeContract.PROBE_VERSION, ok.probeVersion)
        assertThrows(IllegalArgumentException::class.java) {
            ProbeResult(kind = ProbeKind.IMAGE, integrity = IntegrityStatus.OK, reasonKey = "x")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ProbeResult(
                kind = ProbeKind.VIDEO,
                integrity = IntegrityStatus.DEFINITELY_CORRUPT,
                reasonKey = null,
            )
        }
    }

    @Test
    fun `probe result rejects impossible media metadata`() {
        assertThrows(IllegalArgumentException::class.java) {
            ProbeResult(kind = ProbeKind.IMAGE, width = 0, height = 100, integrity = IntegrityStatus.OK)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ProbeResult(kind = ProbeKind.VIDEO, durationMs = -1, integrity = IntegrityStatus.OK)
        }
    }
}
