package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.fs.TransferSpaceCheck
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** S15: transfer-method-dependent free-space pre-check regressions. */
class TransferSpaceCheckTest {

    @get:Rule
    val tmp = TemporaryFolder()

    // Synthetic paths: check() is pure (no disk access), so cross-volume and
    // same-volume splits are exercised without any real mount points.
    private val srcFile = File("/storage/emulated/0/DCIM/clip.mp4")
    private val sameVolumeDst = File("/storage/emulated/0/Movies")
    private val sdCardDst = File("/storage/1234-5678/Movies")

    @Test
    fun `required bytes sums sizes and clamps negatives`() {
        val check = TransferSpaceCheck()
        assertEquals(0L, check.requiredBytes(emptyList()))
        assertEquals(15L, check.requiredBytes(listOf(5L, 10L)))
        assertEquals(15L, check.requiredBytes(listOf(5L, -3L, 10L)))
    }

    @Test
    fun `same volume is a rename and never reads free space`() {
        var spaceReads = 0
        val check = TransferSpaceCheck(freeBytes = { spaceReads++; Long.MAX_VALUE })
        val result = check.check(listOf(100L), srcFile, sameVolumeDst)
        assertTrue(result is TransferSpaceCheck.Result.Rename)
        assertEquals("same-volume rename must not stat the destination", 0, spaceReads)
    }

    @Test
    fun `cross volume copy with enough room reports needed and free bytes`() {
        val check = TransferSpaceCheck(freeBytes = { 1_000L }, marginBytes = 50L)
        val result = check.check(listOf(300L, 200L), srcFile, sdCardDst)
        assertEquals(TransferSpaceCheck.Result.Copy(550L, 1_000L), result)
    }

    @Test
    fun `cross volume copy is refused before any file is touched when space is short`() {
        val check = TransferSpaceCheck(freeBytes = { 549L }, marginBytes = 50L)
        val result = check.check(listOf(300L, 200L), srcFile, sdCardDst)
        assertEquals(TransferSpaceCheck.Result.Insufficient(550L, 549L), result)
    }

    @Test
    fun `unreadable free space never blocks a transfer`() {
        val check = TransferSpaceCheck(freeBytes = { throw IllegalStateException("vanished volume") })
        val result = check.check(listOf(100L), srcFile, sdCardDst)
        assertTrue(result is TransferSpaceCheck.Result.Unknown)
    }

    @Test
    fun `non positive free space is unknown not a hard zero`() {
        val zero = TransferSpaceCheck(freeBytes = { 0L })
        assertTrue(zero.check(listOf(100L), srcFile, sdCardDst) is TransferSpaceCheck.Result.Unknown)
        val negative = TransferSpaceCheck(freeBytes = { -1L })
        assertTrue(negative.check(listOf(100L), srcFile, sdCardDst) is TransferSpaceCheck.Result.Unknown)
    }

    @Test
    fun `default margin is applied on top of the byte sum`() {
        val sizes = listOf(1_000L)
        val needed = 1_000L + TransferSpaceCheck.DEFAULT_MARGIN_BYTES
        val enough = TransferSpaceCheck(freeBytes = { needed })
        assertEquals(TransferSpaceCheck.Result.Copy(needed, needed), enough.check(sizes, srcFile, sdCardDst))
        val short = TransferSpaceCheck(freeBytes = { needed - 1 })
        assertEquals(
            TransferSpaceCheck.Result.Insufficient(needed, needed - 1),
            short.check(sizes, srcFile, sdCardDst),
        )
    }

    @Test
    fun `ensure reports rename for same volume and skips missing sources`() = runBlocking {
        val srcDir = tmp.newFolder("space-src")
        val dstDir = tmp.newFolder("space-dst")
        val file = File(srcDir, "a.bin").apply { writeText("0123456789") }
        var spaceReads = 0
        val check = TransferSpaceCheck(freeBytes = { spaceReads++; Long.MAX_VALUE })
        val result = check.ensure(
            listOf(file.absolutePath, "/nonexistent/missing.jpg"),
            dstDir.absolutePath,
        )
        assertTrue(result is TransferSpaceCheck.Result.Rename)
        assertEquals("same-volume batch must not stat the destination", 0, spaceReads)
    }

    @Test
    fun `ensure refuses a cross volume copy that cannot fit and survives missing sources`() = runBlocking {
        val srcDir = tmp.newFolder("space-cross-src")
        val file = File(srcDir, "cross.bin").apply { writeText("0123456789") } // 10 bytes
        val sharedMemory = File("/dev/shm")
        Assume.assumeTrue("requires a second filesystem", sharedMemory.isDirectory)
        val dstDir = java.nio.file.Files
            .createTempDirectory(sharedMemory.toPath(), "space-check-")
            .toFile()
        try {
            Assume.assumeTrue(
                Paths.storageVolumeId(srcDir) != Paths.storageVolumeId(dstDir),
            )
            val check = TransferSpaceCheck(freeBytes = { 14L }, marginBytes = 5L)
            val result = check.ensure(
                listOf(file.absolutePath, "/nonexistent/missing.jpg"),
                dstDir.absolutePath,
            )
            // needed = 10 real bytes + 5 margin; the missing source adds nothing.
            assertEquals(TransferSpaceCheck.Result.Insufficient(15L, 14L), result)
        } finally {
            dstDir.deleteRecursively()
        }
    }
}
