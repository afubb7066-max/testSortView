package com.mohammadjafari.sortview.fs

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM regression coverage for Android's mounted-volume destination policy. */
class StorageDestinationValidatorTest {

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
