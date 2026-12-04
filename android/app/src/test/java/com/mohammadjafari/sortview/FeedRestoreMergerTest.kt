package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.fs.Filters
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.core.model.FeedRestoreMerger
import com.mohammadjafari.sortview.core.model.SortFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * JVM tests for the v1.3.1 restore path. The undo tail used to re-run the
 * FULL folder scan just so the restored file reappeared in the feed —
 * seconds of an empty screen on a big folder and a wiped thumbnail cache
 * per single restored file. [FeedRestoreMerger] puts the restored entries
 * straight into the live list instead, and [Paths.topLevelFingerprint]
 * carries the silent ON_RESUME sync baseline — both contracts are pinned
 * here.
 */
class FeedRestoreMergerTest {

    private fun f(path: String, name: String) = SortFile(path = path, name = name, group = MediaGroup.IMAGE)

    // ---------------- merge ----------------

    @Test
    fun `empty added list returns the original instance`() {
        val existing = listOf(f("/d/a.jpg", "a.jpg"))
        assertSame(existing, FeedRestoreMerger.merge(existing, emptyList(), Filters.Mode.NAME))
    }

    @Test
    fun `added files are merged and re-sorted with the scan comparator`() {
        val existing = listOf(f("/d/b.jpg", "b.jpg"), f("/d/d10.jpg", "d10.jpg"))
        val added = listOf(f("/d/c.jpg", "c.jpg"), f("/d/a.jpg", "a.jpg"))
        val out = FeedRestoreMerger.merge(existing, added, Filters.Mode.NAME)

        assertEquals(listOf("a.jpg", "b.jpg", "c.jpg", "d10.jpg"), out.map { it.name })
    }

    @Test
    fun `natural order matches the scanner - d2 before d10`() {
        val existing = listOf(f("/d/d10.jpg", "d10.jpg"))
        val added = listOf(f("/d/d2.jpg", "d2.jpg"))
        val out = FeedRestoreMerger.merge(existing, added, Filters.Mode.NAME)
        assertEquals(listOf("d2.jpg", "d10.jpg"), out.map { it.name })
    }

    @Test
    fun `a path already in the list is never duplicated`() {
        // The transfer path removes the file on Finished, but a cancelled
        // settle or a same-path re-send can race the undo.
        val existing = listOf(f("/d/a.jpg", "a.jpg"))
        val added = listOf(f("/d/a.jpg", "a.jpg"), f("/d/b.jpg", "b.jpg"))
        val out = FeedRestoreMerger.merge(existing, added, Filters.Mode.NAME)

        assertEquals(2, out.size)
        assertEquals(1, out.count { it.path == "/d/a.jpg" })
    }

    @Test
    fun `hidden paths are dropped`() {
        val existing = listOf(f("/d/b.jpg", "b.jpg"))
        val added = listOf(f("/d/a.jpg", "a.jpg"))
        val out = FeedRestoreMerger.merge(existing, added, Filters.Mode.NAME, hiddenPaths = setOf("/d/a.jpg"))
        assertEquals(listOf("b.jpg"), out.map { it.name })
    }

    @Test
    fun `nothing new merges back to the ORIGINAL instance (no-op stays a no-op)`() {
        val existing = listOf(f("/d/a.jpg", "a.jpg"))
        val added = listOf(f("/d/a.jpg", "a.jpg"))
        assertSame(existing, FeedRestoreMerger.merge(existing, added, Filters.Mode.NAME))
    }

    @Test
    fun `type mode groups by suffix first, natural name inside the group`() {
        val existing = listOf(f("/d/b.jpg", "b.jpg"), f("/d/z.txt", "z.txt"))
        val added = listOf(f("/d/a.mp4", "a.mp4"), f("/d/a.jpg", "a.jpg"))
        val out = FeedRestoreMerger.merge(existing, added, Filters.Mode.TYPE)

        // ".jpg" < ".mp4" < ".txt" by suffix, natural name inside the group.
        assertEquals(listOf("a.jpg", "b.jpg", "a.mp4", "z.txt"), out.map { it.name })
    }

    // ---------------- top-level fingerprint ----------------

    @Test
    fun `fingerprint reflects adds, deletes and renames at the top level`() {
        val dir = Files.createTempDirectory("svfp").toFile()
        try {
            File(dir, "a.jpg").writeBytes(byteArrayOf(1))
            val base = Paths.topLevelFingerprint(dir)!!

            File(dir, "b.jpg").writeBytes(byteArrayOf(2))
            assertNotEquals(base, Paths.topLevelFingerprint(dir))

            File(dir, "b.jpg").delete()
            assertEquals(base, Paths.topLevelFingerprint(dir))

            File(dir, "a.jpg").renameTo(File(dir, "c.jpg"))
            assertNotEquals(base, Paths.topLevelFingerprint(dir))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `fingerprint is stable across rescans and content edits`() {
        val dir = Files.createTempDirectory("svfp").toFile()
        try {
            File(dir, "a.jpg").writeBytes(byteArrayOf(1))
            val one = Paths.topLevelFingerprint(dir)
            File(dir, "a.jpg").writeBytes(byteArrayOf(9, 9, 9)) // content edit — NOT an entry change
            assertEquals(one, Paths.topLevelFingerprint(dir))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `empty folder and unreadable path contracts`() {
        val dir = Files.createTempDirectory("svfp-empty").toFile()
        try {
            assertEquals("", Paths.topLevelFingerprint(dir))
        } finally {
            dir.deleteRecursively()
        }
        assertNull(Paths.topLevelFingerprint(File(dir, "missing-subdir")))
        val file = Files.createTempFile("svfp", ".tmp").toFile()
        try {
            assertNull(Paths.topLevelFingerprint(file))
        } finally {
            file.delete()
        }
    }

    @Test
    fun `isInsideFolder gates the merge by folder membership`() {
        val root = Files.createTempDirectory("svin").toFile()
        val sub = File(root, "sub").apply { mkdirs() }
        try {
            val inside = File(sub, "x.jpg").apply { writeBytes(byteArrayOf(1)) }
            val outside = Files.createTempDirectory("svin-out").toFile()
            val sibling = File(outside, "y.jpg").apply { writeBytes(byteArrayOf(1)) }

            assertTrue(Paths.isInsideFolder(root, inside, recursive = true))
            // depth > 0 needs recursive=true:
            assertTrue(!Paths.isInsideFolder(root, inside, recursive = false))
            assertTrue(Paths.isInsideFolder(outside, sibling, recursive = false))
            assertTrue(!Paths.isInsideFolder(root, sibling, recursive = true))
            assertTrue(!Paths.isInsideFolder(root, root, recursive = true))
        } finally {
            root.deleteRecursively()
        }
    }
}
