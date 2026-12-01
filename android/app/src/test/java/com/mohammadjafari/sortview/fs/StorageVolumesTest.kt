package com.mohammadjafari.sortview.fs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * v1.5.0: the pure contracts behind fs/StorageVolumes.kt — the discovery
 * the storage picker (v1.5.1 StoragePickerScreen) is built on. The
 * (StorageManager / getExternalFilesDirs) only feeds Files + removability
 * flags into these functions, so the whole pipeline is JVM-testable.
 */
class StorageVolumesTest {

    @get:Rule
    var tmp = TemporaryFolder()

    private fun newDir(name: String): File = tmp.newFolder(name)

    // ---------------- dedupeRoots ----------------

    @Test
    fun `dedupes by canonical path keeping first order`() {
        val root = newDir("vol")
        val sub = newDir("vol/sub")
        val again = File(root, "sub")
        val out = StorageVolumes.dedupeRoots(listOf(root, sub, again, null, File(root, "nope")))
        assertEquals(2, out.size)
        assertEquals(root.canonicalFile.absolutePath, out[0].canonicalFile.absolutePath)
        assertEquals(sub.canonicalFile.absolutePath, out[1].canonicalFile.absolutePath)
    }

    @Test
    fun `dedupe drops missing and file entries`() {
        val root = newDir("vol2")
        val missing = File(root, "ghost")
        val plainFile = File(root, "file.txt").apply { writeText("x") }
        val out = StorageVolumes.dedupeRoots(listOf(missing, plainFile, root))
        assertEquals(1, out.size)
        assertEquals(root.name, out[0].name)
    }

    // ---------------- classifyVolume ----------------

    @Test
    fun `primary emulation root is internal`() {
        val kind = StorageVolumes.classifyVolume(
            root = File("/storage/emulated/0"),
            primaryRoot = File("/storage/emulated/0"),
            removableFlag = null,
        )
        assertEquals(VolumeKind.INTERNAL, kind)
    }

    @Test
    fun `non removable flag forces internal`() {
        val kind = StorageVolumes.classifyVolume(
            root = File("/storage/XXXX-YYYY"),
            primaryRoot = File("/storage/emulated/0"),
            removableFlag = false,
        )
        assertEquals(VolumeKind.INTERNAL, kind)
    }

    @Test
    fun `unknown removable flag infers sd from uuid path`() {
        val kind = StorageVolumes.classifyVolume(
            root = File("/storage/9016-4EF8"),
            primaryRoot = File("/storage/emulated/0"),
            removableFlag = null,
        )
        assertEquals(VolumeKind.SD_CARD, kind)
    }

    @Test
    fun `usb hint in description wins over sd`() {
        val kind = StorageVolumes.classifyVolume(
            root = File("/storage/1234-ABCD"),
            primaryRoot = File("/storage/emulated/0"),
            removableFlag = true,
            descriptionHint = "USB drive",
        )
        assertEquals(VolumeKind.USB_OTG, kind)
    }

    @Test
    fun `usb hint inside the path is detected too`() {
        val kind = StorageVolumes.classifyVolume(
            root = File("/storage/usb-otg-1"),
            primaryRoot = null,
            removableFlag = true,
            descriptionHint = null,
        )
        assertEquals(VolumeKind.USB_OTG, kind)
    }

    @Test
    fun `removable without hints is an sd card`() {
        val kind = StorageVolumes.classifyVolume(
            root = File("/storage/AAAA-1111"),
            primaryRoot = null,
            removableFlag = true,
            descriptionHint = "SanDisk SD card",
        )
        assertEquals(VolumeKind.SD_CARD, kind)
    }

    // ---------------- volumeSpace ----------------

    @Test
    fun `space of a real temp dir is reported`() {
        val dir = newDir("space")
        val (total, free) = StorageVolumes.volumeSpace(dir)
        assertTrue("total=$total", total > 0)
        assertTrue("free=$free", free > 0)
        assertTrue(free <= total)
    }

    @Test
    fun `space of a missing dir is -1`() {
        val (total, free) = StorageVolumes.volumeSpace(File("/definitely/not/here"))
        assertEquals(-1L, total)
        assertEquals(-1L, free)
    }

    // ---------------- commonShortcuts ----------------

    @Test
    fun `shortcuts list only existing first-level folders naturally sorted`() {
        val vol = newDir("vol3")
        File(vol, "DCIM").mkdirs()
        File(vol, "Download").mkdirs()
        File(vol, "Zzz").mkdirs() // not a shortcut name
        File(vol, "Documents").mkdirs()
        val names = StorageVolumes.commonShortcuts(vol).map { it.name }
        assertEquals(listOf("DCIM", "Documents", "Download"), names)
    }

    @Test
    fun `shortcuts of an empty volume are empty`() {
        val vol = newDir("vol4")
        assertTrue(StorageVolumes.commonShortcuts(vol).isEmpty())
        assertTrue(StorageVolumes.commonShortcuts(File("/definitely/not/here")).isEmpty())
    }

    // ---------------- isOsLockedDir ----------------

    @Test
    fun `android data and obb are os locked`() {
        assertTrue(StorageVolumes.isOsLockedDir(File("/storage/emulated/0/Android/data")))
        assertTrue(StorageVolumes.isOsLockedDir(File("/storage/emulated/0/Android/obb")))
        assertTrue(StorageVolumes.isOsLockedDir(File("/storage/9016-4EF8/Android/data/com.example")))
    }

    @Test
    fun `everything else is browsable`() {
        assertTrue(!StorageVolumes.isOsLockedDir(File("/storage/emulated/0/Android")))
        assertTrue(!StorageVolumes.isOsLockedDir(File("/storage/emulated/0/AndroidX")))
        assertTrue(!StorageVolumes.isOsLockedDir(File("/storage/emulated/0/DCIM")))
        assertTrue(!StorageVolumes.isOsLockedDir(File("/storage/emulated/0/Download/mydata")))
        assertTrue(!StorageVolumes.isOsLockedDir(File("/storage/emulated/0")))
    }

    // ---------------- isFakeProbeVolume (v1.5.1) ----------------

    @Test
    fun `probe rejects the emulated and self system entries`() {
        // /storage/emulated is the emulation PARENT and /storage/self an OS
        // symlink farm — neither may ever become a volume card (and
        // therefore never an SD card) in the picker.
        assertTrue(StorageVolumes.isFakeProbeVolume(File("/storage/emulated")))
        assertTrue(StorageVolumes.isFakeProbeVolume(File("/storage/self")))
        assertTrue(StorageVolumes.isFakeProbeVolume(File("/storage/Emulated")))
        assertTrue(StorageVolumes.isFakeProbeVolume(File("/storage/SELF")))
    }

    @Test
    fun `probe keeps real volume roots`() {
        assertTrue(!StorageVolumes.isFakeProbeVolume(File("/storage/9016-4EF8")))
        assertTrue(!StorageVolumes.isFakeProbeVolume(File("/storage/1234-ABCD")))
        assertTrue(!StorageVolumes.isFakeProbeVolume(File("/storage/emulated/0")))
    }

    @Test
    fun `emulated and self paths classify as internal, never sd`() {
        // Belt-and-suspenders: even if a fake entry slipped through the
        // probe, the classifier must call the emulation shape internal.
        assertEquals(
            VolumeKind.INTERNAL,
            StorageVolumes.classifyVolume(
                root = File("/storage/emulated"),
                primaryRoot = null,
                removableFlag = null,
            ),
        )
        assertEquals(
            VolumeKind.INTERNAL,
            StorageVolumes.classifyVolume(
                root = File("/storage/emulated/0"),
                primaryRoot = null,
                removableFlag = null,
            ),
        )
    }
}
