package com.mohammadjafari.sortview.ui.feed

import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.media.groupForExtension
import com.mohammadjafari.sortview.scan.FileMeta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedSortEngineTest {

    @Test
    fun persistedModeKeysAreStableAndUnknownKeysFallBackToName() {
        assertEquals("random", FeedSortMode.RANDOM.storageKey)
        assertEquals(FeedSortMode.NEWEST, FeedSortMode.fromStorageKey("NEWEST"))
        assertEquals(FeedSortMode.NAME, FeedSortMode.fromStorageKey("unsupported"))
    }

    @Test
    fun nameAndTypeModesKeepExistingNaturalSortRules() {
        val files = listOf(file("frame10.jpg"), file("clip2.mp4"), file("frame2.jpg"), file("readme.txt"))

        assertEquals(
            listOf("clip2.mp4", "frame2.jpg", "frame10.jpg", "readme.txt"),
            names(FeedSortEngine.sort(files, FeedSortMode.NAME)),
        )
        assertEquals(
            listOf("frame2.jpg", "frame10.jpg", "clip2.mp4", "readme.txt"),
            names(FeedSortEngine.sort(files, FeedSortMode.TYPE)),
        )
    }

    @Test
    fun newestAndOldestUseMtimeWithUnknownMetadataLast() {
        val files = listOf(file("older.jpg"), file("newer.jpg"), file("middle.jpg"), file("unknown.jpg"))
        val metadata = mapOf(
            "/files/older.jpg" to meta("/canonical/older.jpg", size = 8, modified = 10),
            "/files/newer.jpg" to meta("/canonical/newer.jpg", size = 9, modified = 30),
            "/files/middle.jpg" to meta("/canonical/middle.jpg", size = 7, modified = 20),
        )

        assertEquals(
            listOf("newer.jpg", "middle.jpg", "older.jpg", "unknown.jpg"),
            names(FeedSortEngine.sort(files, FeedSortMode.NEWEST, metadata)),
        )
        assertEquals(
            listOf("older.jpg", "middle.jpg", "newer.jpg", "unknown.jpg"),
            names(FeedSortEngine.sort(files, FeedSortMode.OLDEST, metadata)),
        )
    }

    @Test
    fun largestAndSmallestUseSizeThenNaturalNameAndKeepUnknownLast() {
        val files = listOf(file("a2.bin"), file("a10.bin"), file("small.bin"), file("unknown.bin"))
        val metadata = mapOf(
            "/files/a2.bin" to meta("/canonical/a2.bin", size = 50, modified = 1),
            "/files/a10.bin" to meta("/canonical/a10.bin", size = 50, modified = 1),
            "/files/small.bin" to meta("/canonical/small.bin", size = 2, modified = 1),
        )

        assertEquals(
            listOf("a2.bin", "a10.bin", "small.bin", "unknown.bin"),
            names(FeedSortEngine.sort(files, FeedSortMode.LARGEST, metadata)),
        )
        assertEquals(
            listOf("small.bin", "a2.bin", "a10.bin", "unknown.bin"),
            names(FeedSortEngine.sort(files, FeedSortMode.SMALLEST, metadata)),
        )
    }

    @Test
    fun randomModeIsSeededCanonicalAndIndependentOfInputOrder() {
        val files = listOf(file("zeta"), file("alpha"), file("beta"), file("gamma"))
        val canonicalPaths = files.associate { file -> file.path to "/canonical/${file.name}" }
        val expected = listOf("zeta", "gamma", "alpha", "beta")

        val first = FeedSortEngine.sort(files, FeedSortMode.RANDOM, randomSeed = 42L, canonicalPaths = canonicalPaths)
        val reversedInput = FeedSortEngine.sort(files.reversed(), FeedSortMode.RANDOM, randomSeed = 42L, canonicalPaths = canonicalPaths)
        val differentSeed = FeedSortEngine.sort(files, FeedSortMode.RANDOM, randomSeed = 43L, canonicalPaths = canonicalPaths)

        assertEquals(expected, names(first))
        assertEquals(names(first), names(reversedInput))
        assertTrue(names(first) != names(differentSeed))
    }

    @Test
    fun randomTiesUseNaturalNameThenPathForAStableTotalOrder() {
        val files = listOf(
            SortFile("/z/frame10.jpg", "frame10.jpg", groupForExtension("jpg")),
            SortFile("/b/frame2.jpg", "frame2.jpg", groupForExtension("jpg")),
            SortFile("/a/frame2.jpg", "frame2.jpg", groupForExtension("jpg")),
        )
        val canonicalPaths = files.associate { it.path to "/canonical/same" }
        val expected = listOf("/a/frame2.jpg", "/b/frame2.jpg", "/z/frame10.jpg")

        assertEquals(expected, FeedSortEngine.sort(files, FeedSortMode.RANDOM, randomSeed = 5L, canonicalPaths = canonicalPaths).map { it.path })
        assertEquals(expected, FeedSortEngine.sort(files.reversed(), FeedSortMode.RANDOM, randomSeed = 5L, canonicalPaths = canonicalPaths).map { it.path })
    }

    private fun file(name: String): SortFile {
        val ext = name.substringAfterLast('.', "")
        return SortFile("/files/$name", name, groupForExtension(ext))
    }

    private fun names(files: List<SortFile>): List<String> = files.map { it.name }

    private fun meta(path: String, size: Long, modified: Long): FileMeta =
        FileMeta(path, sizeBytes = size, lastModifiedMillis = modified)
}
