package com.mohammadjafari.sortview.ui.grid

import com.mohammadjafari.sortview.core.model.SortFile

/** Keep every accepted/in-flight file out of the grid; terminal failures are revealed by clearing the path. */
internal fun gridFilesVisibleDuringTransfer(
    files: List<SortFile>,
    pendingTransferPaths: Set<String>,
    movingPaths: Set<String>,
): List<SortFile> {
    if (pendingTransferPaths.isEmpty() && movingPaths.isEmpty()) return files
    return files.filterNot { it.path in pendingTransferPaths || it.path in movingPaths }
}
