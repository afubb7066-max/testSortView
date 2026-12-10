package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.fs.Filters
import com.mohammadjafari.sortview.scan.FolderScanner
import java.io.File
import kotlinx.coroutines.flow.StateFlow

/** Builds a fresh filtered/sorted listing for cache refreshes without owning controller state. */
internal object SilentFolderListing {
    suspend fun scan(
        state: StateFlow<SortUiState>,
        folder: File,
        fileToSortFile: (File) -> SortFile,
    ): List<SortFile> {
        val exts = Filters.parseExtensionFilter(state.value.filterText)
        val buffer = mutableListOf<SortFile>()
        FolderScanner().scan(folder, state.value.includeSubfolders) { file ->
            if (exts.isNotEmpty() && Filters.suffixOf(file.name) !in exts) return@scan
            buffer.add(fileToSortFile(file))
        }
        val mode = if (state.value.sortByName) Filters.Mode.NAME else Filters.Mode.TYPE
        return buffer.sortedWith(Comparator { a, b -> Filters.compare(a.name, b.name, mode) })
    }
}
