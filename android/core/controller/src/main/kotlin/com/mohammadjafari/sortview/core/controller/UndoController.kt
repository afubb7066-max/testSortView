package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.MsgKey
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.model.TransferEnqueueRequest
import com.mohammadjafari.sortview.core.model.TransferJournalTicket
import com.mohammadjafari.sortview.core.model.plus
import com.mohammadjafari.sortview.core.model.statusOf
import com.mohammadjafari.sortview.data.UndoBatch
import com.mohammadjafari.sortview.data.UndoCoordinator
import com.mohammadjafari.sortview.data.undo.UndoJournalCoordinator
import com.mohammadjafari.sortview.fs.AbsoluteDestinationPathValidator
import com.mohammadjafari.sortview.fs.DestinationPathValidator
import com.mohammadjafari.sortview.fs.NoOpTransferHubPort
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.fs.TransferEvent
import com.mohammadjafari.sortview.fs.TransferFailureKind
import com.mohammadjafari.sortview.fs.TransferHubPort
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * v1.5.3 refactor part 3: the transfer pipeline + undo rounds extracted
 * from SortViewModel (structure-only move — docs/REFACTOR_PLAN.md).
 *
 * Everything bound to the [UndoCoordinator] batch lifecycle lives here:
 * the three engine collectors ([attach]), the orphan-drain reconciliation,
 * the safe enqueue ([doEnqueue]) shared by the grid sends and the feed
 * sends, the finished/error bookkeeping, [cancelTransfers] and the whole
 * undo entry point ([undoLastMove] / [runUndoBatch]); filesystem restoration
 * and list reconciliation are isolated in [UndoRestorer]. The engine arrives through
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
    private val hub: TransferHubPort = NoOpTransferHubPort,
    private val destinationValidator: DestinationPathValidator = AbsoluteDestinationPathValidator,
    private val undoJournalCoordinator: UndoJournalCoordinator? = null,
) {
    private val undo = undoCoordinator
    private val restorer = UndoRestorer(
        scope, state, scan, undo, scanMediaPaths, mainDispatcher, undoJournalCoordinator, destinationValidator,
    )
    private var activeJournalRoundId: String? = null

    /** Run before the initial folder scan so repaired paths cannot race cached listings. */
    suspend fun recoverJournalAtStartup(): Boolean {
        val journal = undoJournalCoordinator ?: return false
        if (!transfer.isIdle()) return false
        val report = try {
            withContext(Dispatchers.IO) { journal.recoverAfterCrash(destinationValidator::isValidDestination) }
        } catch (_: Exception) {
            return true
        }
        undo.restorePersistedRounds(report.undoBatches)
        refreshUndoState()
        return report.unresolvedEntries > 0
    }
    private fun sealUndoBatchIfIdle(): Boolean {
        val sealed = undo.sealIfQueueIdle()
        if (sealed) activeJournalRoundId = null
        return sealed
    }

    fun attach() {
        scope.launch {
            transfer.events.collect { ev ->
                if (ev is TransferEvent.Finished) {
                    hub.acknowledge(ev.src, ev.newPath)
                }
                onEngineEvent(ev)
            }
        }
        scope.launch {
            hub.progress.collect { p ->
                state.update {
                    it.copy(queued = p.queued, active = p.active, busy = !p.idle)
                }
                if (p.idle) {
                    reconcileOrphanedTransfers()
                    if (sealUndoBatchIfIdle()) refreshUndoState()
                }
            }
        }
        scope.launch {
            hub.droppedVersion.collect {
                val dropped = hub.takeDropped()
                if (dropped > 0) {
                    undo.openBatchIfClosed()
                    undo.adjustDropped(dropped)
                    if (transfer.isIdle() && sealUndoBatchIfIdle()) refreshUndoState()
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
        if (transfer.isIdle() && sealUndoBatchIfIdle()) refreshUndoState()
    }

    /**
     * The undoFeedSend preamble: reconcile the hub backlog and re-run the
     * seal BEFORE the fast path, so a ready round never waits behind the
     * 15 s deadline (the v1.4.0 StateFlow-conflation fix).
     */
    fun reconcileAndSealIfIdle() {
        if (transfer.isIdle()) {
            reconcileOrphanedTransfers()
            if (sealUndoBatchIfIdle()) refreshUndoState()
        }
    }

    /** setBusy + refreshUndoState, the inseparable pair of both undo paths. */
    fun setBusyAndRefresh(busy: Boolean) {
        undo.setBusy(busy)
        refreshUndoState()
    }

    /** v1.3.0: pop the newest sealed round that actually contains [src]. */
    fun popRoundContaining(src: String): UndoBatch? = undo.popBatchContaining(src)

    /** True only when the destination is a valid, absolute mounted-storage child. */
    fun isValidDestination(dst: String): Boolean =
        dst.isNotBlank() && destinationValidator.isValidDestination(File(dst))

    /** The shared enqueue tail — grid sends and feed sends both land here. */
    fun doEnqueue(srcList: List<String>, dst: String): Boolean {
        if (!isValidDestination(dst)) {
            state.update { it.copy(status = statusOf(MsgKey.ERR_INVALID_CATEGORY_DESTINATION)) }
            return false
        }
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
        val journalRoundId = undoJournalCoordinator?.let { coordinator ->
            activeJournalRoundId ?: coordinator.newRoundId().also { activeJournalRoundId = it }
        }
        var skipped = 0
        val dstF = File(dst)
        val requests = srcList.mapNotNull { src ->
            val srcF = File(src)
            if (Paths.samePath(srcF.parentFile, dstF)) {
                skipped++
                null
            } else {
                val journalTicket = journalRoundId?.let { undoJournalCoordinator?.newTicket(it) }
                TransferEnqueueRequest(src, dst, journalTicket)
            }
        }
        val results = transfer.enqueueBatch(requests)
        val queued = results.count { it }
        skipped += results.count { !it }
        if (queued > 0) {
            undo.expect(queued)
            var msg = statusOf(MsgKey.MSG_QUEUED_N, "n" to queued)
            if (skipped > 0) msg = msg + statusOf(MsgKey.MSG_SKIPPED_N, "n" to skipped)
            state.update { it.copy(status = msg) }
        } else {
            // v1.2.0: nothing was enqueued — if THIS call opened a fresh
            // undo batch, close it again (sealIfQueueIdle is a no-op when
            // an older in-flight round still owns the open batch, done <
            // expected there). The v1.1.0 bug: a same-folder send left an
            // empty batch open forever, and the NEXT real send merged into
            // it — the "Sent to X" snackbar then undid the WRONG round.
            if (sealUndoBatchIfIdle()) refreshUndoState()
            state.update {
                it.copy(
                    status = if (skipped > 0) {
                        statusOf(MsgKey.MSG_NO_NEW_FILES_QUEUED)
                    } else {
                        statusOf(MsgKey.MSG_NO_FILES_QUEUED)
                    },
                )
            }
        }
        return queued > 0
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
        val orphans = hub.drainCompleted()
        val dropped = hub.takeDropped()
        if (orphans.isEmpty() && dropped == 0) return
        val batchWasOpen = undo.hasOpenBatch
        undo.openBatchIfClosed()
        // Pairs the live event collector already recorded (drain-vs-event
        // race) must not re-enter the bookkeeping — expect() counts only
        // the fresh ones or the batch could never seal (v1.0.2 dedup).
        val fresh = orphans.filterNot { undo.alreadyRecorded(it.src, it.newPath) }
        if (!batchWasOpen) undo.expect(fresh.size)
        for (event in fresh) onTransferFinished(event.src, event.newPath, event.journalTicket)
        if (dropped > 0) undo.adjustDropped(dropped)
        if (sealUndoBatchIfIdle()) refreshUndoState()
    }

    private fun onEngineEvent(e: TransferEvent) {
        when (e) {
            is TransferEvent.Started -> state.update {
                it.copy(
                    movingPaths = it.movingPaths + e.src,
                    status = statusOf(MsgKey.MSG_MOVING_NAME, "name" to File(e.src).name),
                )
            }
            is TransferEvent.Finished -> onTransferFinished(e.src, e.newPath, e.journalTicket)
            is TransferEvent.Error -> onTransferError(e.src, e.message, e.kind)
        }
    }

    private fun onTransferFinished(
        src: String,
        newPath: String,
        ticket: TransferJournalTicket? = null,
    ) {
        // record() returns false for a duplicate pair (backlog drain vs
        // live event, v1.0.2) or when no batch is open at all.
        if (!undo.record(src, newPath, ticket)) {
            if (!undo.hasOpenBatch) {
                // v1.0.3: a Finished for a move THIS session never expected —
                // an in-flight round left over from the previous ViewModel
                // attach — must not be dropped silently. Book it as its own
                // single-file round so the move stays undoable.
                undo.openBatchIfClosed()
                undo.expect(1)
                if (!undo.record(src, newPath, ticket)) return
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
                    statusOf(MsgKey.MSG_MOVED_AS_NAME, "name" to newName)
                } else {
                    statusOf(MsgKey.MSG_TRANSFER_FINISHED)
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

    private fun onTransferError(src: String, errmsg: String, kind: TransferFailureKind) {
        undo.reportBackWithoutPair()
        state.update {
            it.copy(
                failed = it.failed + 1,
                movingPaths = it.movingPaths - src,
                errorPaths = it.errorPaths + src,
                status = when (kind) {
                    TransferFailureKind.INVALID_DESTINATION ->
                        statusOf(MsgKey.MSG_INVALID_DESTINATION_TRANSFER, "name" to File(src).name)
                    TransferFailureKind.JOURNAL_WRITE ->
                        statusOf(MsgKey.MSG_UNDO_JOURNAL_WRITE_FAILED)
                    TransferFailureKind.GENERAL ->
                        statusOf(MsgKey.MSG_ERROR_MOVING, "name" to File(src).name, "err" to errmsg)
                },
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
        val dropped = transfer.cancelAll() + hub.takeDropped()
        // Dropped files never started and will never report back.
        undo.adjustDropped(dropped)
        // cancel_all() emitted queue_updated(0, 0) before the expected count
        // was fixed up — re-run the seal check now (desktop L3747-3763).
        sealIfIdleAndRefresh()
        state.update { it.copy(status = statusOf(MsgKey.MSG_CANCELLATION_REQUESTED)) }
    }

    // ---------------- undo (main.py L3766-3884) ----------------

    private fun refreshUndoState() {
        state.update { it.copy(canUndo = undo.hasRounds && !undo.isActive) }
    }

    fun undoLastMove() {
        if (undo.isActive) return
        val batch = undo.popBatch()
        if (batch == null) {
            state.update { it.copy(status = statusOf(MsgKey.MSG_NOTHING_TO_UNDO)) }
            refreshUndoState()
            return
        }
        runUndoBatch(batch)
    }

    /** Runs the shared filesystem restore and state reconciliation workflow. */
    fun runUndoBatch(batch: UndoBatch) = restorer.run(batch)

    /** Compatibility entry point for non-journal controller tests and older callers. */
    fun runUndoBatch(batch: List<Pair<String, String>>) = restorer.run(
        UndoBatch(batch.map { (src, dst) -> com.mohammadjafari.sortview.data.UndoMove(src, dst) }),
    )
    companion object {
        /** How long the feed undo waits for an in-flight send to seal (ms). */
        const val UNDO_WAIT_MS = 15_000L
    }
}
