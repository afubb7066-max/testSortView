package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.MsgKey
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.model.statusOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** Owns the confirmation and disk/memory clear workflow for generated thumbnails. */
class ThumbnailCacheController(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<SortUiState>,
    private val thumbs: ThumbPort<*>,
    private val thumbsDir: File,
    private val scanFolder: () -> Unit,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) {
    fun startClearThumbnailCache() {
        state.update { it.copy(confirmClearThumbs = true) }
    }

    fun dismissClearThumbnailCache() {
        state.update { it.copy(confirmClearThumbs = false) }
    }

    fun clearThumbnailCache() {
        state.update { it.copy(confirmClearThumbs = false) }
        scope.launch(Dispatchers.IO) {
            try {
                thumbsDir.mkdirs()
                var deleted = 0
                var total = 0L
                for (file in thumbsDir.listFiles() ?: emptyArray()) {
                    try {
                        if (file.isFile) {
                            total += file.length()
                            if (file.delete()) deleted++
                        }
                    } catch (_: Exception) {
                    }
                }
                thumbs.invalidate()
                val mb = String.format(Locale.US, "%.1f", total / (1024.0 * 1024.0))
                withContext(mainDispatcher) {
                    state.update {
                        it.copy(status = statusOf(MsgKey.MSG_THUMB_CLEARED, "n" to deleted, "mb" to mb))
                    }
                }
                scanFolder()
            } catch (error: Exception) {
                withContext(mainDispatcher) {
                    state.update {
                        it.copy(status = statusOf(MsgKey.ERR_THUMB_CLEAR, "e" to (error.message ?: error.toString())))
                    }
                }
            }
        }
    }
}
