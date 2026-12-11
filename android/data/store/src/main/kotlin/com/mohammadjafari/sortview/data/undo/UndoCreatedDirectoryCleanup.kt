package com.mohammadjafari.sortview.data.undo

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption

/** Removes only empty directories the journal proves were created by a completed/undone round. */
internal object UndoCreatedDirectoryCleanup {
    fun cleanup(
        round: JournalRound?,
        isStorageDirectoryAvailable: (File) -> Boolean = ::isAvailableDirectory,
    ): Int {
        round ?: return 0
        if (round.entries.any { it.state !in setOf(JournalEntryState.UNDONE, JournalEntryState.FAILED) }) return 0
        var removed = 0
        round.createdDirs.asReversed().forEach { path ->
            try {
                val directory = File(path)
                if (!isStorageDirectoryAvailable(directory) ||
                    !Files.isDirectory(directory.toPath(), LinkOption.NOFOLLOW_LINKS) ||
                    Files.isSymbolicLink(directory.toPath())
                ) return@forEach
                if (directory.list()?.isEmpty() == true && Files.deleteIfExists(directory.toPath())) removed++
            } catch (_: Exception) {
                // An unavailable volume or changed directory is preserved for a later recovery.
            }
        }
        return removed
    }

    private fun isAvailableDirectory(directory: File): Boolean = try {
        Files.isDirectory(directory.toPath(), LinkOption.NOFOLLOW_LINKS) &&
            !Files.isSymbolicLink(directory.toPath()) &&
            Files.isReadable(directory.toPath()) && Files.isWritable(directory.toPath())
    } catch (_: Exception) {
        false
    }
}
