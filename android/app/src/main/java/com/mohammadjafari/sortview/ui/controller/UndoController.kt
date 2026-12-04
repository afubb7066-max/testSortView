package com.mohammadjafari.sortview.ui.controller

import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.FeedRestoreMerger
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.model.plus
import com.mohammadjafari.sortview.core.model.statusOf
import com.mohammadjafari.sortview.data.UndoCoordinator
import com.mohammadjafari.sortview.fs.Filters
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.fs.TransferEvent
import com.mohammadjafari.sortview.fs.TransferHub
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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

/**
 * v1.5.3 refactor part 3: the transfer pipeline + undo rounds extracted
 * from SortViewModel (structure-only move — docs/REFACTOR_PLAN.md).
 *
 * Everything bound to the [UndoCoordinator] batch lifecycle lives here:
 * the three engine collectors ([attach]), the orphan-drain reconciliation,
 * the safe enqueue ([doEnqueue]) shared by the grid sends and the feed
 * sends, the finished/error bookkeeping, [cancelTransfers] and the whole
 * undo machinery ([undoLastMove] / [runUndoBatch] / [restoreMove] /
 * [onUndoFinished]). A plain Kotlin class — the engine arrives through
 * [TransferPort] and both Android touch points (MediaStore refresh, the
 * foreground-service start) through lambdas, so the JVM tests can drive
 * the whole pipeline against real temp directories.
 */
class UndoController(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<SortUiState>,
    private val transfer: TransferPort,
    private val scan: ScanPort,
    private val scanMediaPaths: (List<String>) -> Unit,
    private val startTransferService: () -> Unit,
    private val undoCoordinator: UndoCoordinator = UndoCoordinator(),
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) {

    private val undo = undoCoordinator

    // ---------------- engine wiring (SortViewModel init, v1.5.3 part 3) ----------------

    /**
     * The three engine collectors the facade used to run in its init —
     * same order, same bodies. Call once from the ViewModel init.
     */
    fun attach() {
        scope.launch {
            transfer.events.collect { ev ->
                // Retire pairs a live collector sees so the hub backlog
                // cannot double-record them (TransferHub.acknowledge).
                if (ev is TransferEvent.Finished) {
                    TransferHub.acknowledge(ev.src, ev.newPath)
                }
                onEngineEvent(ev)
            }
        }
        // v1.0.2: queue counters ride TransferHub.progress — a lossless
        // StateFlow fed synchronously by the engine (the old QueueUpdated
        // events shared a finite DROP_OLDEST buffer with the per-item
        // outcomes and could silently drop, stalling the undo seal).
        scope.launch {
            TransferHub.progress.collect { p ->
                state.update {
                    it.copy(queued = p.queued, active = p.active, busy = !p.idle)
                }
                if (p.idle) {
                    // Queue drained — seal the open undo batch only when
                    // every expected file reported back (desktop L3737-3745).
                    // reconcile first: a Finished event that ever overflowed
                    // the bounded flow is still in the hub backlog, so the
                    // bookkeeping self-heals instead of locking Undo.
                    reconcileOrphanedTransfers()
                    if (undo.sealIfQueueIdle()) refreshUndoState()
                }
            }
        }
        // v1.0.2: files dropped by the notification Stop action reach the
        // undo bookkeeping IMMEDIATELY while this ViewModel is alive —
        // previously only a fresh ViewModel attach (takeDropped in init)
        // or a UI-side cancel reconciled them, so a Stop pressed on the
        // notification locked the current batch forever.
        scope.launch {
            TransferHub.droppedVersion.collect {
                val dropped = TransferHub.takeDropped()
                if (dropped > 0) {
                    undo.openBatchIfClosed()
                    undo.adjustDropped(dropped)
                    if (transfer.isIdle() && undo.sealIfQueueIdle()) refreshUndoState()
                }
            }
        }
    }

    // ---------------- accessors for the sibling controllers ----------------

    /** Engine queue idle (the facade's `engine.isIdle()` reads). */
    val engineIdle: Boolean get() = transfer.isIdle()

    /** The undo round machinery is busy (an undo is settling). */
    val isActive: Boolean get() = undo.isActive

    /** A sealed undo round exists AND nothing is in flight. */
    val canUndoNow: Boolean get() = undo.hasRounds && !undo.isActive

    /** The v1.0.3 batch is still open (feed undo waits for it to seal). */
    val hasOpenBatch: Boolean get() = undo.hasOpenBatch

    /** Seal the open batch when the queue is idle; refresh canUndo. */
    fun sealIfIdleAndRefresh() {
        if (transfer.isIdle() && undo.sealIfQueueIdle()) refreshUndoState()
    }

    /**
     * The undoFeedSend preamble: reconcile the hub backlog and re-run the
     * seal BEFORE the fast path, so a ready round never waits behind the
     * 15 s deadline (the v1.4.0 StateFlow-conflation fix).
     */
    fun reconcileAndSealIfIdle() {
        if (transfer.isIdle()) {
            reconcileOrphanedTransfers()
            if (undo.sealIfQueueIdle()) refreshUndoState()
        }
    }

    /** setBusy + refreshUndoState, the inseparable pair of both undo paths. */
    fun setBusyAndRefresh(busy: Boolean) {
        undo.setBusy(busy)
        refreshUndoState()
    }

    /** v1.3.0: pop the newest sealed round that actually contains [src]. */
    fun popRoundContaining(src: String): List<Pair<String, String>>? = undo.popRoundContaining(src)

    /** The shared enqueue tail — grid sends and feed sends both land here. */
    fun doEnqueue(srcList: List<String>, dst: String) {
        // Start (or re-attach) the transfer foreground service BEFORE the
        // queue fills: it must be started while the app is foregrounded
        // (Android background-start restriction) and it shows the live
        // progress notification with the Stop action while the queue runs.
        // A quick backgrounding between the tap and this enqueue throws
        // ForegroundServiceStartNotAllowedException — catch it: the queue
        // still runs in-process, only the progress notification is lost
        // (v1.0.1 hardening).
        if (srcList.isNotEmpty()) {
            try {
                startTransferService()
            } catch (_: Exception) {
            }
        }
        // v1.0.3: open the undo batch BEFORE the first enqueue. A very fast
        // worker could otherwise report Finished while the batch was still
        // closed — record() would drop the pair (no batch open) and the
        // expect(queued) afterwards would then over-count: done could never
        // reach expected and Undo locked. Opening first makes a hyper-fast
        // finish book itself through record(), and expect(queued) after the
        // loop lands on the exact number actually enqueued.
        undo.openBatchIfClosed()
        var queued = 0
        var skipped = 0
        val dstF = File(dst)
        for (src in srcList) {
            val srcF = File(src)
            if (Paths.samePath(srcF.parentFile, dstF)) {
                skipped++
                continue
            }
            if (transfer.enqueue(src, dst)) {
                queued++
            } else {
                skipped++
            }
        }
        if (queued > 0) {
            undo.expect(queued)
            var msg = statusOf(R.string.msg_queued_n, "n" to queued)
            if (skipped > 0) msg = msg + statusOf(R.string.msg_skipped_n, "n" to skipped)
            state.update { it.copy(status = msg) }
        } else {
            // v1.2.0: nothing was enqueued — if THIS call opened a fresh
            // undo batch, close it again (sealIfQueueIdle is a no-op when
            // an older in-flight round still owns the open batch, done <
            // expected there). The v1.1.0 bug: a same-folder send left an
            // empty batch open forever, and the NEXT real send merged into
            // it — the "Sent to X" snackbar then undid the WRONG round.
            if (undo.sealIfQueueIdle()) refreshUndoState()
            state.update {
                it.copy(
                    status = if (skipped > 0) {
                        statusOf(R.string.msg_no_new_files_queued)
                    } else {
                        statusOf(R.string.msg_no_files_queued)
                    },
                )
            }
        }
    }

    /**
     * Finished (src, dst) pairs the hub buffered while no ViewModel was
     * subscribed, plus drops counted by the notification Stop action.
     * The pairs become one sealed undo round so the moves stay undoable
     * (TransferHub KDoc); drops reduce the expected count like the
     * desktop cancel path (main.py L3753).
     *
     * v1.0.3 race fix: the idle tick of TransferHub.progress can beat the
     * last Finished event of engine.events. The drained pair was already
     * counted by doEnqueue's expect() whenever this session's batch was
     * open — expecting it again made expected permanently exceed done, the
     * batch never sealed and the Undo button locked forever (the v1.0.2
     * regression). Only a still-CLOSED batch (fresh attach, the previous
     * session's leftovers) books new expectations here; an open batch gets
     * the drained pairs recorded WITHOUT touching the counters, because
     * record() dedups against the pairs the live event already booked.
     */
    fun reconcileOrphanedTransfers() {
        val orphans = TransferHub.drainCompleted()
        val dropped = TransferHub.takeDropped()
        if (orphans.isEmpty() && dropped == 0) return
        val batchWasOpen = undo.hasOpenBatch
        undo.openBatchIfClosed()
        // Pairs the live event collector already recorded (drain-vs-event
        // race) must not re-enter the bookkeeping — expect() counts only
        // the fresh ones or the batch could never seal (v1.0.2 dedup).
        val fresh = orphans.filterNot { undo.alreadyRecorded(it.first, it.second) }
        if (!batchWasOpen) undo.expect(fresh.size)
        for ((src, dst) in fresh) onTransferFinished(src, dst)
        if (dropped > 0) undo.adjustDropped(dropped)
        if (undo.sealIfQueueIdle()) refreshUndoState()
    }

    private fun onEngineEvent(e: TransferEvent) {
        when (e) {
            is TransferEvent.Started -> state.update {
                it.copy(
                    movingPaths = it.movingPaths + e.src,
                    status = statusOf(R.string.msg_moving_name, "name" to File(e.src).name),
                )
            }
            is TransferEvent.Finished -> onTransferFinished(e.src, e.newPath)
            is TransferEvent.Error -> onTransferError(e.src, e.message)
        }
    }

    private fun onTransferFinished(src: String, newPath: String) {
        // record() returns false for a duplicate pair (backlog drain vs
        // live event, v1.0.2) or when no batch is open at all.
        if (!undo.record(src, newPath)) {
            if (!undo.hasOpenBatch) {
                // v1.0.3: a Finished for a move THIS session never expected —
                // an in-flight round left over from the previous ViewModel
                // attach — must not be dropped silently. Book it as its own
                // single-file round so the move stays undoable.
                undo.openBatchIfClosed()
                undo.expect(1)
                if (!undo.record(src, newPath)) return
            } else {
                // Duplicate (already booked) — skip the counters so a file
                // is accounted exactly once.
                return
            }
        }
        val oldName = File(src).name
        val newName = File(newPath).name
        state.update {
            val sel = it.selection - src
            it.copy(
                done = it.done + 1,
                files = it.files.filterNot { f -> f.path == src },
                selection = sel,
                selectionMode = it.selectionMode && sel.isNotEmpty(),
                movingPaths = it.movingPaths - src,
                status = if (newName != oldName) {
                    statusOf(R.string.msg_moved_as_name, "name" to newName)
                } else {
                    statusOf(R.string.msg_transfer_finished)
                },
            )
        }
        // v1.0.2: tell MediaStore/launcher gallery about BOTH folders so the
        // moved file shows up in the destination and disappears from the
        // source immediately (the engine moves raw files, so the media index
        // otherwise holds stale entries for a while).
        scanMedia(listOf(src, newPath))
        // v1.3.1: the source folder's contents just changed in-app — keep
        // the ON_RESUME fingerprint baseline fresh so the app's own sends
        // never look like "external changes".
        scan.updateFolderFingerprint()
        // v1.4.0: a sub-millisecond send (a pure rename) can drain the
        // whole queue between two progress ticks — the batch must seal at
        // the LAST report-back instead of waiting for an idle progress
        // tick that already fired (the rail Undo otherwise sat behind the
        // 15 s deadline for a round that was ready all along).
        sealIfIdleAndRefresh()
    }

    private fun onTransferError(src: String, errmsg: String) {
        undo.reportBackWithoutPair()
        state.update {
            it.copy(
                failed = it.failed + 1,
                movingPaths = it.movingPaths - src,
                errorPaths = it.errorPaths + src,
                status = statusOf(R.string.msg_error_moving, "name" to File(src).name, "err" to errmsg),
            )
        }
        // v1.4.0: a failed file has reported back too — seal the round once
        // the queue drained (rename failures report back instantly).
        sealIfIdleAndRefresh()
    }

    /** Best-effort MediaStore refresh (v1.0.2); never fatal. */
    private fun scanMedia(paths: List<String>) {
        if (paths.isEmpty()) return
        try {
            scanMediaPaths(paths)
        } catch (_: Exception) {
        }
    }

    fun cancelTransfers() {
        val dropped = transfer.cancelAll() + TransferHub.takeDropped()
        // Dropped files never started and will never report back.
        undo.adjustDropped(dropped)
        // cancel_all() emitted queue_updated(0, 0) before the expected count
        // was fixed up — re-run the seal check now (desktop L3747-3763).
        sealIfIdleAndRefresh()
        state.update { it.copy(status = statusOf(R.string.msg_cancellation_requested)) }
    }

    // ---------------- undo (main.py L3766-3884) ----------------

    private fun refreshUndoState() {
        state.update { it.copy(canUndo = undo.hasRounds && !undo.isActive) }
    }

    fun undoLastMove() {
        if (undo.isActive) return
        val batch = undo.popRound()
        if (batch == null) {
            state.update { it.copy(status = statusOf(R.string.msg_nothing_to_undo)) }
            refreshUndoState()
            return
        }
        runUndoBatch(batch)
    }

    /** Shared tail of both undo entries (v1.2.0 extraction). */
    fun runUndoBatch(batch: List<Pair<String, String>>) {
        undo.setBusy(true)
        refreshUndoState()
        state.update { it.copy(status = statusOf(R.string.msg_undoing_last_move)) }
        scope.launch(Dispatchers.IO) {
            val restored = mutableListOf<Pair<String, String>>()
            val failed = mutableListOf<Pair<String, String>>()
            val gone = mutableListOf<Pair<String, String>>()
            for ((src, dst) in batch) {
                try {
                    val dstF = File(dst)
                    val srcF = File(src)
                    // The file left the category folder (moved/deleted by
                    // hand) — nothing to restore, never re-queued.
                    if (!dstF.isFile) {
                        gone.add(src to dst)
                        continue
                    }
                    srcF.parentFile?.mkdirs()
                    var target = srcF
                    if (target.exists()) target = Paths.uniqueDestination(srcF)
                    restoreMove(dstF, target)
                    restored.add(src to target.path)
                } catch (_: Exception) {
                    failed.add(src to dst)
                }
            }
            withContext(mainDispatcher) {
                onUndoFinished(restored, failed, gone)
            }
        }
    }

    /**
     * Move the category copy back without ever overwriting: rename first,
     * and when rename fails (different filesystems) an exclusive copy + size
     * check + delete, like the desktop's PermissionError fallback (L3840).
     */
    private fun restoreMove(dstF: File, target: File) {
        if (dstF.renameTo(target)) return
        try {
            FileChannel.open(target.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE).use { ch ->
                FileInputStream(dstF).use { input ->
                    val buf = ByteArray(Paths.TRANSFER_CHUNK_SIZE)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        var w = 0
                        while (w < n) w += ch.write(ByteBuffer.wrap(buf, w, n - w))
                    }
                }
                ch.force(true)
                if (ch.size() != dstF.length()) throw IOException("undo copy size mismatch")
            }
            Paths.forceUnlink(dstF)
        } catch (e: Throwable) {
            try {
                if (target.exists()) Paths.forceUnlink(target)
            } catch (_: Exception) {
            }
            throw e
        }
    }

    private fun onUndoFinished(
        restored: List<Pair<String, String>>,
        failed: List<Pair<String, String>>,
        gone: List<Pair<String, String>>,
    ) {
        undo.setBusy(false)
        if (failed.isNotEmpty()) {
            // Re-queue only pairs whose file is still in the category folder;
            // gone pairs would fail forever and jam the stack (L3855-3863).
            undo.requeueRetry(failed.filter { File(it.second).isFile() })
        }
        val n = restored.size
        val m = failed.size
        val g = gone.size
        scan.statusAfterRescan = when {
            n > 0 && m > 0 -> statusOf(R.string.msg_undone_restored_kept, "n" to n, "m" to m)
            n > 0 && g > 0 -> statusOf(R.string.msg_undone_back_moved, "n" to n, "m" to g)
            n > 0 -> statusOf(R.string.msg_undone_back_n, "n" to n)
            m > 0 -> statusOf(R.string.msg_nothing_still_in_category)
            g > 0 -> statusOf(R.string.msg_nothing_no_longer_in_category)
            else -> null
        }
        // v1.0.2: refresh the media index for every touched folder (files
        // reappeared in the source, vanished from the categories).
        scanMedia((restored + failed + gone).flatMap { listOf(it.first, it.second) })
        refreshUndoState()
        // v1.3.1: put the restored files straight back into the live list
        // ([FeedRestoreMerger]) instead of re-running the FULL folder scan —
        // the scan blanked the screen for seconds on a big folder and wiped
        // the thumbnail cache for every single restored file. The merge is
        // gated exactly like a scan would be: only entries that really
        // belong to the scanned folder (an undo round may predate a folder
        // switch), filtered by the extension filter and re-sorted with the
        // scanner's comparator, so each restored row sits where the scanner
        // would have put it. The thumbGeneration bump re-triggers the feed
        // scroll-back and un-hides the row (the rail Undo never un-hides by
        // itself — only the Snackbar path does).
        val after = scan.statusAfterRescan
        scan.statusAfterRescan = null
        val st = state.value
        val exts = Filters.parseExtensionFilter(st.filterText)
        val mode = if (st.sortByName) Filters.Mode.NAME else Filters.Mode.TYPE
        val added = restored.mapNotNull { (_, target) ->
            val f = File(target)
            if (!f.isFile) return@mapNotNull null
            if (!Paths.isInsideFolder(File(st.candidateFolder), f, st.includeSubfolders)) return@mapNotNull null
            if (exts.isNotEmpty() && Filters.suffixOf(f.name) !in exts) return@mapNotNull null
            scan.fileToSortFile(f)
        }
        if (added.isEmpty()) {
            // Nothing to merge (all failed/gone, or the restore landed
            // outside the scanned folder) — the status summary carries the
            // outcome exactly like the v1.3.0 rescan did.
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
        state.update { it.copy(status = after ?: statusOf(R.string.msg_ready)) }
        scan.updateFolderFingerprint()
    }

    companion object {
        /** How long the feed undo waits for an in-flight send to seal (ms). */
        const val UNDO_WAIT_MS = 15_000L
    }
}
