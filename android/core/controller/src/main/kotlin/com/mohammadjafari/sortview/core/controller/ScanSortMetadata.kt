package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.scan.FileMeta
import com.mohammadjafari.sortview.scan.ScanCache
import com.mohammadjafari.sortview.scan.saveFileMetadata
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/** On-demand filesystem inputs used by the feed's metadata-aware sort modes. */
internal class ScanSortMetadata(
    private val state: StateFlow<SortUiState>,
    private val cache: ScanCache,
) {
    /** Read current size/mtime on IO and persist changed metadata only for a fresh cached listing. */
    suspend fun fileMetadata(files: List<SortFile>): Map<String, FileMeta> = withContext(Dispatchers.IO) {
        if (files.isEmpty()) return@withContext emptyMap()
        val snapshot = state.value
        val folder = snapshot.candidateFolder.takeIf { it.isNotBlank() }?.let(::File)
            ?: return@withContext emptyMap()
        val cached = runCatching {
            cache.load(folder, snapshot.includeSubfolders, snapshot.filterText)
        }.getOrNull()
        val requestedPaths = files.mapTo(HashSet()) { it.path }
        val cacheCanBeUpdated = cached?.let { listing ->
            listing.isFresh() && requestedPaths.all { it in listing.files }
        } == true
        val result = LinkedHashMap<String, FileMeta>(files.size)
        val updates = LinkedHashMap<String, FileMeta>()
        val context = currentCoroutineContext()
        files.forEach { file ->
            context.ensureActive()
            val metadata = FileMeta.read(File(file.path)) ?: return@forEach
            result[file.path] = metadata
            if (cacheCanBeUpdated && cached?.fileMetadata?.get(file.path) != metadata) {
                updates[file.path] = metadata
            }
        }
        val latest = state.value
        if (updates.isNotEmpty() &&
            latest.candidateFolder == snapshot.candidateFolder &&
            latest.includeSubfolders == snapshot.includeSubfolders &&
            latest.filterText == snapshot.filterText
        ) {
            cache.saveFileMetadata(folder, snapshot.includeSubfolders, snapshot.filterText, updates)
        }
        result
    }

    /** Resolve canonical identities for deterministic RANDOM ordering without reading size/mtime. */
    suspend fun canonicalPaths(files: List<SortFile>): Map<String, String> = withContext(Dispatchers.IO) {
        val context = currentCoroutineContext()
        buildMap(files.size) {
            files.forEach { file ->
                context.ensureActive()
                val source = File(file.path)
                val canonical = runCatching { source.canonicalPath }
                    .getOrElse { source.absoluteFile.toPath().normalize().toString() }
                put(file.path, canonical)
            }
        }
    }
}
