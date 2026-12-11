package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.model.TransferEnqueueRequest
import com.mohammadjafari.sortview.core.model.TransferJournalTicket
import com.mohammadjafari.sortview.data.FeedUndoStack
import com.mohammadjafari.sortview.fs.TransferEvent
import com.mohammadjafari.sortview.fs.TransferSpaceCheck
import com.mohammadjafari.sortview.fs.TransferSpaceCheckResult
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.update

/**
 * Shared feed/grid batch orchestration. Preflight and transfer outcomes stay per-file, while all
 * successful paths are pushed as one Undo action after the batch has reported back.
 */
class FeedBatchSender(
    private val scope: CoroutineScope,
    internal val state: MutableStateFlow<SortUiState>,
    private val undo: UndoController,
    private val feedUndoStack: FeedUndoStack,
    private val spaceCheck: TransferSpaceCheck = TransferSpaceCheck(),
    private val onQueued: suspend (destinationPath: String, count: Int, countAsFeed: Boolean) -> Unit = { _, _, _ -> },
    private val destinationResolver: FeedDestinationPathResolver = CategoryRootDestinationPathResolver,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    internal data class MutableFileResult(
        val path: String,
        var status: FeedBatchFileStatus,
        var message: String? = null,
        var destinationPath: String? = null,
        var ticket: TransferJournalTicket? = null,
        var enqueueReported: Boolean = false,
        var ownsPendingVisibility: Boolean = false,
    )

    internal data class MutableBatch(
        val id: Long,
        val destinationPath: String,
        val files: LinkedHashMap<String, MutableFileResult>,
        val previousTurn: CompletableDeferred<Unit>,
        val transferTurn: CompletableDeferred<Unit>,
        val cancellationGeneration: Long,
        val reportComplete: CompletableDeferred<Unit> = CompletableDeferred(),
        var enqueueStarted: Boolean = false,
        var cancelled: Boolean = false,
        var enqueuedCount: Int = 0,
        var spaceCheck: TransferSpaceCheckResult? = null,
        var outcomeReported: Boolean = false,
        var undoRoundId: String? = null,
        var undoSettled: Boolean = false,
        var undoAvailable: Boolean = false,
    )

    internal val lock = Any()
    private var transferQueueTail = CompletableDeferred<Unit>().also { it.complete(Unit) }
    private val ids = AtomicLong(0)
    internal val batches = LinkedHashMap<Long, MutableBatch>()
    internal val activeBatchByPath = HashMap<String, Long>()
    internal val batchByTicket = HashMap<TransferJournalTicket, Pair<Long, String>>()
    internal val _reports = MutableStateFlow<List<FeedBatchSendReport>>(emptyList())
    val reports: StateFlow<List<FeedBatchSendReport>> = _reports.asStateFlow()

    init {
        scope.launch { undo.transferEvents.collect { event -> onTransferEvent(event) } }
        scope.launch {
            var observedGeneration = undo.transferCancellationGeneration.value
            undo.transferCancellationGeneration.collect { generation ->
                if (generation > observedGeneration) {
                    observedGeneration = generation
                    cancelWaitingBatches(generation)
                }
            }
        }
    }

    /** Check capacity on IO, enqueue one journal/undo batch, then report terminal outcomes. */
    suspend fun sendPathsToCategory(
        paths: List<String>,
        destinationPath: String,
        countAsFeed: Boolean = true,
        dateSubfolderFormat: String = "OFF",
    ): FeedBatchSendReport {
        val uniquePaths = paths.distinct()
        val batch = synchronized(lock) {
            val previousTurn = transferQueueTail
            val transferTurn = CompletableDeferred<Unit>()
            transferQueueTail = transferTurn
            val next = MutableBatch(
                id = ids.incrementAndGet(),
                destinationPath = destinationPath,
                files = LinkedHashMap(),
                previousTurn = previousTurn,
                transferTurn = transferTurn,
                cancellationGeneration = undo.currentTransferCancellationGeneration,
            )
            uniquePaths.forEach { path ->
                val file = when {
                    path.isBlank() -> MutableFileResult(path, FeedBatchFileStatus.FAILED, "Empty source path")
                    activeBatchByPath.containsKey(path) ->
                        MutableFileResult(path, FeedBatchFileStatus.SKIPPED, "File is already in a feed batch")
                    else -> MutableFileResult(path, FeedBatchFileStatus.CHECKING_SPACE).also {
                        activeBatchByPath[path] = next.id
                        it.ownsPendingVisibility = path !in state.value.pendingTransferPaths
                    }
                }
                next.files[path] = file
            }
            val newlyHidden = next.files.values
                .filter { it.status == FeedBatchFileStatus.CHECKING_SPACE && it.ownsPendingVisibility }
                .map { it.path }
                .toSet()
            if (newlyHidden.isNotEmpty()) {
                state.update {
                    val selection = it.selection - newlyHidden
                    it.copy(
                        pendingTransferPaths = it.pendingTransferPaths + newlyHidden,
                        selection = selection,
                        selectionMode = it.selectionMode && selection.isNotEmpty(),
                    )
                }
            }
            batches[next.id] = next
            finishIfCompleteLocked(next)
            publishLocked()
            next
        }
        scheduleTurnRelease(batch)

        val pathsToCheck = synchronized(lock) {
            batch.files.values.filter { it.status == FeedBatchFileStatus.CHECKING_SPACE }.map { it.path }
        }
        if (pathsToCheck.isEmpty()) return report(batch.id)

        // Each call is recorded immediately as pending, then awaited in submission order. Keeping
        // the previous round open until its successful files finish would merge independent Undo.
        try {
            batch.previousTurn.await()
        } catch (cancelled: CancellationException) {
            markCancelled(batch.id, pathsToCheck)
            throw cancelled
        }
        if (isCancelled(batch)) {
            markCancelled(batch.id, pathsToCheck)
            return report(batch.id)
        }
        val previousRoundReady = try {
            undo.awaitQueueIdleAndSeal()
        } catch (cancelled: CancellationException) {
            markCancelled(batch.id, pathsToCheck)
            throw cancelled
        }
        if (!previousRoundReady) {
            blockAfterJournalFailure(batch.id, pathsToCheck)
            return report(batch.id)
        }

        val resolution = try {
            withContext(ioDispatcher) {
                val resolved = LinkedHashMap<String, String>()
                val failures = LinkedHashMap<String, String>()
                pathsToCheck.forEach { path ->
                    try {
                        val target = destinationResolver.resolveDestinationPath(path, destinationPath, dateSubfolderFormat)
                        require(target.isNotBlank()) { "Destination path is empty" }
                        resolved[path] = target
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        failures[path] = error.message ?: "Could not resolve destination"
                    }
                }
                resolved to failures
            }
        } catch (cancelled: CancellationException) {
            markCancelled(batch.id, pathsToCheck)
            throw cancelled
        } catch (error: Exception) {
            blockAfterPreflightError(batch.id, pathsToCheck, error.message)
            return report(batch.id)
        }
        val pathsWithDestinations = applyDestinationResolution(batch.id, resolution.first, resolution.second)
        if (pathsWithDestinations.isEmpty()) return report(batch.id)
        val destinationBySource = synchronized(lock) {
            pathsWithDestinations.associateWith { path ->
                File(requireNotNull(batch.files[path]?.destinationPath))
            }
        }
        val preflight = try {
            spaceCheck.check(pathsWithDestinations, File(destinationPath), destinationBySource)
        } catch (cancelled: CancellationException) {
            markCancelled(batch.id, pathsWithDestinations)
            throw cancelled
        } catch (error: Exception) {
            blockAfterPreflightError(batch.id, pathsWithDestinations, error.message)
            return report(batch.id)
        }
        val queuePaths = applyPreflight(batch.id, preflight)
        if (queuePaths.isEmpty()) return report(batch.id)

        try {
            val requests = synchronized(lock) {
                if (batch.cancelled || batch.cancellationGeneration != undo.currentTransferCancellationGeneration) {
                    batch.cancelled = true
                    queuePaths.forEach { path ->
                        setStatusLocked(batch, path, FeedBatchFileStatus.CANCELLED, "Transfer cancelled")
                    }
                    finishIfCompleteLocked(batch)
                    emptyList()
                } else {
                    batch.enqueueStarted = true
                    queuePaths.map { path ->
                        TransferEnqueueRequest(path, requireNotNull(batch.files[path]?.destinationPath))
                    }
                }
            }
            if (requests.isEmpty()) return report(batch.id)
            undo.doEnqueuePrepared(
                requests = requests,
                onEnqueueResult = { path, disposition, ticket ->
                    onEnqueueDisposition(batch.id, path, disposition, ticket)
                },
                expectedCancellationGeneration = batch.cancellationGeneration,
            )
        } catch (cancelled: CancellationException) {
            if (synchronized(lock) { batch.enqueuedCount == 0 }) markCancelled(batch.id, queuePaths)
            throw cancelled
        } catch (error: Exception) {
            markEnqueueFailure(batch.id, queuePaths, error.message)
        }

        val accepted = synchronized(lock) { batch.enqueuedCount }
        if (accepted > 0) onQueued(destinationPath, accepted, countAsFeed)
        return report(batch.id)
    }

    private fun isCancelled(batch: MutableBatch): Boolean = synchronized(lock) {
        batch.cancelled || batch.cancellationGeneration != undo.currentTransferCancellationGeneration
    }

    private fun scheduleTurnRelease(batch: MutableBatch) {
        scope.launch(ioDispatcher) {
            batch.previousTurn.await()
            batch.reportComplete.await()
            val hasEnqueuedFiles = synchronized(lock) {
                batch.enqueuedCount > 0 || batch.files.values.any { it.status == FeedBatchFileStatus.MOVED }
            }
            val undoReady = if (hasEnqueuedFiles) undo.awaitQueueIdleAndSeal() else true
            synchronized(lock) {
                val successfulPaths = batch.files.values
                    .filter { it.status == FeedBatchFileStatus.MOVED }
                    .map { it.path }
                batch.undoSettled = true
                batch.undoAvailable = successfulPaths.isNotEmpty() && undoReady
                if (batch.undoAvailable) {
                    feedUndoStack.push(successfulPaths, batch.undoRoundId)
                    state.update { it.copy(feedUndoDepth = feedUndoStack.size) }
                }
                publishLocked()
            }
            batch.transferTurn.complete(Unit)
        }
    }

    private fun cancelWaitingBatches(generation: Long) = synchronized(lock) {
        batches.values
            .filter { !it.enqueueStarted && !it.cancelled && it.cancellationGeneration < generation }
            .forEach { batch ->
                batch.cancelled = true
                batch.files.values
                    .filter { it.status.isInProgress() }
                    .forEach { setStatusLocked(batch, it.path, FeedBatchFileStatus.CANCELLED, "Transfer cancelled") }
                finishIfCompleteLocked(batch)
            }
        publishLocked()
    }

}
