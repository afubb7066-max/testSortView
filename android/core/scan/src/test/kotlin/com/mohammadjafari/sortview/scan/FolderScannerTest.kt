package com.mohammadjafari.sortview.scan

import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FolderScannerTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun nonRecursiveScanReturnsOnlyDirectFiles() = runBlocking {
        val root = tmp.newFolder("shallow")
        File(root, "top.txt").writeText("top")
        File(root, "nested").apply { mkdir() }.let { File(it, "deep.txt").writeText("deep") }
        val found = mutableListOf<String>()

        FolderScanner().scan(root, recursive = false) { found += it.name }

        assertEquals(listOf("top.txt"), found)
    }

    @Test
    fun recursiveScanIncludesNestedFilesButSkipsHeavyDirectories() = runBlocking {
        val root = tmp.newFolder("recursive")
        File(root, "top.txt").writeText("top")
        File(root, "nested").apply { mkdir() }.let { File(it, "deep.jpg").writeText("deep") }
        File(root, ".thumbnails").apply { mkdir() }.let { File(it, "ignored.jpg").writeText("cache") }
        val found = mutableListOf<String>()

        FolderScanner().scan(root, recursive = true) { found += it.name }

        assertEquals(setOf("top.txt", "deep.jpg"), found.toSet())
    }

    @Test
    fun invalidRootReportsNotADirectory() = runBlocking {
        val missing = File(tmp.root, "missing")

        try {
            FolderScanner().scan(missing, recursive = false) { }
            throw AssertionError("expected ScanException")
        } catch (error: ScanException) {
            assertEquals(ScanError.NOT_A_DIRECTORY, error.kind)
        }
    }

    @Test
    fun callbackMaySuspendWhileConsumingDiscoveredFiles() = runBlocking {
        val root = tmp.newFolder("streaming")
        File(root, "one.txt").writeText("one")
        File(root, "two.txt").writeText("two")
        val found = mutableListOf<String>()

        FolderScanner().scan(root, recursive = false) { file ->
            delay(1L)
            found += file.name
        }

        assertEquals(setOf("one.txt", "two.txt"), found.toSet())
        assertEquals(2, found.size)
    }

    @Test
    fun unreadableOrEmptyFolderReturnsWithoutInventingEntries() = runBlocking {
        val root = tmp.newFolder("empty")
        val found = mutableListOf<File>()

        FolderScanner().scan(root, recursive = true) { found += it }

        assertTrue(found.isEmpty())
    }
}
