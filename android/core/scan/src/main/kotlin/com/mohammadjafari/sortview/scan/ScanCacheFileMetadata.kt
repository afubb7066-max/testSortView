package com.mohammadjafari.sortview.scan

import java.io.File

/**
 * Persist metadata captured on-demand by a metadata sort. Existing records for
 * still-listed files are retained, while removed paths are discarded. Call on
 * I/O: loading, freshness checks and writes all touch disk.
 */
fun ScanCache.saveFileMetadata(
    root: File,
    includeSubfolders: Boolean,
    filterText: String,
    updates: Map<String, FileMeta>,
) {
    if (updates.isEmpty()) return
    try {
        val cached = load(root, includeSubfolders, filterText) ?: return
        if (!cached.isFresh()) return
        val listedPaths = cached.files.toHashSet()
        val merged = cached.fileMetadata.filterKeys { it in listedPaths }.toMutableMap()
        updates.forEach { (path, meta) ->
            if (path in listedPaths) merged[path] = meta
        }
        save(
            root = root,
            includeSubfolders = includeSubfolders,
            filterText = filterText,
            files = cached.files,
            stamps = cached.stamps,
            fileMetadata = merged,
        )
    } catch (_: Exception) {
        // The cache is an optimization; metadata write failures are misses.
    }
}
