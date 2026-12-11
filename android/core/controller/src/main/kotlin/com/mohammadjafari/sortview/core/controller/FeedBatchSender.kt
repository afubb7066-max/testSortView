package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.model.TransferEnqueueRequest
import com.mohammadjafari.sortview.core.model.TransferJournalTicket
import com.mohammadjafari.sortview.data.FeedUndoStack
import com.mohammadjafari.sortview.fs.TransferEvent
import com.mohammadjafari.sortview.fs.TransferSpaceCheck
import com.mohammadjafari.sortview.fs.TransferSpaceCheckResult
import com.mohammadjafari.sortview.fs.TransferSpaceDecision
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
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
    private val state: MutableStateFlow<SortUiState>,
    private val undo: UndoController,
    private val feedUndoStack: FeedUndoStack,
    private val spaceCheck: TransferSpaceCheck = TransferSpaceCheck(),
    private val onQueued: suspend (destinationPath: String, count: Int, countAsFeed: Boolean) -> Unit = { _, _, _ -> },
    private val destinationResolver: FeedDestinationPathResolver = CategoryRootDestinationPathResolver,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private data class MutableFileResult(
        val path: String,
        var status: FeedBatchFileStatus,
        var message: String? = null,
        var destinationPath: String? = null,
        var ticket: TransferJournalTicket? = null,
        var enqueueReported: Boolean = false,
    )

    private data class MutableBatch(
        val id: Long,
        val destinationPath: String,
        val files: LinkedHashMap<String, MutableFileResult>,
        var enqueuedCount: Int = 0,
        var spaceCheck: TransferSpaceCheckResult? = null,
        var undoCommitted: Boolean = false,
        var rejection: FeedBatchRejection? = null,
    )

    private val lock = Any()
    private val ids = AtomicLong(0)
    private val batches = LinkedHashMap<Long, MutableBatch>()
    private val activeBatchByPath = HashMap<String, Long>()
    private val batchByTicket = HashMap<TransferJournalTicket, Pair<Long, String>>()
    private val _reports = MutableStateFlow<List<FeedBatchSendReport>>(emptyList())
    val reports: StateFlow<List<FeedBatchSendReport>> = _reports.asStateFlow()

    init {
        scope.launch { undo.transferEvents.collect(::onTransferEvent) }
    }

    /** Check capacity on IO, enqueue one journal/undo batch, then report terminal outcomes. */
    suspend fun sendPathsToCategory(
        paths: List<String>,
        destinationPath: String,
        countAsFeed: Boolean = true,
        dateSubfolderFormat: String = "OFF",
    ): FeedBatchSendReport {
        val uniquePaths = paths.distinct()
        val batch = MutableBatch(
            id = ids.incrementAndGet(),
            destinationPath = destinationPath,
            files = LinkedHashMap(),
        )
        synchronized(lock) {
            val anotherBatchActive = batches.values.any { active ->
                active.files.values.any { it.status.isInProgress() }
            }
            if (anotherBatchActive && uniquePaths.isNotEmpty()) batch.rejection = FeedBatchRejection.ANOTHER_BATCH_ACTIVE
            uniquePaths.forEach { path ->
                val file = when {
                    path.isBlank() -> MutableFileResult(path, FeedBatchFileStatus.FAILED, "Empty source path")
                    anotherBatchActive ->
                        MutableFileResult(path, FeedBatchFileStatus.SKIPPED, "Another feed batch is still running")
                    activeBatchByPath.containsKey(path) ->
                        MutableFileResult(path, FeedBatchFileStatus.SKIPPED, "File is already in a feed batch")
                    else -> MutableFileResult(path, FeedBatchFileStatus.CHECKING_SPACE).also {
                        activeBatchByPath[path] = batch.id
                    }
                }
                batch.files[path] = file
            }
            batches[batch.id] = batch
            finishIfCompleteLocked(batch)
            publishLocked()
        }

        val pathsToCheck = synchronized(lock) {
            batch.files.values.filter { it.status == FeedBatchFileStatus.CHECKING_SPACE }.map { it.path }
        }
        if (pathsToCheck.isEmpty()) return report(batch.id)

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
                queuePaths.map { path ->
                    TransferEnqueueRequest(path, requireNotNull(batch.files[path]?.destinationPath))
                }
            }
            undo.doEnqueuePrepared(requests) { path, disposition, ticket ->
                onEnqueueDisposition(batch.id, path, disposition, ticket)
            }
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

    private fun applyDestinationResolution(
        batchId: Long,
        resolved: Map<String, String>,
        failures: Map<String, String>,
    ): List<String> = synchronized(lock) {
        val batch = batches[batchId] ?: return@synchronized emptyList()
        resolved.forEach { (path, destination) -> batch.files[path]?.destinationPath = destination }
        failures.forEach { (path, message) ->
            setStatusLocked(batch, path, FeedBatchFileStatus.FAILED, "Could not resolve destination: $message")
        }
        batch.files.values.filter {
            it.status == FeedBatchFileStatus.CHECKING_SPACE && it.destinationPath == null
        }.forEach { setStatusLocked(batch, it.path, FeedBatchFileStatus.FAILED, "Could not resolve destination") }
        finishIfCompleteLocked(batch)
        publishLocked()
        batch.files.values.filter { it.status == FeedBatchFileStatus.CHECKING_SPACE }.map { it.path }
    }

    private fun applyPreflight(batchId: Long, result: TransferSpaceCheckResult): List<String> = synchronized(lock) {
        val batch = batches[batchId] ?: return@synchronized emptyList()
        batch.spaceCheck = result
        val pending = batch.files.values
            .filter { it.status == FeedBatchFileStatus.CHECKING_SPACE }
            .map { it.path }
        if (!result.destinationUsable) {
            pending.forEach { setStatusLocked(batch, it, FeedBatchFileStatus.BLOCKED_DESTINATION, "Destination is unavailable") }
        } else {
            result.sameFolderPaths.forEach {
                setStatusLocked(batch, it, FeedBatchFileStatus.SKIPPED, "Already in destination")
            }
            result.missingPaths.forEach {
                setStatusLocked(batch, it, FeedBatchFileStatus.FAILED, "Source is missing or unreadable")
            }
            result.blockedBySpacePaths.forEach {
                val message = if (result.decision == TransferSpaceDecision.UNKNOWN_SPACE) {
                    "Free space could not be verified"
                } else {
                    "Not enough free space for this copy"
                }
                setStatusLocked(batch, it, FeedBatchFileStatus.BLOCKED_SPACE, message)
            }
            val allowed = result.transferablePaths.toHashSet()
            pending.filter { it in allowed }.forEach {
                batch.files[it]?.status = FeedBatchFileStatus.QUEUING
            }
            pending.filter {
                it !in allowed && it !in result.sameFolderPaths &&
                    it !in result.missingPaths && it !in result.blockedBySpacePaths
            }
                .forEach { setStatusLocked(batch, it, FeedBatchFileStatus.FAILED, "Source could not be prepared") }
        }
        finishIfCompleteLocked(batch)
        publishLocked()
        batch.files.values.filter { it.status == FeedBatchFileStatus.QUEUING }.map { it.path }
    }

    private fun onEnqueueDisposition(
        batchId: Long,
        path: String,
        disposition: FeedEnqueueDisposition,
        ticket: TransferJournalTicket?,
    ) = synchronized(lock) {
        val batch = batches[batchId] ?: return@synchronized
        val file = batch.files[path] ?: return@synchronized
        when (disposition) {
            FeedEnqueueDisposition.PENDING -> {
                file.ticket = ticket
                if (ticket != null) batchByTicket[ticket] = batchId to path
            }
            FeedEnqueueDisposition.QUEUED -> {
                if (!file.enqueueReported) batch.enqueuedCount++
                file.enqueueReported = true
                if (file.status != FeedBatchFileStatus.FAILED) {
                    state.update { it.copy(errorPaths = it.errorPaths - path) }
                }
                if (ticket != null) {
                    file.ticket = ticket
                    batchByTicket[ticket] = batchId to path
                }
                if (file.status == FeedBatchFileStatus.QUEUING) file.status = FeedBatchFileStatus.QUEUED
                releasePathIfTerminalLocked(batch, file)
            }
            FeedEnqueueDisposition.SKIPPED_SAME_FOLDER -> {
                setStatusLocked(batch, path, FeedBatchFileStatus.SKIPPED, "Already in destination")
                file.enqueueReported = true
            }
            FeedEnqueueDisposition.ALREADY_QUEUED -> {
                setStatusLocked(batch, path, FeedBatchFileStatus.SKIPPED, "File is already queued")
                file.enqueueReported = true
            }
            FeedEnqueueDisposition.INVALID_DESTINATION -> {
                setStatusLocked(batch, path, FeedBatchFileStatus.BLOCKED_DESTINATION, "Destination is unavailable")
                file.enqueueReported = true
            }
        }
        releasePathIfTerminalLocked(batch, file)
        finishIfCompleteLocked(batch)
        publishLocked()
    }

    private fun onTransferEvent(event: TransferEvent) {
        val outcome = when (event) {
            is TransferEvent.Started -> return
            is TransferEvent.Finished -> Triple(event.src, FeedBatchFileStatus.MOVED, null)
            is TransferEvent.Error -> Triple(event.src, FeedBatchFileStatus.FAILED, event.message)
        }
        synchronized(lock) {
            val (path, status, message) = outcome
            val location = when (event) {
                is TransferEvent.Finished -> event.journalTicket?.let(batchByTicket::get)
                is TransferEvent.Error -> event.journalTicket?.let(batchByTicket::get)
                is TransferEvent.Started -> null
            } ?: if (eventTicket(event) == null) activeBatchByPath[path]?.let { it to path } else null
            val (batchId, sourcePath) = location ?: return
            val batch = batches[batchId] ?: return
            val file = batch.files[sourcePath] ?: return
            if (file.status == FeedBatchFileStatus.QUEUING || file.status == FeedBatchFileStatus.QUEUED) {
                file.status = status
                file.message = message
            }
            releasePathIfTerminalLocked(batch, file)
            finishIfCompleteLocked(batch)
            publishLocked()
        }
    }

    private fun eventTicket(event: TransferEvent): TransferJournalTicket? = when (event) {
        is TransferEvent.Started -> null
        is TransferEvent.Finished -> event.journalTicket
        is TransferEvent.Error -> event.journalTicket
    }

    private fun releasePathIfTerminalLocked(batch: MutableBatch, file: MutableFileResult) {
        if (file.status.isInProgress() || !file.enqueueReported) return
        activeBatchByPath.remove(file.path, batch.id)
        file.ticket?.let(batchByTicket::remove)
    }

    private fun setStatusLocked(
        batch: MutableBatch,
        path: String,
        status: FeedBatchFileStatus,
        message: String? = null,
    ) {
        val file = batch.files[path] ?: return
        file.status = status
        file.message = message
        file.enqueueReported = true
        releasePathIfTerminalLocked(batch, file)
    }

    private fun finishIfCompleteLocked(batch: MutableBatch) {
        if (batch.undoCommitted || batch.files.values.any { it.status.isInProgress() }) return
        val successfulPaths = batch.files.values
            .filter { it.status == FeedBatchFileStatus.MOVED }
            .map { it.path }
        if (successfulPaths.isNotEmpty()) {
            feedUndoStack.push(successfulPaths)
            state.update { it.copy(feedUndoDepth = feedUndoStack.size) }
        }
        batch.undoCommitted = true
    }

    private fun blockAfterPreflightError(batchId: Long, paths: List<String>, message: String?) = synchronized(lock) {
        val batch = batches[batchId] ?: return@synchronized
        paths.forEach {
            setStatusLocked(batch, it, FeedBatchFileStatus.BLOCKED_SPACE, message ?: "Space check failed")
        }
        finishIfCompleteLocked(batch)
        publishLocked()
    }

    private fun markEnqueueFailure(batchId: Long, paths: List<String>, message: String?) = synchronized(lock) {
        val batch = batches[batchId] ?: return@synchronized
        paths.forEach { path ->
            val file = batch.files[path]
            if (file?.status == FeedBatchFileStatus.QUEUING) {
                setStatusLocked(batch, path, FeedBatchFileStatus.FAILED, message ?: "Could not enqueue file")
            }
        }
        finishIfCompleteLocked(batch)
        publishLocked()
    }

    private fun markCancelled(batchId: Long, paths: List<String>) = synchronized(lock) {
        val batch = batches[batchId] ?: return@synchronized
        paths.forEach { path ->
            val file = batch.files[path]
            if (file != null && file.status.isInProgress()) {
                setStatusLocked(batch, path, FeedBatchFileStatus.CANCELLED, "Batch send cancelled")
            }
        }
        finishIfCompleteLocked(batch)
        publishLocked()
    }

    private fun report(batchId: Long): FeedBatchSendReport = synchronized(lock) {
        batches[batchId]?.toReport() ?: error("Unknown feed batch $batchId")
    }

    private fun publishLocked() {
        while (batches.size > MAX_REPORTS) {
            val completedId = batches.values.firstOrNull { batch ->
                batch.files.values.none { it.status.isInProgress() }
            }?.id ?: break
            batches.remove(completedId)
        }
        _reports.value = batches.values.map { it.toReport() }
    }

    private fun MutableBatch.toReport() = FeedBatchSendReport(
        batchId = id,
        destinationPath = destinationPath,
        files = files.values.map { FeedBatchFileResult(it.path, it.status, it.message) },
        enqueuedCount = enqueuedCount,
        spaceCheck = spaceCheck,
        rejection = rejection,
    )

    companion object {
        private const val MAX_REPORTS = 12
    }
}
