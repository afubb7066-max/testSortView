package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.fs.TransferSpaceCheck
import com.mohammadjafari.sortview.fs.TransferSpaceDecision
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TransferSpaceCheckTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun filesystemInspectionRunsOnIoDispatcher() = runBlocking {
        val sourceDir = tmp.newFolder("source")
        val destination = tmp.newFolder("destination")
        val source = File(sourceDir, "video.mp4").apply { writeText("v") }
        val callerThread = Thread.currentThread()
        var inspectedThread: Thread? = null
        TransferSpaceCheck(
            ioDispatcher = Dispatchers.IO,
            sameVolume = { _, _ -> true },
            sourceReadable = { inspectedThread = Thread.currentThread(); it.isFile },
        ).check(listOf(source.path), destination)

        assertFalse("filesystem inspection must not use the caller thread", inspectedThread === callerThread)
    }

    @Test
    fun sameVolumeRenameNeedsNoFreeSpaceProbe() = runBlocking {
        val sourceDir = tmp.newFolder("source")
        val destination = tmp.newFolder("destination")
        val source = File(sourceDir, "video.mp4").apply { writeBytes(ByteArray(32)) }
        var capacityReads = 0
        val check = TransferSpaceCheck(
            ioDispatcher = Dispatchers.Unconfined,
            sameVolume = { _, _ -> true },
            totalSpace = { capacityReads++; error("same-volume move must not query capacity") },
            usableSpace = { capacityReads++; error("same-volume move must not query capacity") },
        ).check(listOf(source.path), destination)

        assertEquals(TransferSpaceDecision.READY, check.decision)
        assertEquals(listOf(source.path), check.transferablePaths)
        assertEquals(0L, check.requiredBytes)
        assertNull(check.availableBytes)
        assertEquals(0, capacityReads)
    }

    @Test
    fun perSourceDateDestinationOverridesTheCategoryRootForSameFolderChecks() = runBlocking {
        val destination = tmp.newFolder("date-category")
        val source = File(destination, "already-in-category.jpg").apply { writeText("x") }
        val dateFolder = File(destination, "2024")
        var inspectedDestination: File? = null

        val check = TransferSpaceCheck(
            ioDispatcher = Dispatchers.Unconfined,
            sameVolume = { _, target -> inspectedDestination = target; true },
        ).check(
            listOf(source.path),
            destination,
            mapOf(source.path to dateFolder),
        )

        assertEquals(TransferSpaceDecision.READY, check.decision)
        assertTrue(check.sameFolderPaths.isEmpty())
        assertEquals(listOf(source.path), check.sameVolumePaths)
        assertEquals(dateFolder, inspectedDestination)
    }

    @Test
    fun sameFolderFilesAreSkippedBeforeVolumeOrCapacityChecks() = runBlocking {
        val destination = tmp.newFolder("destination")
        val source = File(destination, "already.jpg").apply { writeText("x") }
        val check = TransferSpaceCheck(
            ioDispatcher = Dispatchers.Unconfined,
            sameVolume = { _, _ -> error("same-folder files are not transfer candidates") },
            totalSpace = { error("same-folder files need no capacity probe") },
            usableSpace = { error("same-folder files need no capacity probe") },
        ).check(listOf(source.path), destination)

        assertEquals(TransferSpaceDecision.NO_VALID_SOURCES, check.decision)
        assertEquals(listOf(source.path), check.sameFolderPaths)
        assertTrue(check.transferablePaths.isEmpty())
    }

    @Test
    fun insufficientCrossVolumeSpaceBlocksOnlyCopyPaths() = runBlocking {
        val internal = tmp.newFolder("internal")
        val sdCard = tmp.newFolder("sd-card")
        val destination = tmp.newFolder("destination")
        val rename = File(internal, "rename.jpg").apply { writeBytes(ByteArray(3)) }
        val copy = File(sdCard, "copy.mp4").apply { writeBytes(ByteArray(11)) }
        val check = TransferSpaceCheck(
            ioDispatcher = Dispatchers.Unconfined,
            sameVolume = { source, _ -> source.parentFile?.name == "internal" },
            totalSpace = { 10_000_000L },
            usableSpace = { TransferSpaceCheck.MINIMUM_SAFETY_MARGIN_BYTES },
        ).check(listOf(rename.path, copy.path), destination)

        assertEquals(TransferSpaceDecision.INSUFFICIENT_SPACE, check.decision)
        assertEquals(listOf(rename.path), check.sameVolumePaths)
        assertEquals(listOf(copy.path), check.copyPaths)
        assertEquals(copy.length(), check.requiredBytes)
        assertEquals(TransferSpaceCheck.MINIMUM_SAFETY_MARGIN_BYTES, check.safetyMarginBytes)
        assertEquals(listOf(rename.path), check.transferablePaths)
        assertEquals(listOf(copy.path), check.blockedBySpacePaths)
    }

    @Test
    fun sufficientCrossVolumeSpaceIncludesSafetyMargin() = runBlocking {
        val sourceDir = tmp.newFolder("sd")
        val destination = tmp.newFolder("destination")
        val source = File(sourceDir, "large.bin").apply { writeBytes(ByteArray(100)) }
        val required = source.length()
        val free = required + maxOf(TransferSpaceCheck.MINIMUM_SAFETY_MARGIN_BYTES, required / 20L)
        val check = TransferSpaceCheck(
            ioDispatcher = Dispatchers.Unconfined,
            sameVolume = { _, _ -> false },
            totalSpace = { free * 2 },
            usableSpace = { free },
        ).check(listOf(source.path), destination)

        assertEquals(TransferSpaceDecision.READY, check.decision)
        assertEquals(free, check.availableBytes)
        assertEquals(listOf(source.path), check.transferablePaths)
    }

    @Test
    fun unknownCapacityBlocksCopyButAllowsSameVolumeRename() = runBlocking {
        val internal = tmp.newFolder("internal")
        val sdCard = tmp.newFolder("sd")
        val destination = tmp.newFolder("destination")
        val rename = File(internal, "same.txt").apply { writeText("same") }
        val copy = File(sdCard, "other.txt").apply { writeText("copy") }
        val check = TransferSpaceCheck(
            ioDispatcher = Dispatchers.Unconfined,
            sameVolume = { source, _ -> source.parentFile?.name == "internal" },
            totalSpace = { 0L },
            usableSpace = { -1L },
        ).check(listOf(rename.path, copy.path), destination)

        assertEquals(TransferSpaceDecision.UNKNOWN_SPACE, check.decision)
        assertEquals(listOf(rename.path), check.transferablePaths)
        assertEquals(listOf(copy.path), check.blockedBySpacePaths)
        assertNull(check.availableBytes)
    }

    @Test
    fun nonExistingDestinationUsesNearestExistingDirectoryForCapacity() = runBlocking {
        val sourceDir = tmp.newFolder("source")
        val source = File(sourceDir, "copy.bin").apply { writeText("data") }
        val destination = File(tmp.root, "new/category")
        val free = source.length() + TransferSpaceCheck.MINIMUM_SAFETY_MARGIN_BYTES
        val check = TransferSpaceCheck(
            ioDispatcher = Dispatchers.Unconfined,
            sameVolume = { _, _ -> false },
            totalSpace = { assertEquals(tmp.root, it); free * 2 },
            usableSpace = { assertEquals(tmp.root, it); free },
        ).check(listOf(source.path), destination)

        assertEquals(TransferSpaceDecision.READY, check.decision)
        assertEquals(listOf(source.path), check.transferablePaths)
    }

    @Test
    fun missingSourcesAreReportedWithoutBlockingValidFiles() = runBlocking {
        val sourceDir = tmp.newFolder("source")
        val destination = tmp.newFolder("destination")
        val valid = File(sourceDir, "valid.jpg").apply { writeText("ok") }
        val missing = File(sourceDir, "gone.jpg")
        val check = TransferSpaceCheck(
            ioDispatcher = Dispatchers.Unconfined,
            sameVolume = { _, _ -> true },
        ).check(listOf(missing.path, valid.path), destination)

        assertEquals(TransferSpaceDecision.READY, check.decision)
        assertEquals(listOf(missing.path), check.missingPaths)
        assertEquals(listOf(valid.path), check.transferablePaths)
    }

    @Test
    fun invalidDestinationAndNoSourcesFailClosed() = runBlocking {
        val sourceDir = tmp.newFolder("source")
        val source = File(sourceDir, "a.txt").apply { writeText("a") }
        val fileDestination = File(tmp.root, "not-a-directory").apply { writeText("file") }
        val invalid = TransferSpaceCheck(ioDispatcher = Dispatchers.Unconfined)
            .check(listOf(source.path), fileDestination)
        val empty = TransferSpaceCheck(ioDispatcher = Dispatchers.Unconfined)
            .check(emptyList(), tmp.root)

        assertEquals(TransferSpaceDecision.INVALID_DESTINATION, invalid.decision)
        assertFalse(invalid.destinationUsable)
        assertEquals(TransferSpaceDecision.NO_VALID_SOURCES, empty.decision)
        assertTrue(empty.transferablePaths.isEmpty())
    }

    @Test
    fun sizeOverflowCannotBeDeclaredSafeEvenWithHugeReportedSpace() = runBlocking {
        val sourceDir = tmp.newFolder("source")
        val destination = tmp.newFolder("destination")
        val source = File(sourceDir, "sparse.bin").apply { writeText("x") }
        val check = TransferSpaceCheck(
            ioDispatcher = Dispatchers.Unconfined,
            sameVolume = { _, _ -> false },
            sourceLength = { Long.MAX_VALUE },
            totalSpace = { Long.MAX_VALUE },
            usableSpace = { Long.MAX_VALUE },
        ).check(listOf(source.path), destination)

        assertEquals(TransferSpaceDecision.INSUFFICIENT_SPACE, check.decision)
        assertTrue(check.transferablePaths.isEmpty())
    }
}
