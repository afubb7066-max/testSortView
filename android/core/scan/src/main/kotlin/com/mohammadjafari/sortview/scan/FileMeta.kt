package com.mohammadjafari.sortview.scan

import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes

/**
 * Lazily captured filesystem metadata used by feed sorting and quality filters.
 *
 * The key used in [ScanCache.CachedScan.fileMetadata] is the source listing's
 * exact path; [canonicalPath] is the stable identity used by deterministic
 * random ordering. Call [read] only when the user selects a mode that needs
 * metadata, and always from an I/O dispatcher.
 */
data class FileMeta(
    val canonicalPath: String,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
) {
    init {
        require(canonicalPath.isNotBlank()) { "canonicalPath must not be blank" }
        require(sizeBytes >= 0L) { "sizeBytes must be non-negative" }
    }

    /** Re-probes the file on the caller's thread before reusing a persisted value. */
    fun matchesOnDisk(file: File): Boolean = read(file) == this

    companion object {
        /**
         * Captures a regular file's canonical identity, byte size, and mtime.
         * Files that are missing, directories, or unreadable return null;
         * zero-byte files are valid metadata records.
         *
         * This performs filesystem I/O and must never run on the UI thread.
         */
        fun read(file: File): FileMeta? {
            val attributes = runCatching {
                Files.readAttributes(file.toPath(), BasicFileAttributes::class.java)
            }.getOrNull() ?: return null
            if (!attributes.isRegularFile) return null
            val canonicalPath = runCatching { file.canonicalPath }
                .getOrElse { runCatching { file.absolutePath }.getOrDefault(file.path) }
            return runCatching {
                FileMeta(canonicalPath, attributes.size(), attributes.lastModifiedTime().toMillis())
            }.getOrNull()
        }
    }
}
