package com.mohammadjafari.sortview.fs

import com.mohammadjafari.sortview.core.model.NoOpTransferJournalPort
import com.mohammadjafari.sortview.core.model.TransferEnqueueRequest
import com.mohammadjafari.sortview.core.model.TransferJournalPort
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * JVM-only, four-worker file mover. Journal PREPARED records are persisted as a batch on IO before
 * any member reaches a worker; durable pre-move checkpoints stay synchronous and COMMITTED entries
 * are flushed together when the queue reaches idle.
 */
class TransferEngine(
    private val scope: CoroutineScope,
    msgCancelled: String,
    msgSourceMissing: String,
    msgAlreadyInDestination: String,
    msgSizeMismatch: String,
    private val msgInvalidDestination: String = "Invalid or unavailable destination folder",
    private val msgJournalWriteFailed: String = "Undo journal could not be saved; transfer stopped before changing the source file",
    private val destinationValidator: DestinationPathValidator = AbsoluteDestinationPathValidator,
    private val journalPort: TransferJournalPort = NoOpTransferJournalPort,
) {
    private val _events = kotlinx.coroutines.flow.MutableSharedFlow<TransferEvent>(
        extraBufferCapacity = 4096,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )
    val events: kotlinx.coroutines.flow.SharedFlow<TransferEvent> = _events
    private val _queueState = kotlinx.coroutines.flow.MutableStateFlow(QueueState(0, 0, 0))
    val queueState: kotlinx.coroutines.flow.StateFlow<QueueState> = _queueState

    private val submissions = Channel<List<TransferSpec>>(Channel.UNLIMITED)
    private val ready = Channel<TransferSpec>(Channel.UNLIMITED)
    private val lock = Any()
    private val knownSources = HashSet<String>()
    /** Specs remain here from enqueue until a worker atomically claims them. */
    private val pendingSpecs = HashMap<String, TransferSpec>()
    private var cancelGeneration = 0
    private var pendingCount = 0
    private var activeCount = 0
    private var dispatchingBatches = 0
    private var batchEnqueued = 0
    private var workersStarted = false
    private val mover = TransferFileMover(
        msgCancelled = msgCancelled,
        msgSourceMissing = msgSourceMissing,
        msgAlreadyInDestination = msgAlreadyInDestination,
        msgSizeMismatch = msgSizeMismatch,
        msgInvalidDestination = msgInvalidDestination,
        destinationValidator = destinationValidator,
        isCancelled = ::isCancelled,
    )

    private fun startWorkers() {
        val shouldStart = synchronized(lock) {
            if (workersStarted) false else true.also { workersStarted = true }
        }
        if (!shouldStart) return
        scope.launch(Dispatchers.IO) {
            for (batch in submissions) {
                synchronized(lock) { dispatchingBatches++ }
                try {
                    dispatchBatch(batch)
                } finally {
                    synchronized(lock) { dispatchingBatches-- }
                    publishQueueState()
                }
            }
        }
        repeat(WORKERS) {
            scope.launch(Dispatchers.IO) {
                for (spec in ready) runItem(spec)
            }
        }
    }

    /** Queue a single move. Returns false when its source is already queued or in flight. */
    fun enqueue(
        src: String,
        dstDir: String,
        journalTicket: com.mohammadjafari.sortview.core.model.TransferJournalTicket? = null,
    ): Boolean = enqueueBatch(listOf(TransferEnqueueRequest(src, dstDir, journalTicket))).single()

    /** Admit an enqueue batch without blocking the caller on journal IO. */
    fun enqueueBatch(requests: List<TransferEnqueueRequest>): List<Boolean> {
        if (requests.isEmpty()) return emptyList()
        startWorkers()
        val acceptedResults = BooleanArray(requests.size)
        val accepted = mutableListOf<Pair<Int, TransferSpec>>()
        synchronized(lock) {
            requests.forEachIndexed { index, request ->
                if (knownSources.add(request.src)) {
                    val checkpoint = request.journalTicket?.let {
                        TransferJournalCheckpoint(journalPort, it, request.src, request.dstDir, msgJournalWriteFailed)
                    }
                    accepted += index to TransferSpec(
                        src = request.src,
                        dstDir = request.dstDir,
                        generation = cancelGeneration,
                        journal = checkpoint,
                    )
                    acceptedResults[index] = true
                }
            }
            if (accepted.isNotEmpty()) {
                val result = submissions.trySend(accepted.map { it.second })
                if (result.isSuccess) {
                    accepted.forEach { (_, spec) -> pendingSpecs[spec.src] = spec }
                    pendingCount += accepted.size
                    batchEnqueued += accepted.size
                } else {
                    accepted.forEach { (index, spec) ->
                        knownSources.remove(spec.src)
                        acceptedResults[index] = false
                    }
                }
            }
        }
        publishQueueState()
        return acceptedResults.toList()
    }

    /** Drop every not-yet-started job, including a batch held by the journal dispatcher. */
    fun cancelAll(): Int = cancelAllPending().droppedCount

    /** Detailed cancellation result lets the UI immediately reveal sources that never started. */
    fun cancelAllPending(): TransferCancellationResult {
        val dropped = synchronized(lock) {
            cancelGeneration++
            val specs = pendingSpecs.values.toList()
            specs.forEach { knownSources.remove(it.src) }
            pendingSpecs.clear()
            pendingCount -= specs.size

            // Release channel-held references promptly. A spec already taken by the dispatcher
            // is still accounted for above, and runItem also checks ownership before starting.
            while (submissions.tryReceive().isSuccess) Unit
            while (ready.tryReceive().isSuccess) Unit
            specs
        }
        publishQueueState()
        dropped.forEach { spec ->
            _events.tryEmit(TransferEvent.Cancelled(spec.src, spec.journal?.ticket))
        }
        return TransferCancellationResult(
            droppedCount = dropped.size,
            droppedSources = dropped.map(TransferSpec::src),
        )
    }

    fun isIdle(): Boolean = synchronized(lock) {
        pendingCount == 0 && activeCount == 0 && dispatchingBatches == 0
    }

    private suspend fun dispatchBatch(batch: List<TransferSpec>) {
        val liveBatch = synchronized(lock) { batch.filter { pendingSpecs[it.src] === it } }
        if (liveBatch.isEmpty()) return
        val prepared = liveBatch.mapNotNull { it.journal?.preparedUpdate() }
        val preparationFailure = if (prepared.isEmpty()) {
            null
        } else {
            try {
                journalPort.recordBatch(prepared)
                null
            } catch (error: Exception) {
                error.asUndoJournalWriteFailure(msgJournalWriteFailed)
            }
        }
        liveBatch.forEach { spec ->
            spec.preparationFailure = preparationFailure
            ready.send(spec)
        }
    }

    private suspend fun runItem(spec: TransferSpec) {
        val claimed = synchronized(lock) {
            if (pendingSpecs[spec.src] !== spec) {
                false
            } else {
                pendingSpecs.remove(spec.src)
                pendingCount--
                activeCount++
                true
            }
        }
        if (!claimed) return
        publishQueueState()
        _events.tryEmit(TransferEvent.Started(spec.src, spec.dstDir))
        val result = try {
            spec.preparationFailure?.let { throw it }
            Result.success(mover.move(spec))
        } catch (error: Exception) {
            Result.failure(error)
        }
        if (result.isFailure && spec.preparationFailure == null) {
            spec.journal?.record(
                milestone = com.mohammadjafari.sortview.core.model.TransferJournalMilestone.FAILED,
                failureReason = result.exceptionOrNull()?.message ?: "Transfer failed",
                bestEffort = true,
            )
        }
        if (result.isSuccess) {
            _events.tryEmit(TransferEvent.Finished(spec.src, result.getOrThrow(), spec.journal?.ticket))
        } else {
            _events.tryEmit(result.exceptionOrNull().asTransferError(spec.src, spec.journal?.ticket))
        }
        synchronized(lock) {
            activeCount--
            knownSources.remove(spec.src)
        }
        publishQueueState()
    }

    private fun publishQueueState() {
        val state = synchronized(lock) {
            if (pendingCount == 0 && activeCount == 0) batchEnqueued = 0
            QueueState(pendingCount, activeCount, batchEnqueued)
        }
        _queueState.value = state
    }

    private fun isCancelled(generation: Int): Boolean = synchronized(lock) {
        generation != cancelGeneration
    }

    companion object {
        /** More overlap helps small-file metadata work on Android FUSE-backed storage. */
        const val WORKERS = 4
    }
}
