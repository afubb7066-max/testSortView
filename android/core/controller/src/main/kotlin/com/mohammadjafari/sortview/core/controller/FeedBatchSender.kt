package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.fs.TransferSpaceCheck
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

/**
 * Live per-file outcome of one batch send (S15). [total] counts only the
 * files that were actually handed to the engine (same-folder skips are
 * excluded); files that never reported back by the time the queue drained
 * count as neither succeeded nor failed — the UI renders the remainder as
 * "not moved".
 */
data class FeedBatchReport(
    val total: Int,
    val succeeded: Int,
    val failed: Int,
    val failedPaths: List<String>,
    val finished: Boolean,
)

/** Result of one [FeedBatchSender.sendPathsToCategory] call; the UI maps it to localized text. */
sealed interface FeedBatchSendResult {
    /** Batch accepted as ONE undo round; the live per-file report rides [FeedBatchSender.report]. */
    data class Queued(val count: Int, val skippedSameFolder: Int) : FeedBatchSendResult

    /** Refused BEFORE any file was touched: destination volume lacks room for the cross-volume copy. */
    data class InsufficientSpace(val neededBytes: Long, val freeBytes: Long) : FeedBatchSendResult

    data object InvalidDestination : FeedBatchSendResult
    data object NothingQueued : FeedBatchSendResult
}

/**
 * S15 — the batch send engine behind the feed/grid range actions
 * (TODOLIST S15, part 2; the UI wiring is S16).
 *
 * One call = ONE enqueue through [UndoController.doEnqueue] → ONE undo
 * round + ONE journal round, so the whole range is a single undoable
 * action. The per-file report is derived from the state deltas the
 * always-running undo collector already books (a finished transfer leaves
 * `state.files`, a failed one lands in `state.errorPaths`) — no second
 * event collector, therefore no missed-event race against the
 * sub-millisecond rename path. The watcher polls on [ioDispatcher]
 * (rule R5) and finishes when every file reported back OR the queue
 * drained (anything unreported was dropped, e.g. via the Stop action).
 *
 * Threading: [UndoController.doEnqueue] must stay on the caller (Main)
 * thread — the undo coordinator is single-threaded by contract; only the
 * space pre-check and the report watcher hop to [ioDispatcher]. One batch
 * is watched at a time; starting a new one supersedes the previous watch.
 */
class FeedBatchSender(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<SortUiState>,
    private val undo: UndoController,
    private val spaceCheck: TransferSpaceCheck = TransferSpaceCheck(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val pollIntervalMs: Long = 150,
) {

    private val _report = MutableStateFlow<FeedBatchReport?>(null)

    /** Live report of the most recent batch; null before the first send. */
    val report: StateFlow<FeedBatchReport?> = _report

    private var watchJob: Job? = null

    /**
     * Send [paths] (an ordered range from the feed or the grid) into the
     * category folder [categoryPath] as one batch. The free-space pre-check
     * runs first and refuses cross-volume copies that cannot fit, before
     * any file is touched; same-volume renames and unreadable space info
     * never block (the engine's per-file checks stay the last defense).
     */
    suspend fun sendPathsToCategory(paths: List<String>, categoryPath: String): FeedBatchSendResult {
        val attempted = paths.filter { it.isNotBlank() }.distinct()
        if (attempted.isEmpty()) return FeedBatchSendResult.NothingQueued
        val target = categoryPath.trim()
        if (!undo.isValidDestination(target)) return FeedBatchSendResult.InvalidDestination

        when (val check = spaceCheck.ensure(attempted, target)) {
            is TransferSpaceCheck.Result.Insufficient ->
                return FeedBatchSendResult.InsufficientSpace(check.neededBytes, check.freeBytes)
            else -> Unit // Rename / Copy / Unknown → proceed
        }

        // Mirror doEnqueue's same-folder skip exactly, so the report never
        // waits on files that were never enqueued.
        val dstF = File(target)
        val movable = attempted.filter { !Paths.samePath(File(it).parentFile, dstF) }
        if (movable.isEmpty()) return FeedBatchSendResult.NothingQueued

        // Fresh error slate for this batch's files (mirrors the single-send
        // path), then snapshot the deltas the watcher reads. Must happen
        // BEFORE the enqueue so a hyper-fast rename finish cannot escape it.
        state.update { it.copy(errorPaths = it.errorPaths - attempted.toSet()) }
        val st0 = state.value
        val beforePaths = HashSet<String>(st0.files.size)
        st0.files.forEach { beforePaths += it.path }
        val prevErrors = st0.errorPaths.toSet()

        if (!undo.doEnqueue(movable, target)) return FeedBatchSendResult.NothingQueued

        startWatch(movable, beforePaths, prevErrors)
        return FeedBatchSendResult.Queued(
            count = movable.size,
            skippedSameFolder = attempted.size - movable.size,
        )
    }

    /** Clears the live report (e.g. when the UI dismisses the batch banner). */
    fun clearReport() {
        watchJob?.cancel()
        watchJob = null
        _report.value = null
    }

    private fun startWatch(expected: List<String>, beforePaths: Set<String>, prevErrors: Set<String>) {
        watchJob?.cancel()
        val expectedSet = LinkedHashSet(expected)
        val total = expectedSet.size
        watchJob = scope.launch(ioDispatcher) {
            var last: FeedBatchReport? = null
            while (true) {
                val st = state.value
                val currentPaths = HashSet<String>(st.files.size)
                st.files.forEach { currentPaths += it.path }
                var succeeded = 0
                for (p in expectedSet) if (p in beforePaths && p !in currentPaths) succeeded++
                val failed = expectedSet.filter { it in st.errorPaths && it !in prevErrors }
                val drained = undo.engineIdle && !undo.hasOpenBatch
                val report = FeedBatchReport(
                    total = total,
                    succeeded = succeeded,
                    failed = failed.size,
                    failedPaths = failed,
                    finished = succeeded + failed.size >= total || drained,
                )
                if (report != last) {
                    _report.value = report
                    last = report
                }
                if (report.finished) return@launch
                delay(pollIntervalMs)
            }
        }
    }
}
