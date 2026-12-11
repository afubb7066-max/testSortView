package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.MsgKey
import com.mohammadjafari.sortview.core.model.TransferJournalTicket
import com.mohammadjafari.sortview.core.model.plus
import com.mohammadjafari.sortview.core.model.statusOf
import com.mohammadjafari.sortview.fs.TransferEvent
import com.mohammadjafari.sortview.fs.TransferFailureKind
import java.io.File
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Keep service cancellation observable before its collector is scheduled, without publishing under the lock. */
internal fun UndoController.syncHubCancellationGeneration(): Long {
    val generation = synchronized(cancellationGenerationLock) {
        val currentVersion = hub.droppedVersion.value
        if (currentVersion != observedHubDroppedVersion) {
            observedHubDroppedVersion = currentVersion
            transferCancellationGenerationValue += 1L
        }
        transferCancellationGenerationValue
    }
    _transferCancellationGeneration.update { maxOf(it, generation) }
    return generation
}

internal fun UndoController.advanceTransferCancellationGeneration() {
    val generation = synchronized(cancellationGenerationLock) {
        ++transferCancellationGenerationValue
    }
    _transferCancellationGeneration.update { maxOf(it, generation) }
}

internal fun UndoController.openUndoBatchIfClosed() = undo.openBatchIfClosed()

internal fun UndoController.sealUndoBatchIfIdle(): Boolean {
    if (!transfer.isIdle()) return false
    if (undo.hasOpenBatch && undoJournalCoordinator?.hasPendingCommittedEntries == true) {
        if (!hasJournalCommitFlushFailed()) schedulePendingJournalCommitFlush()
        return false
    }
    val sealed = undo.sealIfQueueIdle()
    if (sealed) activeJournalRoundId = null
    return sealed
}

internal fun UndoController.hasJournalCommitFlushFailed(): Boolean = synchronized(journalCommitFlushLock) {
    journalCommitFlushFailed
}

/** Commit checkpoints are flushed off Main before a completed round becomes Undo-visible. */
internal fun UndoController.schedulePendingJournalCommitFlush() {
    val journal = undoJournalCoordinator ?: return
    synchronized(journalCommitFlushLock) {
        if (journalCommitFlushFailed || journalCommitFlushJob?.isActive == true) return
        val job = scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            val failure = try {
                journal.flushPendingCommittedEntries()
                null
            } catch (error: Exception) {
                error
            }
            if (failure != null) {
                synchronized(journalCommitFlushLock) { journalCommitFlushFailed = true }
            }
            withContext(mainDispatcher) {
                // Never expose Undo on a failed append: the durable pre-move checkpoint and
                // marker remain the crash-recovery authority, but this process cannot promise Undo.
                if (failure != null) {
                    state.update { it.copy(status = statusOf(MsgKey.MSG_UNDO_JOURNAL_WRITE_FAILED)) }
                }
                refreshUndoState()
            }
        }
        journalCommitFlushJob = job
        job.invokeOnCompletion {
            synchronized(journalCommitFlushLock) {
                if (journalCommitFlushJob === job) journalCommitFlushJob = null
            }
            // A queue can gain and finish more work while this batch flushes. Re-check only
            // after releasing the current job slot so any additional COMMITTED batch is
            // durably flushed before the combined round is sealed.
            scope.launch(mainDispatcher) {
                if (transfer.isIdle() && undo.hasOpenBatch) {
                    if (undoJournalCoordinator?.hasPendingCommittedEntries == true) {
                        if (!hasJournalCommitFlushFailed()) schedulePendingJournalCommitFlush()
                    } else if (undo.sealIfQueueIdle()) {
                        activeJournalRoundId = null
                    }
                    refreshUndoState()
                }
            }
        }
        job.start()
    }
}

internal fun UndoController.attachTransferObservers() {
    scope.launch {
        transfer.events.collect { ev ->
            if (ev is TransferEvent.Finished) {
                hub.acknowledge(ev.src, ev.newPath)
            }
            onEngineEvent(ev)
        }
    }
    scope.launch(Dispatchers.IO) {
        val pendingPaths = linkedSetOf<String>()
        while (true) {
            pendingPaths += changedPaths.receive()
            while (true) {
                val next = withTimeoutOrNull(UndoController.MEDIA_REFRESH_DEBOUNCE_MS) { changedPaths.receive() } ?: break
                pendingPaths += next
            }
            while (!transfer.isIdle()) delay(50)
            while (true) {
                val next = changedPaths.tryReceive().getOrNull() ?: break
                pendingPaths += next
            }
            val paths = pendingPaths.toList()
            pendingPaths.clear()
            scanMedia(paths)
            withContext(mainDispatcher) { scan.updateFolderFingerprint() }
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
            syncHubCancellationGeneration()
            val droppedSources = hub.takeDroppedSources().toSet()
            val dropped = hub.takeDropped()
            if (dropped > 0) {
                state.update {
                    it.copy(
                        movingPaths = it.movingPaths - droppedSources,
                        pendingTransferPaths = it.pendingTransferPaths - droppedSources,
                    )
                }
                openUndoBatchIfClosed()
                undo.adjustDropped(dropped)
                if (transfer.isIdle() && sealUndoBatchIfIdle()) refreshUndoState()
            }
        }
    }
}

/** Seal hub-buffered completions and account for notification-side drops. */
internal fun UndoController.reconcileControllerOrphans() {
    val orphans = hub.drainCompleted()
    val dropped = hub.takeDropped()
    if (orphans.isEmpty() && dropped == 0) return
    val batchWasOpen = undo.hasOpenBatch
    openUndoBatchIfClosed()
    // Pairs the live event collector already recorded (drain-vs-event
    // race) must not re-enter the bookkeeping — expect() counts only
    // the fresh ones or the batch could never seal (v1.0.2 dedup).
    val fresh = orphans.filterNot { undo.alreadyRecorded(it.src, it.newPath) }
    if (!batchWasOpen) undo.expect(fresh.size)
    for (event in fresh) onTransferFinished(event.src, event.newPath, event.journalTicket)
    if (dropped > 0) undo.adjustDropped(dropped)
    if (sealUndoBatchIfIdle()) refreshUndoState()
}

internal fun UndoController.onEngineEvent(e: TransferEvent) {
    when (e) {
        is TransferEvent.Started -> {
            state.update {
                it.copy(
                    movingPaths = it.movingPaths + e.src,
                    status = statusOf(MsgKey.MSG_MOVING_NAME, "name" to File(e.src).name),
                )
            }
        }
        is TransferEvent.Finished -> onTransferFinished(e.src, e.newPath, e.journalTicket)
        is TransferEvent.Error -> onTransferError(e.src, e.message, e.kind)
        is TransferEvent.Cancelled -> state.update {
            it.copy(
                movingPaths = it.movingPaths - e.src,
                pendingTransferPaths = it.pendingTransferPaths - e.src,
            )
        }
    }
}

internal fun UndoController.onTransferFinished(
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
            openUndoBatchIfClosed()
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
            pendingTransferPaths = it.pendingTransferPaths - src,
            status = if (newName != oldName) {
                statusOf(MsgKey.MSG_MOVED_AS_NAME, "name" to newName)
            } else {
                statusOf(MsgKey.MSG_TRANSFER_FINISHED)
            },
        )
    }
    // MediaStore and the folder fingerprint are refreshed in a coalesced
    // batch after the transfer queue drains; doing both once per file
    // caused repeated work while large selections were still moving.
    changedPaths.trySend(src)
    changedPaths.trySend(newPath)
    // v1.4.0: a sub-millisecond send (a pure rename) can drain the
    // whole queue between two progress ticks — the batch must seal at
    // the LAST report-back instead of waiting for an idle progress
    // tick that already fired (the rail Undo action otherwise sat behind the
    // 15 s deadline for a round that was ready all along).
    sealIfIdleAndRefresh()
}

internal fun UndoController.onTransferError(src: String, errmsg: String, kind: TransferFailureKind) {
    undo.reportBackWithoutPair()
    state.update {
        it.copy(
            failed = it.failed + 1,
            movingPaths = it.movingPaths - src,
            pendingTransferPaths = it.pendingTransferPaths - src,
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
internal fun UndoController.scanMedia(paths: List<String>) {
    if (paths.isEmpty()) return
    try {
        scanMediaPaths(paths)
    } catch (_: Exception) {
    }
}

internal fun UndoController.cancelQueuedTransfers() {
    advanceTransferCancellationGeneration()
    val direct = transfer.cancelAllPending()
    val hubSources = hub.takeDroppedSources().toSet()
    val hubDropped = hub.takeDropped()
    val dropped = direct.droppedCount + hubDropped
    val droppedSources = direct.droppedSources.toSet() + hubSources
    // Dropped files never started and will never report back.
    undo.adjustDropped(dropped)
    if (droppedSources.isNotEmpty()) {
        state.update {
            it.copy(
                movingPaths = it.movingPaths - droppedSources,
                pendingTransferPaths = it.pendingTransferPaths - droppedSources,
            )
        }
    }
    // cancel_all() emitted queue_updated(0, 0) before the expected count
    // was fixed up — re-run the seal check now (desktop L3747-3763).
    sealIfIdleAndRefresh()
    state.update { it.copy(status = statusOf(MsgKey.MSG_CANCELLATION_REQUESTED)) }
}

internal fun UndoController.refreshUndoState() {
    state.update {
        it.copy(
            canUndo = undo.hasRounds && !undo.isActive,
            undoActive = undo.isActive,
        )
    }
}
