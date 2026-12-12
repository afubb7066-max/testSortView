package com.mohammadjafari.sortview.fs

import com.mohammadjafari.sortview.core.model.NoOpTransferJournalPort
import com.mohammadjafari.sortview.core.model.TransferJournalPort
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Queue snapshot rendered by the foreground service notification and UI status. */
data class TransferProgress(val queued: Int = 0, val active: Int = 0, val batchTotal: Int = 0) {
    val idle: Boolean get() = queued == 0 && active == 0

    /**
     * Files already finished inside the current batch — the progress-bar
     * numerator. batchTotal is the engine's exact per-batch enqueue count
     * (v1.0.2) and resets at idle.
     */
    val batchDone: Int get() = (batchTotal - queued - active).coerceAtLeast(0)
}

/** Resolved localized error messages handed to [TransferEngine] at wiring time. */
data class TransferMessages(
    val cancelled: String = "Cancelled",
    val sourceMissing: String = "Source file missing",
    val alreadyInDestination: String = "Already in destination",
    val sizeMismatch: String = "Copy size mismatch",
    val invalidDestination: String = "Invalid or unavailable destination folder",
    val undoJournalWriteFailed: String =
        "Undo journal could not be saved; transfer stopped before changing the source file",
)

/**
 * Narrow port for observing transfer progress, orphan backlog, and
 * notification-side cancellations — lets [TransferCoordinator] be injected
 * from the wiring root (`AppGraph`) and replaced with [NoOpTransferHubPort]
 * in isolated JVM unit tests (no global singleton state).
 */
interface TransferHubPort {
    val progress: StateFlow<TransferProgress>
    val droppedVersion: StateFlow<Int>
    fun acknowledge(src: String, dst: String)
    fun drainCompleted(): List<TransferEvent.Finished>
    fun takeDropped(): Int
    fun takeDroppedSources(): List<String> = emptyList()
    fun isIdle(): Boolean
}

/** Pure no-op hub for isolated JVM unit tests that inject a fake TransferPort. */
object NoOpTransferHubPort : TransferHubPort {
    override val progress: StateFlow<TransferProgress> = MutableStateFlow(TransferProgress())
    override val droppedVersion: StateFlow<Int> = MutableStateFlow(0)
    override fun acknowledge(src: String, dst: String) = Unit
    override fun drainCompleted(): List<TransferEvent.Finished> = emptyList()
    override fun takeDropped(): Int = 0
    override fun isIdle(): Boolean = true
}

/**
 * Process-scoped owner of a [TransferEngine], created and wired explicitly by
 * `AppGraph` (replacing the former global `object TransferHub` singleton).
 *
 * Pure JVM (zero Android SDK / Context dependencies):
 *  - owns a single [TransferEngine] on [scope];
 *  - mirrors [TransferEngine.queueState] losslessly into [progress];
 *  - buffers finished `(src, dst)` pairs that no live UI collector acknowledged
 *    so moves survive backgrounding and stay undoable via [drainCompleted];
 *  - buffers paths/counts from [cancelFromService] and publishes every cancellation request via
 *    [droppedVersion], including idle cancels with zero engine-side drops.
 */
class TransferCoordinator(
    messages: TransferMessages = TransferMessages(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    destinationValidator: DestinationPathValidator = AbsoluteDestinationPathValidator,
    journalPort: TransferJournalPort = NoOpTransferJournalPort,
) : TransferHubPort {

    private val _progress = MutableStateFlow(TransferProgress())
    override val progress: StateFlow<TransferProgress> = _progress

    private val _droppedVersion = MutableStateFlow(0)
    override val droppedVersion: StateFlow<Int> = _droppedVersion

    private val completedBacklog = ConcurrentLinkedQueue<TransferEvent.Finished>()
    private val acknowledged = ConcurrentHashMap.newKeySet<Pair<String, String>>()

    @Volatile
    private var droppedPending = 0
    private val droppedSourcesPending = LinkedHashSet<String>()

    val engine: TransferEngine = TransferEngine(
        scope = scope,
        msgCancelled = messages.cancelled,
        msgSourceMissing = messages.sourceMissing,
        msgAlreadyInDestination = messages.alreadyInDestination,
        msgSizeMismatch = messages.sizeMismatch,
        msgInvalidDestination = messages.invalidDestination,
        msgJournalWriteFailed = messages.undoJournalWriteFailed,
        destinationValidator = destinationValidator,
        journalPort = journalPort,
    )

    init {
        scope.launch {
            engine.queueState.collect { qs ->
                _progress.value = TransferProgress(qs.queued, qs.active, qs.batchEnqueued)
            }
        }
        scope.launch {
            engine.events.collect { ev ->
                if (ev is TransferEvent.Finished) backlogAdd(ev)
            }
        }
    }

    private fun backlogAdd(event: TransferEvent.Finished) {
        val pair = event.src to event.newPath
        if (!acknowledged.remove(pair)) {
            completedBacklog.add(event)
            while (completedBacklog.size > BACKLOG_CAP) completedBacklog.poll()
        }
    }

    override fun acknowledge(src: String, dst: String) {
        val pair = src to dst
        val iterator = completedBacklog.iterator()
        while (iterator.hasNext()) {
            val event = iterator.next()
            if (event.src == src && event.newPath == dst && completedBacklog.remove(event)) return
        }
        acknowledged.add(pair)
    }

    override fun drainCompleted(): List<TransferEvent.Finished> {
        acknowledged.clear()
        val out = mutableListOf<TransferEvent.Finished>()
        while (true) {
            val event = completedBacklog.poll() ?: break
            out.add(event)
        }
        return out
    }

    override fun takeDropped(): Int = synchronized(this) {
        val n = droppedPending
        droppedPending = 0
        n
    }

    override fun takeDroppedSources(): List<String> = synchronized(this) {
        droppedSourcesPending.toList().also { droppedSourcesPending.clear() }
    }

    /** UI-side cancel: no backlog bookkeeping, the caller reconciles undo. */
    fun cancelAll(): Int = engine.cancelAllPending().droppedCount

    /** Notification cancel action: buffer the dropped count and paths for reconciliation. */
    fun cancelFromService(): Int {
        val cancelled = engine.cancelAllPending()
        if (cancelled.droppedCount > 0) {
            synchronized(this) {
                droppedPending += cancelled.droppedCount
                droppedSourcesPending.addAll(cancelled.droppedSources)
            }
        }
        // This version is also the service-cancel signal for batches queued above the engine.
        _droppedVersion.update { it + 1 }
        return cancelled.droppedCount
    }

    override fun isIdle(): Boolean = engine.isIdle()

    companion object {
        private const val BACKLOG_CAP = 1024
    }
}
