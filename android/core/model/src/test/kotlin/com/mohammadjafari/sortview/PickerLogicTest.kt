package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.core.model.anchorStorageRoot
import com.mohammadjafari.sortview.core.model.canPickCurrentFolder
import com.mohammadjafari.sortview.core.model.matchVolumeRoot
import com.mohammadjafari.sortview.core.model.resolveNewFolderTarget
import com.mohammadjafari.sortview.core.model.resolveParentOrExit
import com.mohammadjafari.sortview.core.model.sanitizeRecentDirs
import com.mohammadjafari.sortview.core.model.shouldWarnOnRootPick
import com.mohammadjafari.sortview.core.model.volumeFreePercent
import com.mohammadjafari.sortview.core.model.volumeUsedFraction
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Pure-JVM tests for [PickerLogic] helpers extracted from `StoragePickerScreen`.
 */
class PickerLogicTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun matchVolumeRootPrefersDeepestContainingRoot() {
        val outer = tmp.newFolder("vol")
        val nested = File(outer, "subvol").apply { mkdirs() }
        val deep = File(nested, "DCIM/Camera").apply { mkdirs() }
        val other = tmp.newFolder("other")

        val volumes = listOf("outer" to outer, "nested" to nested)
        assertEquals("nested", matchVolumeRoot(volumes, deep) { it.second }?.first)
        assertEquals("outer", matchVolumeRoot(volumes, outer) { it.second }?.first)
        assertNull(matchVolumeRoot(volumes, other) { it.second })
    }

    @Test
    fun anchorStorageRootFindsChildOfStorageAndFallsBackOtherwise() {
        val sdChild = File("/storage/1234-ABCD/DCIM/Camera")
        assertEquals(File("/storage/1234-ABCD"), anchorStorageRoot(sdChild))

        val emulated = File("/storage/emulated/0/Download")
        assertEquals(File("/storage/emulated"), anchorStorageRoot(emulated))

        val unrelated = File("/data/local/tmp/foo")
        assertEquals(unrelated, anchorStorageRoot(unrelated))
    }

    @Test
    fun resolveParentOrExitWalksUpAndReturnsNullAtRoot() {
        val root = tmp.newFolder("root")
        val a = File(root, "a").apply { mkdirs() }
        val b = File(a, "b").apply { mkdirs() }

        assertEquals(a, resolveParentOrExit(b, root))
        assertEquals(root, resolveParentOrExit(a, root))
        assertNull(resolveParentOrExit(root, root))
        assertNull(resolveParentOrExit(null, root))
        assertNull(resolveParentOrExit(b, null))
    }

    @Test
    fun shouldWarnOnRootPickTriggersOnlyForSourceRootWithSubfolders() {
        val root = tmp.newFolder("root_warn")
        val child = File(root, "DCIM").apply { mkdirs() }

        assertTrue(shouldWarnOnRootPick(true, root, root, includeSubfolders = true))
        assertFalse(shouldWarnOnRootPick(false, root, root, includeSubfolders = true))
        assertFalse(shouldWarnOnRootPick(true, root, root, includeSubfolders = false))
        assertFalse(shouldWarnOnRootPick(true, child, root, includeSubfolders = true))
        assertFalse(shouldWarnOnRootPick(true, root, null, includeSubfolders = true))
    }

    @Test
    fun canPickCurrentFolderBlocksVolumeRootsOnlyForDestinations() {
        val root = tmp.newFolder("destination_root")
        val child = File(root, "Clips").apply { mkdir() }

        assertFalse(canPickCurrentFolder(root, root, allowRootPick = false))
        assertTrue(canPickCurrentFolder(child, root, allowRootPick = false))
        assertTrue(canPickCurrentFolder(root, root, allowRootPick = true))
        assertFalse(canPickCurrentFolder(null, root, allowRootPick = true))
        assertFalse(canPickCurrentFolder(child, null, allowRootPick = false))
    }

    @Test
    fun volumeUsageMathHandlesZeroNegativeAndFullBounds() {
        assertEquals(0f, volumeUsedFraction(0L, 0L), 0.0001f)
        assertEquals(0f, volumeUsedFraction(-10L, 5L), 0.0001f)
        assertEquals(0.75f, volumeUsedFraction(1000L, 250L), 0.0001f)
        assertEquals(1f, volumeUsedFraction(1000L, -50L), 0.0001f)
        assertEquals(0f, volumeUsedFraction(1000L, 2000L), 0.0001f)

        assertEquals(0, volumeFreePercent(0L, 0L))
        assertEquals(25, volumeFreePercent(1000L, 250L))
        assertEquals(0, volumeFreePercent(1000L, -100L))
        assertEquals(100, volumeFreePercent(1000L, 1500L))
    }

    @Test
    fun sanitizeRecentDirsDropsMissingDuplicatesAndDisallowedAndCapsAtMax() {
        val d1 = tmp.newFolder("r1")
        val d2 = tmp.newFolder("r2")
        val d3 = tmp.newFolder("r3")
        val blocked = tmp.newFolder("blocked")
        val regularFile = File(d1, "note.txt").apply { writeText("x") }
        val missing = File(tmp.root, "does-not-exist")

        val raw = listOf(
            d1.absolutePath,
            missing.absolutePath,
            regularFile.absolutePath,
            d1.absolutePath + "/.",
            blocked.absolutePath,
            d2.absolutePath,
            d3.absolutePath,
        )
        val out = sanitizeRecentDirs(raw, maxCount = 2) { it != blocked.canonicalFile }
        assertEquals(listOf(d1.canonicalFile, d2.canonicalFile), out)
    }

    @Test
    fun resolveNewFolderTargetSanitizesAndAvoidsExistingCollision() {
        val dir = tmp.newFolder("new_folder_parent")
        val first = resolveNewFolderTarget(dir, "Trips/2026")
        assertEquals("Trips2026", first.name)
        assertTrue(first.mkdirs())

        val second = resolveNewFolderTarget(dir, "Trips/2026")
        assertEquals("Trips2026 (1)", second.name)
    }
}
