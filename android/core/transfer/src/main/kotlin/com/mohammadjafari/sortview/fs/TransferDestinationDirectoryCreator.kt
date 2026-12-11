package com.mohammadjafari.sortview.fs

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption

/** Creates only the target directory chain needed by an admitted transfer and journals ownership. */
internal object TransferDestinationDirectoryCreator {
    fun ensureWritable(
        destination: File,
        message: String,
        journal: TransferJournalCheckpoint?,
    ) {
        val missing = mutableListOf<File>()
        var existing = destination.absoluteFile
        while (!Files.exists(existing.toPath(), LinkOption.NOFOLLOW_LINKS)) {
            missing += existing
            existing = existing.parentFile ?: throw InvalidDestinationException(message)
        }
        if (!Files.isDirectory(existing.toPath(), LinkOption.NOFOLLOW_LINKS)) {
            throw InvalidDestinationException(message)
        }

        missing.asReversed().forEach { directory ->
            val created = try {
                directory.mkdir()
            } catch (_: Exception) {
                false
            }
            if (created) {
                try {
                    journal?.recordCreatedDirectory(directory)
                } catch (error: Exception) {
                    deleteIfEmpty(directory)
                    throw error
                }
            } else if (!Files.isDirectory(directory.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                throw InvalidDestinationException(message)
            }
        }

        val writable = try {
            Files.isDirectory(destination.toPath(), LinkOption.NOFOLLOW_LINKS) && destination.canWrite()
        } catch (_: Exception) {
            false
        }
        if (!writable) throw InvalidDestinationException(message)
    }

    private fun deleteIfEmpty(directory: File) {
        try {
            if (Files.isDirectory(directory.toPath(), LinkOption.NOFOLLOW_LINKS) &&
                directory.list()?.isEmpty() == true
            ) Files.deleteIfExists(directory.toPath())
        } catch (_: Exception) {
        }
    }
}
