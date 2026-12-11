package com.mohammadjafari.sortview.scan

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * v1.5.2 JVM tests for [ScanCache] — the disk-backed last-scan listing
 * that removes the "close the app, reopen, full rescan" cold-start cost.
 * All tests run against real temporary directories (no mocks): save →
 * load round trips, name-fingerprint freshness/staleness (including a
 * change in the SAME timestamp tick — the reason stamps are name hashes
 * instead of directory mtimes, which are 1 ms-granular on ext4 and 2 s
 * on FAT32 SD cards), the in-app restamp contract, corrupt-entry misses,
 * the 5-entry LRU cap, and a full "close & reopen" simulation against
 * the real [FolderScanner].
 */
class ScanCacheTest {

    @get:Rule
    val tmp = TemporaryFolder()

    // ---------------- round trips ----------------

    @Test
    fun roundTrip_basic() {
        val dir = tmp.newFolder("cache")
        val root = tmp.newFolder("root")
        val a = File(root, "a.jpg"); a.writeText("x")
        val b = File(root, "b.mp4"); b.writeText("y")
        val cache = ScanCache(dir)
        val files = listOf(a.absolutePath, b.absolutePath)
        val stamps = ScanCache.collectStamps(root, files)
        cache.save(root, includeSubfolders = false, filterText = "", files = files, stamps = stamps)

        val loaded = cache.load(root, includeSubfolders = false, filterText = "")
        assertTrue(loaded != null)
        assertEquals(files, loaded!!.files)
        assertEquals(stamps, loaded.stamps)
        assertEquals(root.path, loaded.rootPath)
        assertFalse(loaded.includeSubfolders)
        assertEquals("", loaded.filterText)
    }

    @Test
    fun roundTrip_hostileNames() {
        val dir = tmp.newFolder("cache")
        val root = tmp.newFolder("root")
        // Names the v1.3.1 fingerprint already had to survive; the cache
        // serialization must carry them byte-exactly too (writeUTF).
        val hostile = listOf(
            "tab\tinside.jpg",
            "new\nline.mp4",
            "quote\"and'apos.png",
            "unicode ﺎﻠﻋﺮﺒﻳﺓ 中文 🎬.mkv",
            "back\\slash.zip",
            "..dots..pdf",
        )
        val files = hostile.map { File(root, it).absolutePath }
        val cache = ScanCache(dir)
        cache.save(root, includeSubfolders = true, filterText = "jpg|png", files = files, stamps = mapOf(root.path to root.lastModified()))

        val loaded = cache.load(root, includeSubfolders = true, filterText = "jpg|png")
        assertTrue(loaded != null)
        assertEquals(hostile.map { File(root, it).absolutePath }, loaded!!.files)
    }

    @Test
    fun metadataRoundTripMergesOnlyPathsInTheCachedListing() {
        val dir = tmp.newFolder("cache")
        val root = tmp.newFolder("root")
        val a = File(root, "a.jpg").apply { writeText("a") }
        val b = File(root, "b.jpg").apply { writeText("bb") }
        val paths = listOf(a.absolutePath, b.absolutePath)
        val cache = ScanCache(dir)
        cache.save(root, false, "", paths, ScanCache.collectStamps(root, paths))
        val metaA = FileMeta.read(a)!!
        val metaB = FileMeta.read(b)!!

        cache.saveFileMetadata(root, false, "", mapOf(
            a.absolutePath to metaA,
            b.absolutePath to metaB,
            File(root, "not-listed.jpg").absolutePath to metaA,
        ))
        a.writeText("changed content")
        val updatedA = FileMeta.read(a)!!
        cache.saveFileMetadata(root, false, "", mapOf(a.absolutePath to updatedA))

        val loaded = cache.load(root, false, "")!!
        assertEquals(mapOf(a.absolutePath to updatedA, b.absolutePath to metaB), loaded.fileMetadata)
    }

    @Test
    fun versionOneListingLoadsWithNoFileMetadata() {
        val dir = tmp.newFolder("cache")
        val root = tmp.newFolder("root")
        val file = File(root, "legacy.jpg").apply { writeText("x") }
        val path = file.absolutePath
        val stamp = ScanCache.namesFingerprint(root)!!
        val entry = ScanCache.entryFile(dir, root)
        DataOutputStream(FileOutputStream(entry)).use { out ->
            out.writeInt(0x53565343)
            out.writeByte(1)
            out.writeUTF(root.path)
            out.writeBoolean(false)
            out.writeUTF("")
            out.writeInt(1)
            out.writeUTF(path)
            out.writeInt(1)
            out.writeUTF(root.path)
            out.writeLong(stamp)
        }

        val loaded = ScanCache(dir).load(root, false, "")
        assertEquals(listOf(path), loaded?.files)
        assertEquals(emptyMap<String, FileMeta>(), loaded?.fileMetadata)
    }

    @Test
    fun emptyFolder_roundTrip() {
        val dir = tmp.newFolder("cache")
        val root = tmp.newFolder("root") // every file moved away — the truthful cache is an empty list
        val cache = ScanCache(dir)
        cache.save(root, includeSubfolders = false, filterText = "", files = emptyList(), stamps = ScanCache.collectStamps(root, emptyList()))

        val loaded = cache.load(root, includeSubfolders = false, filterText = "")
        assertTrue(loaded != null)
        assertEquals(emptyList<String>(), loaded!!.files)
        assertTrue(loaded.isFresh())
    }

    // ---------------- parameter mismatches ----------------

    @Test
    fun subfolderFlagMismatch_misses() {
        val dir = tmp.newFolder("cache")
        val root = tmp.newFolder("root")
        val cache = ScanCache(dir)
        cache.save(root, includeSubfolders = false, filterText = "", files = emptyList(), stamps = mapOf(root.path to root.lastModified()))
        assertNull(cache.load(root, includeSubfolders = true, filterText = ""))
    }

    @Test
    fun filterMismatch_misses() {
        val dir = tmp.newFolder("cache")
        val root = tmp.newFolder("root")
        val cache = ScanCache(dir)
        cache.save(root, includeSubfolders = false, filterText = "jpg", files = emptyList(), stamps = mapOf(root.path to root.lastModified()))
        assertNull(cache.load(root, includeSubfolders = false, filterText = ""))
        assertNull(cache.load(root, includeSubfolders = false, filterText = "png"))
    }

    @Test
    fun unknownRoot_misses() {
        val dir = tmp.newFolder("cache")
        val root = tmp.newFolder("root")
        val cache = ScanCache(dir)
        cache.save(root, includeSubfolders = false, filterText = "", files = emptyList(), stamps = mapOf(root.path to root.lastModified()))
        assertNull(cache.load(tmp.newFolder("other"), includeSubfolders = false, filterText = ""))
    }

    // ---------------- freshness (one readdir per folder, never per file) ----------------

    @Test
    fun fresh_untouchedFolder() {
        val dir = tmp.newFolder("cache")
        val root = tmp.newFolder("root")
        val files = (1..50).map { File(root, "file_$it.jpg").apply { writeText("x$it") }.absolutePath }
        val cache = ScanCache(dir)
        cache.save(root, false, "", files, ScanCache.collectStamps(root, files))
        assertTrue(cache.load(root, false, "")!!.isFresh())
    }

    @Test
    fun stale_fileAddedToRoot() {
        val dir = tmp.newFolder("cache")
        val root = tmp.newFolder("root")
        val files = listOf(File(root, "a.jpg").apply { writeText("x") }.absolutePath)
        val cache = ScanCache(dir)
        cache.save(root, false, "", files, ScanCache.collectStamps(root, files))
        // A download lands while the app was closed.
        File(root, "new-download.mp4").writeText("y")
        assertFalse(cache.load(root, false, "")!!.isFresh())
    }

    @Test
    fun stale_fileRemovedFromRoot() {
        val dir = tmp.newFolder("cache")
        val root = tmp.newFolder("root")
        val f = File(root, "a.jpg"); f.writeText("x")
        val files = listOf(f.absolutePath)
        val cache = ScanCache(dir)
        cache.save(root, false, "", files, ScanCache.collectStamps(root, files))
        assertTrue(f.delete())
        assertFalse(cache.load(root, false, "")!!.isFresh())
    }

    @Test
    fun stale_fileRenamedInRoot() {
        val dir = tmp.newFolder("cache")
        val root = tmp.newFolder("root")
        val f = File(root, "a.jpg"); f.writeText("x")
        val cache = ScanCache(dir)
        cache.save(root, false, "", listOf(f.absolutePath), ScanCache.collectStamps(root, listOf(f.absolutePath)))
        val renamed = File(root, "b.jpg")
        assertTrue(f.renameTo(renamed))
        assertFalse(cache.load(root, false, "")!!.isFresh())
    }

    @Test
    fun stale_subfolderEntryChange() {
        val dir = tmp.newFolder("cache")
        val root = tmp.newFolder("root")
        val sub = File(root, "sub").apply { mkdirs() }
        val files = listOf(
            File(root, "top.jpg").apply { writeText("t") }.absolutePath,
            File(sub, "inner.mp4").apply { writeText("i") }.absolutePath,
        )
        val cache = ScanCache(dir)
        cache.save(root, true, "", files, ScanCache.collectStamps(root, files))
        // A change INSIDE an existing stamped subfolder (recursive scan).
        File(sub, "added.png").writeText("p")
        assertFalse(cache.load(root, true, "")!!.isFresh())
    }

    @Test
    fun stale_vanishedFolder() {
        val dir = tmp.newFolder("cache")
        val root = tmp.newFolder("root")
        val sub = File(root, "sub").apply { mkdirs() }
        val files = listOf(File(sub, "inner.mp4").apply { writeText("i") }.absolutePath)
        val cache = ScanCache(dir)
        cache.save(root, true, "", files, ScanCache.collectStamps(root, files))
        assertTrue(sub.deleteRecursively())
        assertFalse(cache.load(root, true, "")!!.isFresh())
    }

    // ---------------- the in-app restamp contract ----------------

    @Test
    fun restamp_clearsStaleness() {
        val dir = tmp.newFolder("cache")
        val root = tmp.newFolder("root")
        val f = File(root, "a.jpg"); f.writeText("x")
        val cache = ScanCache(dir)
        cache.save(root, false, "", listOf(f.absolutePath), ScanCache.collectStamps(root, listOf(f.absolutePath)))
        // The app itself moves the file out (in-app transfer): the LIVE
        // list already lost it, and the 1.5 s restamp must rewrite the
        // entry with stamps read from the CURRENT disk state — otherwise
        // every sorting session would leave a stale cache behind.
        assertTrue(f.delete())
        assertFalse(cache.load(root, false, "")!!.isFresh())
        val livePaths = emptyList<String>()
        cache.save(root, false, "", livePaths, ScanCache.collectStamps(root, livePaths))
        assertTrue(cache.load(root, false, "")!!.isFresh())
    }

    // ---------------- corrupt entries ----------------

    @Test
    fun garbageFile_misses() {
        val dir = tmp.newFolder("cache")
        val root = tmp.newFolder("root")
        val cache = ScanCache(dir)
        val entry = ScanCache.entryFile(dir, root)
        FileOutputStream(entry).use { it.write(byteArrayOf(0x53, 0x12, 0x00, 0x7F, 0x11, 0x22, 0x33)) } // random junk
        assertNull(cache.load(root, false, ""))
        // The dead entry is deleted on sight — no repeated parse cost.
        assertFalse(entry.exists())
    }

    @Test
    fun truncatedFile_misses() {
        val dir = tmp.newFolder("cache")
        val root = tmp.newFolder("root")
        val cache = ScanCache(dir)
        cache.save(root, false, "", listOf("/somewhere/a.jpg"), mapOf(root.path to root.lastModified()))
        val entry = ScanCache.entryFile(dir, root)
        val full = entry.readBytes()
        FileOutputStream(entry).use { it.write(full.copyOfRange(0, full.size / 2)) } // killed mid-write
        assertNull(cache.load(root, false, ""))
    }

    // ---------------- LRU cap ----------------

    @Test
    fun cap_fiveEntries_lruEviction() {
        val dir = tmp.newFolder("cache")
        val cache = ScanCache(dir)
        val roots = (1..6).map { i -> tmp.newFolder("root$i") }
        roots.forEachIndexed { i, root ->
            val f = File(root, "a.jpg"); f.writeText("x$i")
            cache.save(root, false, "", listOf(f.absolutePath), mapOf(root.path to root.lastModified()))
            Thread.sleep(15) // distinct mtimes for a deterministic eviction order
        }
        val entries = dir.listFiles { f -> f.isFile && f.name.endsWith(".scan") }!!.toList()
        assertEquals(ScanCache.MAX_ENTRIES, entries.size)
        // The OLDEST root (root1) fell off; the other five survive.
        assertNull(cache.load(roots[0], false, ""))
        for (i in 1..5) assertTrue(cache.load(roots[i], false, "") != null)
    }

    // ---------------- cache-directory migration ----------------

    @Test
    fun importEntriesFrom_legacyDirectory_keepsTheListingFresh() {
        val legacyDir = tmp.newFolder("legacy-cache")
        val persistentDir = tmp.newFolder("persistent-cache")
        val root = tmp.newFolder("root")
        val file = File(root, "same.jpg").apply { writeText("x") }
        val legacy = ScanCache(legacyDir)
        val paths = listOf(file.absolutePath)
        legacy.save(root, false, "", paths, ScanCache.collectStamps(root, paths))

        ScanCache(persistentDir).importEntriesFrom(legacyDir)

        val imported = ScanCache(persistentDir).load(root, false, "")
            ?: throw AssertionError("legacy scan entry was not imported")
        assertTrue(imported.isFresh())
        assertEquals(paths, imported.files)
    }

    // ---------------- close & reopen, end to end ----------------

    @Test
    fun closeReopen_simulation_withRealScanner() = runBlocking {
        val dir = tmp.newFolder("cache")
        val root = tmp.newFolder("root")
        val sub = File(root, "sub").apply { mkdirs() }
        val deep = File(sub, "deep").apply { mkdirs() }
        File(root, "top1.jpg").writeText("a")
        File(root, "top2.mp4").writeText("b")
        File(sub, "inner1.png").writeText("c")
        File(deep, "deep1.pdf").writeText("d")

        // Session 1: the real scanner lists the tree; the app saves the cache.
        val found1 = mutableListOf<File>()
        FolderScanner().scan(root, recursive = true) { found1.add(it) }
        val paths1 = found1.map { it.absolutePath }
        val cache = ScanCache(dir)
        cache.save(root, true, "", paths1, ScanCache.collectStamps(root, paths1))

        // Reopen: a NEW ScanCache instance = the process was killed.
        val reopened = ScanCache(dir)
        val cached = reopened.load(root, true, "")
        assertTrue(cached != null)
        assertTrue(cached!!.isFresh()) // nothing changed while the app was closed → NO rescan
        assertEquals(paths1.toSet(), cached.files.toSet())
        assertEquals(paths1.size, cached.files.size) // nothing dropped, nothing added

        // While closed, a file lands in an EXISTING subfolder → stale:
        // the cached list still shows, then one silent rescan settles it.
        File(sub, "added-while-closed.jpg").writeText("e")
        val stale = reopened.load(root, true, "")!!
        assertFalse(stale.isFresh())

        // The silent settle: real rescan + cache rewrite → fresh again,
        // and the new file is in the list.
        val found2 = mutableListOf<File>()
        FolderScanner().scan(root, recursive = true) { found2.add(it) }
        val paths2 = found2.map { it.absolutePath }
        assertEquals(paths1.size + 1, paths2.size)
        cache.save(root, true, "", paths2, ScanCache.collectStamps(root, paths2))
        assertTrue(reopened.load(root, true, "")!!.isFresh())
    }
}
