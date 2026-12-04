package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.FeedRestoreMerger
import com.mohammadjafari.sortview.core.model.MsgKey
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.model.statusOf
import com.mohammadjafari.sortview.data.UndoCoordinator
import com.mohammadjafari.sortview.fs.Filters
import com.mohammadjafari.sortview.fs.Paths
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption

/** Filesystem restoration and UI-state reconciliation for completed undo rounds. */
internal class UndoRestorer(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<SortUiState>,
    private val scan: ScanPort,
    private val undo: UndoCoordinator,
    private val scanMediaPaths: (List<String>) -> Unit,
    private val mainDispatcher: CoroutineDispatcher,
) {
    fun run(batch: List<Pair<String, String>>) {
        undo.setBusy(true)
        refreshUndoState()
        state.update { it.copy(status = statusOf(MsgKey.MSG_UNDOING_LAST_MOVE)) }
        scope.launch(Dispatchers.IO) {
            val restored = mutableListOf<Pair<String, String>>()
            val failed = mutableListOf<Pair<String, String>>()
            val gone = mutableListOf<Pair<String, String>>()
            for ((src, dst) in batch) {
                try {
                    val dstFile = File(dst)
                    val srcFile = File(src)
                    if (!dstFile.isFile) {
                        gone.add(src to dst)
                        continue
                    }
                    srcFile.parentFile?.mkdirs()
                    val target = if (srcFile.exists()) Paths.uniqueDestination(srcFile) else srcFile
                    restoreMove(dstFile, target)
                    restored.add(src to target.path)
                } catch (_: Exception) {
                    failed.add(src to dst)
                }
            }
            withContext(mainDispatcher) { finish(restored, failed, gone) }
        }
    }

    private fun restoreMove(source: File, target: File) {
        if (source.renameTo(target)) return
        try {
            FileChannel.open(target.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE).use { channel ->
                FileInputStream(source).use { input ->
                    val buffer = ByteArray(Paths.TRANSFER_CHUNK_SIZE)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        var written = 0
                        while (written < count) {
                            written += channel.write(ByteBuffer.wrap(buffer, written, count - written))
                        }
                    }
                }
                channel.force(true)
                if (channel.size() != source.length()) throw IOException("undo copy size mismatch")
            }
            Paths.forceUnlink(source)
        } catch (error: Throwable) {
            try {
                if (target.exists()) Paths.forceUnlink(target)
            } catch (_: Exception) {
            }
            throw error
        }
    }

    private fun finish(
        restored: List<Pair<String, String>>,
        failed: List<Pair<String, String>>,
        gone: List<Pair<String, String>>,
    ) {
        undo.setBusy(false)
        if (failed.isNotEmpty()) undo.requeueRetry(failed.filter { File(it.second).isFile })
        scan.statusAfterRescan = when {
            restored.isNotEmpty() && failed.isNotEmpty() -> statusOf(
                MsgKey.MSG_UNDONE_RESTORED_KEPT, "n" to restored.size, "m" to failed.size,
            )
            restored.isNotEmpty() && gone.isNotEmpty() -> statusOf(
                MsgKey.MSG_UNDONE_BACK_MOVED, "n" to restored.size, "m" to gone.size,
            )
            restored.isNotEmpty() -> statusOf(MsgKey.MSG_UNDONE_BACK_N, "n" to restored.size)
            failed.isNotEmpty() -> statusOf(MsgKey.MSG_NOTHING_STILL_IN_CATEGORY)
            gone.isNotEmpty() -> statusOf(MsgKey.MSG_NOTHING_NO_LONGER_IN_CATEGORY)
            else -> null
        }
        scanMedia((restored + failed + gone).flatMap { listOf(it.first, it.second) })
        refreshUndoState()

        val after = scan.statusAfterRescan
        scan.statusAfterRescan = null
        val st = state.value
        val extensions = Filters.parseExtensionFilter(st.filterText)
        val mode = if (st.sortByName) Filters.Mode.NAME else Filters.Mode.TYPE
        val added = restored.mapNotNull { (_, target) ->
            val file = File(target)
            if (!file.isFile) return@mapNotNull null
            if (!Paths.isInsideFolder(File(st.candidateFolder), file, st.includeSubfolders)) return@mapNotNull null
            if (extensions.isNotEmpty() && Filters.suffixOf(file.name) !in extensions) return@mapNotNull null
            scan.fileToSortFile(file)
        }
        if (added.isEmpty()) {
            state.update { it.copy(status = after ?: it.status) }
            scan.updateFolderFingerprint()
            return
        }
        state.update {
            it.copy(
                files = FeedRestoreMerger.merge(it.files, added, mode),
                thumbGeneration = it.thumbGeneration + 1,
            )
        }
        state.update { it.copy(status = after ?: statusOf(MsgKey.MSG_READY)) }
        scan.updateFolderFingerprint()
    }

    private fun scanMedia(paths: List<String>) {
        if (paths.isEmpty()) return
        try {
            scanMediaPaths(paths)
        } catch (_: Exception) {
        }
    }

    private fun refreshUndoState() {
        state.update { it.copy(canUndo = undo.hasRounds && !undo.isActive) }
    }
}
