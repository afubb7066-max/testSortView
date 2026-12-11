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
import com.mohammadjafari.sortview.fs.TransferHubPort
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Transfer queue lifecycle, journal reporting and undo restoration for grid/feed operations. */
class UndoController(
    internal val scope: CoroutineScope,
    internal val state: MutableStateFlow<SortUiState>,
    internal val transfer: TransferPort,
    internal val scan: ScanPort,
    internal val scanMediaPaths: (List<String>) -> Unit,
    private val startTransferService: () -> Unit,
    private val undoCoordinator: UndoCoordinator = UndoCoordinator(),
    internal val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    internal val hub: TransferHubPort = NoOpTransferHubPort,
    internal val destinationValidator: DestinationPathValidator = AbsoluteDestinationPathValidator,
    internal val undoJournalCoordinator: UndoJournalCoordinator? = null,
) {
    internal val undo = undoCoordinator
    private val preparedEnqueueValidator = PreparedEnqueueValidator(destinationValidator)
    val transferEvents: Flow<TransferEvent> get() = transfer.events
    private val restorer = UndoRestorer(
        scope, state, scan, undo, scanMediaPaths, mainDispatcher, undoJournalCoordinator, destinationValidator,
    )
    internal val changedPaths = Channel<String>(Channel.UNLIMITED)
    internal val cancellationGenerationLock = Any()
    internal val _transferCancellationGeneration = MutableStateFlow(0L)
    val transferCancellationGeneration: StateFlow<Long> = _transferCancellationGeneration.asStateFlow()
    internal var transferCancellationGenerationValue = 0L
    internal var observedHubDroppedVersion = hub.droppedVersion.value
    val currentTransferCancellationGeneration: Long
        get() = syncHubCancellationGeneration()
    internal var activeJournalRoundId: String? = null
    internal val journalCommitFlushLock = Any()
    internal var journalCommitFlushJob: kotlinx.coroutines.Job? = null
    /** A failed durable commit batch must not be exposed as Undoable in this process. */
    internal var journalCommitFlushFailed = false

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
    fun attach() = attachTransferObservers()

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
    fun reconcileOrphanedTransfers() = reconcileControllerOrphans()

    fun reconcileAndSealIfIdle() {
        if (transfer.isIdle()) {
            reconcileOrphanedTransfers()
            if (sealUndoBatchIfIdle()) refreshUndoState()
        }
    }

    /** Wait until this accepted batch has closed its undo round before admitting the next one. */
    internal suspend fun awaitQueueIdleAndSeal(): Boolean {
        while (true) {
            val outcome = withContext(mainDispatcher) {
                reconcileAndSealIfIdle()
                when {
                    transfer.isIdle() && !undo.isActive &&
                        undoJournalCoordinator?.hasPendingCommittedEntries == true &&
                        hasJournalCommitFlushFailed() -> false
                    transfer.isIdle() && !undo.hasOpenBatch && !undo.isActive -> true
                    else -> null
                }
            }
            if (outcome != null) return outcome
            delay(25)
        }
    }

    fun setBusyAndRefresh(busy: Boolean) {
        undo.setBusy(busy)
        state.update {
            it.copy(
                undoActive = busy,
                status = if (busy) statusOf(MsgKey.MSG_UNDOING_LAST_MOVE) else it.status,
            )
        }
        refreshUndoState()
    }

    fun popRoundContaining(src: String): UndoBatch? = undo.popBatchContaining(src)

    fun popBatchForJournalRound(
        roundId: String,
        sourcePaths: Set<String>? = null,
    ): UndoBatch? = undo.popBatchForJournalRound(roundId, sourcePaths)

    fun isValidDestination(dst: String): Boolean =
        dst.isNotBlank() && destinationValidator.isValidDestination(File(dst))

    fun doEnqueue(
        srcList: List<String>,
        dst: String,
        onEnqueueResult: (String, FeedEnqueueDisposition, TransferJournalTicket?) -> Unit = { _, _, _ -> },
    ): Boolean = doEnqueueValidated(srcList, dst, onEnqueueResult, isValidDestination(dst), true)

    suspend fun doEnqueuePrepared(
        srcList: List<String>,
        dst: String,
        onEnqueueResult: (String, FeedEnqueueDisposition, TransferJournalTicket?) -> Unit = { _, _, _ -> },
        resolveDestination: (sourcePath: String, categoryPath: String) -> String = { _, category -> category },
    ): Boolean {
        val requests = withContext(Dispatchers.IO) {
            srcList.map { TransferEnqueueRequest(it, resolveDestination(it, dst)) }
        }
        return doEnqueuePrepared(requests, onEnqueueResult)
    }

    suspend fun doEnqueuePrepared(
        requests: List<TransferEnqueueRequest>,
        onEnqueueResult: (String, FeedEnqueueDisposition, TransferJournalTicket?) -> Unit = { _, _, _ -> },
        expectedCancellationGeneration: Long? = null,
    ): Boolean {
        val checked = preparedEnqueueValidator.validate(requests)
        return withContext(mainDispatcher) {
            if (expectedCancellationGeneration != null &&
                expectedCancellationGeneration != currentTransferCancellationGeneration
            ) {
                requests.forEach { onEnqueueResult(it.src, FeedEnqueueDisposition.CANCELLED, null) }
                return@withContext false
            }
            if (checked.invalidPaths.isNotEmpty()) {
                checked.invalidPaths.forEach {
                    onEnqueueResult(it, FeedEnqueueDisposition.INVALID_DESTINATION, null)
                }
                state.update { it.copy(status = statusOf(MsgKey.ERR_INVALID_CATEGORY_DESTINATION)) }
            }
            checked.sameFolderPaths.forEach {
                onEnqueueResult(it, FeedEnqueueDisposition.SKIPPED_SAME_FOLDER, null)
            }
            if (checked.queueable.isEmpty()) false
            else enqueuePreparedRequests(checked.queueable, checked.sameFolderPaths.size, onEnqueueResult)
        }
    }

    private fun doEnqueueValidated(
        srcList: List<String>,
        dst: String,
        onEnqueueResult: (String, FeedEnqueueDisposition, TransferJournalTicket?) -> Unit,
        destinationValid: Boolean,
        checkSameFolder: Boolean,
    ): Boolean {
        if (!destinationValid) {
            srcList.forEach { onEnqueueResult(it, FeedEnqueueDisposition.INVALID_DESTINATION, null) }
            state.update { it.copy(status = statusOf(MsgKey.ERR_INVALID_CATEGORY_DESTINATION)) }
            return false
        }
        var skipped = 0
        val destination = File(dst)
        val requests = srcList.filterNot { src ->
            (checkSameFolder && Paths.samePath(File(src).parentFile, destination)).also { sameFolder ->
                if (sameFolder) {
                    skipped++
                    onEnqueueResult(src, FeedEnqueueDisposition.SKIPPED_SAME_FOLDER, null)
                }
            }
        }.map { TransferEnqueueRequest(it, dst) }
        return enqueuePreparedRequests(requests, skipped, onEnqueueResult)
    }

    private fun enqueuePreparedRequests(
        requests: List<TransferEnqueueRequest>,
        skippedCount: Int,
        onEnqueueResult: (String, FeedEnqueueDisposition, TransferJournalTicket?) -> Unit,
    ): Boolean {
        if (requests.isNotEmpty()) runCatching { startTransferService() }
        openUndoBatchIfClosed()
        val journalRoundId = undoJournalCoordinator?.let { coordinator ->
            activeJournalRoundId ?: coordinator.newRoundId().also { activeJournalRoundId = it }
        }
        val ticketedRequests = requests.map { request ->
            val ticket = journalRoundId?.let { undoJournalCoordinator?.newTicket(it) }
            onEnqueueResult(request.src, FeedEnqueueDisposition.PENDING, ticket)
            request.copy(journalTicket = ticket)
        }
        val results = transfer.enqueueBatch(ticketedRequests)
        results.forEachIndexed { index, accepted ->
            val request = ticketedRequests[index]
            if (accepted) {
                state.update {
                    val selection = it.selection - request.src
                    it.copy(
                        pendingTransferPaths = it.pendingTransferPaths + request.src,
                        selection = selection,
                        selectionMode = it.selectionMode && selection.isNotEmpty(),
                    )
                }
            }
            onEnqueueResult(
                request.src,
                if (accepted) FeedEnqueueDisposition.QUEUED else FeedEnqueueDisposition.ALREADY_QUEUED,
                request.journalTicket,
            )
        }
        val queued = results.count { it }
        val skipped = skippedCount + results.count { !it }
        if (queued > 0) {
            undo.expect(queued)
            var message = statusOf(MsgKey.MSG_QUEUED_N, "n" to queued)
            if (skipped > 0) message += statusOf(MsgKey.MSG_SKIPPED_N, "n" to skipped)
            state.update { it.copy(status = message) }
        } else {
            if (sealUndoBatchIfIdle()) refreshUndoState()
            state.update {
                it.copy(status = statusOf(if (skipped > 0) MsgKey.MSG_NO_NEW_FILES_QUEUED else MsgKey.MSG_NO_FILES_QUEUED))
            }
        }
        return queued > 0
    }

    fun cancelTransfers() = cancelQueuedTransfers()

    // ---------------- undo (main.py L3766-3884) ----------------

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

    /**
     * Undo only the report-backed sources from a durable round, waiting briefly if its final event
     * is settling. [sourcePaths] prevents a mixed in-memory bucket from restoring unrelated files.
     */
    fun undoJournalRound(
        roundId: String,
        sourcePaths: Set<String>? = null,
        onStarted: () -> Unit = {},
    ): Boolean {
        if (roundId.isBlank() || sourcePaths?.isEmpty() == true || undo.isActive) return false
        undo.reconcileAndSealIfIdle()
        undo.popBatchForJournalRound(roundId, sourcePaths)?.let { batch ->
            onStarted()
            runUndoBatch(batch)
            return true
        }
        if (transfer.isIdle() && !undo.hasOpenBatch) return false

        setBusyAndRefresh(true)
        scope.launch(Dispatchers.IO) {
            val deadline = System.currentTimeMillis() + UNDO_WAIT_MS
            while (System.currentTimeMillis() < deadline) {
                val ready = withContext(mainDispatcher) {
                    undo.reconcileAndSealIfIdle()
                    transfer.isIdle() && !undo.hasOpenBatch
                }
                if (ready) {
                    withContext(mainDispatcher) {
                        val batch = undo.popBatchForJournalRound(roundId, sourcePaths)
                        if (batch == null) {
                            undo.setBusy(false)
                            state.update { it.copy(undoActive = false, status = statusOf(MsgKey.MSG_NOTHING_TO_UNDO)) }
                            refreshUndoState()
                        } else {
                            onStarted()
                            runUndoBatch(batch)
                        }
                    }
                    return@launch
                }
                delay(50)
            }
            withContext(mainDispatcher) {
                undo.setBusy(false)
                state.update { it.copy(undoActive = false, status = statusOf(MsgKey.MSG_NOTHING_TO_UNDO)) }
                refreshUndoState()
            }
        }
        return true
    }

    /** Runs the shared filesystem restore and state reconciliation workflow. */
    fun runUndoBatch(batch: UndoBatch) {
        state.update { it.copy(undoActive = true, status = statusOf(MsgKey.MSG_UNDOING_LAST_MOVE)) }
        restorer.run(batch)
    }

    /** Compatibility entry point for non-journal controller tests and older callers. */
    fun runUndoBatch(batch: List<Pair<String, String>>) = runUndoBatch(
        UndoBatch(batch.map { (src, dst) -> com.mohammadjafari.sortview.data.UndoMove(src, dst) }),
    )
    companion object {
        /** Coalesce MediaStore/fingerprint refreshes for files completed close together. */
        internal const val MEDIA_REFRESH_DEBOUNCE_MS = 250L

        /** How long the feed undo waits for an in-flight send to seal (ms). */
        const val UNDO_WAIT_MS = 15_000L
    }
}
