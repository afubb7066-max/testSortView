package com.mohammadjafari.sortview.fs

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** JVM regression coverage for Android's mounted-volume destination policy. */
class StorageDestinationValidatorTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val internalRoot = File("/storage/emulated/0")
    private val validator = AndroidStorageDestinationValidator(
        loadVolumes = {
            listOf(
                StorageVolumeInfo(
                    root = internalRoot,
                    kind = VolumeKind.INTERNAL,
                    totalBytes = 100,
                    freeBytes = 50,
                    canWrite = true,
                ),
            )
        },
        isWritableDirectory = { true },
    )

    @Test
    fun `category destination uses the actual emulated user volume root`() {
        assertTrue(validator.isValidDestination(File("/storage/emulated/0/Clips")))
        assertFalse(validator.isValidDestination(File("/storage/emulated/Clips")))
        assertFalse(validator.isValidDestination(internalRoot))
    }

    @Test
    fun `writable child is accepted when mount root write probe is false`() {
        val root = tmp.newFolder("mounted_volume")
        val child = File(root, "Clips").apply { mkdir() }
        val validator = AndroidStorageDestinationValidator(
            loadVolumes = {
                listOf(
                    StorageVolumeInfo(
                        root = root,
                        kind = VolumeKind.INTERNAL,
                        totalBytes = 100,
                        freeBytes = 50,
                        canWrite = false,
                    ),
                )
            },
            isWritableDirectory = { it == child },
        )

        assertTrue(validator.isValidDestination(child))
        assertFalse(validator.isValidDestination(root))
    }

    @Test
    fun `internal destination is accepted when all-files access overrides a false canWrite probe`() {
        val root = tmp.newFolder("primary_storage")
        val pictures = File(root, "Pictures").apply { mkdir() }
        val notCreatedYet = File(pictures, "a")
        val validator = AndroidStorageDestinationValidator(
            loadVolumes = {
                listOf(
                    StorageVolumeInfo(
                        root = root,
                        kind = VolumeKind.INTERNAL,
                        totalBytes = 100,
                        freeBytes = 50,
                        canWrite = false,
                    ),
                )
            },
            isWritableDirectory = { false },
            hasBroadStorageWriteAccess = { true },
        )

        assertTrue(validator.isValidDestination(notCreatedYet))
    }

    @Test
    fun `broad storage access does not override a read-only removable volume`() {
        val root = tmp.newFolder("read_only_card")
        val child = File(root, "Pictures").apply { mkdir() }
        val validator = AndroidStorageDestinationValidator(
            loadVolumes = {
                listOf(StorageVolumeInfo(root, VolumeKind.SD_CARD, 100, 50, canWrite = false))
            },
            isWritableDirectory = { false },
            hasBroadStorageWriteAccess = { true },
        )

        assertFalse(validator.isValidDestination(child))
    }

    @Test
    fun `read-only destination directory is still rejected`() {
        val root = tmp.newFolder("mounted_read_only")
        val child = File(root, "Clips").apply { mkdir() }
        val validator = AndroidStorageDestinationValidator(
            loadVolumes = {
                listOf(
                    StorageVolumeInfo(root, VolumeKind.INTERNAL, 100, 50, canWrite = true),
                )
            },
            isWritableDirectory = { false },
        )

        assertFalse(validator.isValidDestination(child))
    }

    @Test
    fun `legacy category path beside emulated root is repaired under user root`() {
        val repaired = validator.repairMalformedDestination(
            File("/storage/emulated/Clips"),
            "Clips",
        )

        assertNotNull(repaired)
        assertEquals("/storage/emulated/0/Clips", repaired?.path)
        assertTrue(validator.isValidDestination(repaired!!))
    }
}
