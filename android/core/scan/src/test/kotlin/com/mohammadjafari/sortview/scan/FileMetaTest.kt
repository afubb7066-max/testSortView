package com.mohammadjafari.sortview.scan

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileMetaTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun readCapturesCanonicalIdentitySizeAndModificationTime() {
        val file = tmp.newFile("photo2.jpg").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }

        val meta = FileMeta.read(file)

        assertNotNull(meta)
        assertEquals(file.canonicalPath, meta!!.canonicalPath)
        assertEquals(4L, meta.sizeBytes)
        assertEquals(file.lastModified(), meta.lastModifiedMillis)
        assertTrue(meta.matchesOnDisk(file))
    }

    @Test
    fun zeroByteFilesAreValidButDirectoriesAndMissingPathsAreNot() {
        val empty = tmp.newFile("empty.bin")
        val directory = tmp.newFolder("folder")
        val missing = File(tmp.root, "missing.bin")

        assertEquals(0L, FileMeta.read(empty)?.sizeBytes)
        assertNull(FileMeta.read(directory))
        assertNull(FileMeta.read(missing))
    }

    @Test
    fun changedFileNoLongerMatchesCachedMetadata() {
        val file = tmp.newFile("mutable.txt").apply { writeText("a") }
        val meta = FileMeta.read(file)!!
        assertTrue(meta.matchesOnDisk(file))

        file.writeText("changed size")

        assertFalse(meta.matchesOnDisk(file))
        assertEquals(file.length(), FileMeta.read(file)!!.sizeBytes)
    }
}
