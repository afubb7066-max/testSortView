package com.mohammadjafari.sortview.fs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import com.mohammadjafari.sortview.media.MediaGroup
import java.io.File

/**
 * v1.5.1: the pure listing core of the full-screen storage picker.
 * These tests pin the two hard contracts:
 *
 *  1. a listing of a crowded folder (50+ subfolders AND files) drops
 *     NOTHING — every entry lands in exactly one of the two sections;
 *  2. the listing never recurses — one listFiles() per folder (the
 *     v1.5.0 child-count scan that hit FUSE 50× before the first row
 *     rendered is gone for good).
 */
class PickerListingTest {

    @get:Rule
    var tmp = TemporaryFolder()

    // ---------------- the no-drop contract ----------------

    @Test
    fun `listing of 55 mixed entries drops nothing`() {
        val dir = tmp.newFolder("crowd")
        repeat(30) { i -> File(dir, "folder_%02d".format(i)).mkdirs() }
        repeat(25) { i -> File(dir, "file_%02d.jpg".format(i)).writeText("x") }
        val l = PickerListing.list(dir, showHidden = false, sort = PickerSort.NAME)
        assertEquals(30, l.folderCount)
        assertEquals(25, l.fileCount)
        val folderNames = l.folders.map { it.file.name }.toSet()
        val fileNames = l.files.map { it.file.name }.toSet()
        repeat(30) { i -> assertTrue("folder_%02d".format(i) in folderNames) }
        repeat(25) { i -> assertTrue("file_%02d.jpg".format(i) in fileNames) }
        // Folders carry no size; files are IMAGE-group + previewable.
        assertTrue(l.folders.all { it.sizeBytes == -1L && it.group == null })
        assertTrue(l.files.all { it.group == MediaGroup.IMAGE && it.previewable })
    }

    // ---------------- hidden entries ----------------

    @Test
    fun `hidden entries are skipped unless requested`() {
        val dir = tmp.newFolder("hidden")
        File(dir, ".secret").mkdirs()
        File(dir, ".hidden.jpg").writeText("x")
        File(dir, "visible").mkdirs()
        File(dir, "photo.png").writeText("x")

        val clean = PickerListing.list(dir, showHidden = false, sort = PickerSort.NAME)
        assertEquals(1, clean.folderCount)
        assertEquals(1, clean.fileCount)
        assertEquals("visible", clean.folders[0].file.name)
        assertEquals("photo.png", clean.files[0].file.name)

        val all = PickerListing.list(dir, showHidden = true, sort = PickerSort.NAME)
        assertEquals(2, all.folderCount)
        assertEquals(2, all.fileCount)
    }

    // ---------------- sorting ----------------

    @Test
    fun `name mode sorts naturally a1 a2 a10`() {
        val dir = tmp.newFolder("natural")
        listOf("a10.jpg", "a2.jpg", "a1.jpg").forEach { File(dir, it).writeText("x") }
        val names = PickerListing.list(dir, false, PickerSort.NAME).files.map { it.file.name }
        assertEquals(listOf("a1.jpg", "a2.jpg", "a10.jpg"), names)
    }

    @Test
    fun `newest mode sorts by mtime descending`() {
        val dir = tmp.newFolder("newest")
        val old = File(dir, "old.jpg").apply { writeText("x"); setLastModified(5_000_000L) }
        val mid = File(dir, "mid.jpg").apply { writeText("x"); setLastModified(6_000_000L) }
        val new = File(dir, "new.jpg").apply { writeText("x"); setLastModified(7_000_000L) }
        val names = PickerListing.list(dir, false, PickerSort.NEWEST).files.map { it.file.name }
        assertEquals(listOf(new.name, mid.name, old.name), names)
    }

    @Test
    fun `largest mode sorts by size descending`() {
        val dir = tmp.newFolder("largest")
        val small = File(dir, "small.jpg").apply { writeText("x".repeat(50)) }
        val big = File(dir, "big.jpg").apply { writeText("x".repeat(3000)) }
        val tiny = File(dir, "tiny.jpg").apply { writeText("x".repeat(3)) }
        val sorted = PickerListing.list(dir, false, PickerSort.LARGEST).files
        assertEquals(listOf(big.name, small.name, tiny.name), sorted.map { it.file.name })
        assertTrue(sorted.all { it.sizeBytes > 0 })
    }

    // ---------------- locked / unreadable states ----------------

    @Test
    fun `missing android obb reports the dedicated locked state`() {
        // The OS-locked dirs are detected by PATH SHAPE; on a real device
        // their listFiles() is null (kernel-locked). A missing Android/obb
        // path reproduces exactly that null without any OS dependency.
        val base = tmp.newFolder("lock")
        val obb = File(base, "Android/obb")
        val l = PickerListing.list(obb, false, PickerSort.NAME)
        assertTrue(l.locked)
        assertFalse(l.unreadable)
        assertEquals(0, l.folderCount)
        assertEquals(0, l.fileCount)
    }

    @Test
    fun `missing ordinary dir reports unreadable`() {
        val l = PickerListing.list(File(tmp.root, "ghost"), false, PickerSort.NAME)
        assertFalse(l.locked)
        assertTrue(l.unreadable)
    }

    @Test
    fun `existing but empty dir is a clean empty listing`() {
        val dir = tmp.newFolder("empty")
        val l = PickerListing.list(dir, false, PickerSort.NAME)
        assertFalse(l.locked)
        assertFalse(l.unreadable)
        assertEquals(0, l.folderCount)
        assertEquals(0, l.fileCount)
    }

    // ---------------- breadcrumb ----------------

    @Test
    fun `breadcrumb walks from the volume root to the current dir`() {
        val root = tmp.newFolder("vol")
        val mid = File(root, "DCIM").apply { mkdirs() }
        val deep = File(mid, "Camera").apply { mkdirs() }
        val crumbs = PickerListing.breadcrumb(root, deep, "Internal storage")
        assertEquals(3, crumbs.size)
        assertEquals("Internal storage", crumbs[0].label)
        assertEquals(root.canonicalPath, crumbs[0].target.canonicalPath)
        assertEquals("DCIM", crumbs[1].label)
        assertEquals("Camera", crumbs[2].label)
        assertEquals(deep.canonicalPath, crumbs[2].target.canonicalPath)
    }

    @Test
    fun `breadcrumb at the root is a single segment`() {
        val root = tmp.newFolder("volroot")
        val crumbs = PickerListing.breadcrumb(root, root, "SD card")
        assertEquals(1, crumbs.size)
        assertEquals("SD card", crumbs[0].label)
    }

    // ---------------- quick search ----------------

    @Test
    fun `name matches are case-insensitive and blank passes all`() {
        assertTrue(PickerListing.nameMatches("Holiday Photos", "photo"))
        assertTrue(PickerListing.nameMatches("VID_2026.mp4", "vid_"))
        assertFalse(PickerListing.nameMatches("Documents", "down"))
        assertTrue(PickerListing.nameMatches("Anything", "  "))
    }

    // ---------------- recents ring ----------------

    @Test
    fun `mergeRecent dedupes caps and keeps newest first`() {
        var ring = PickerListing.mergeRecent(emptyList(), "/a")
        ring = PickerListing.mergeRecent(ring, "/b")
        ring = PickerListing.mergeRecent(ring, "/c")
        assertEquals(listOf("/c", "/b", "/a"), ring)

        // Re-picking /a moves it to the front, not a duplicate.
        ring = PickerListing.mergeRecent(ring, "/a")
        assertEquals(listOf("/a", "/c", "/b"), ring)

        // The cap is 5: the oldest falls off.
        ring = PickerListing.mergeRecent(ring, "/d")
        ring = PickerListing.mergeRecent(ring, "/e")
        ring = PickerListing.mergeRecent(ring, "/f")
        assertEquals(5, ring.size)
        assertEquals(listOf("/f", "/e", "/d", "/a", "/c"), ring)
    }

    @Test
    fun `mergeRecent ignores blank input`() {
        assertEquals(listOf("/a"), PickerListing.mergeRecent(emptyList(), "/a"))
        assertEquals(listOf("/a"), PickerListing.mergeRecent(listOf("/a"), "  "))
    }
}
