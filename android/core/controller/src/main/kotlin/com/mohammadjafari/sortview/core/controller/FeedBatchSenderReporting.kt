package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.TransferJournalTicket
import com.mohammadjafari.sortview.fs.TransferEvent
import com.mohammadjafari.sortview.fs.TransferSpaceCheckResult
import com.mohammadjafari.sortview.fs.TransferSpaceDecision
import kotlinx.coroutines.flow.update

private const val MAX_REPORTS = 12

internal fun FeedBatchSender.applyDestinationResolution(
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

internal fun FeedBatchSender.applyPreflight(batchId: Long, result: TransferSpaceCheckResult): List<String> = synchronized(lock) {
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

internal fun FeedBatchSender.onEnqueueDisposition(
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
            if (ticket != null) {
                batch.undoRoundId = ticket.roundId
                batchByTicket[ticket] = batchId to path
            }
        }
        FeedEnqueueDisposition.QUEUED -> {
            if (!file.enqueueReported) batch.enqueuedCount++
            file.enqueueReported = true
            if (file.status != FeedBatchFileStatus.FAILED) {
                state.update { it.copy(errorPaths = it.errorPaths - path) }
            }
            if (ticket != null) {
                file.ticket = ticket
                batch.undoRoundId = ticket.roundId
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
        FeedEnqueueDisposition.CANCELLED -> {
            setStatusLocked(batch, path, FeedBatchFileStatus.CANCELLED, "Transfer cancelled")
            file.enqueueReported = true
        }
    }
    releasePathIfTerminalLocked(batch, file)
    finishIfCompleteLocked(batch)
    publishLocked()
}

internal fun FeedBatchSender.onTransferEvent(event: TransferEvent) {
    val outcome = when (event) {
        is TransferEvent.Started -> return
        is TransferEvent.Finished -> Triple(event.src, FeedBatchFileStatus.MOVED, null)
        is TransferEvent.Error -> Triple(event.src, FeedBatchFileStatus.FAILED, event.message)
        is TransferEvent.Cancelled -> Triple(event.src, FeedBatchFileStatus.CANCELLED, "Transfer cancelled")
    }
    synchronized(lock) {
        val (path, status, message) = outcome
        val location = when (event) {
            is TransferEvent.Finished -> event.journalTicket?.let(batchByTicket::get)
            is TransferEvent.Error -> event.journalTicket?.let(batchByTicket::get)
            is TransferEvent.Cancelled -> event.journalTicket?.let(batchByTicket::get)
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

internal fun FeedBatchSender.eventTicket(event: TransferEvent): TransferJournalTicket? = when (event) {
    is TransferEvent.Started -> null
    is TransferEvent.Finished -> event.journalTicket
    is TransferEvent.Error -> event.journalTicket
    is TransferEvent.Cancelled -> event.journalTicket
}

internal fun FeedBatchSender.releasePathIfTerminalLocked(batch: FeedBatchSender.MutableBatch, file: FeedBatchSender.MutableFileResult) {
    if (file.status.isInProgress() || !file.enqueueReported) return
    val released = activeBatchByPath.remove(file.path, batch.id)
    if (released && file.ownsPendingVisibility) {
        state.update { it.copy(pendingTransferPaths = it.pendingTransferPaths - file.path) }
    }
    file.ticket?.let(batchByTicket::remove)
}

internal fun FeedBatchSender.setStatusLocked(
    batch: FeedBatchSender.MutableBatch,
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

internal fun FeedBatchSender.finishIfCompleteLocked(batch: FeedBatchSender.MutableBatch) {
    if (batch.outcomeReported || batch.files.values.any { it.status.isInProgress() }) return
    val successfulPaths = batch.files.values
        .filter { it.status == FeedBatchFileStatus.MOVED }
        .map { it.path }
    if (successfulPaths.isEmpty()) batch.undoSettled = true
    batch.outcomeReported = true
    batch.reportComplete.complete(Unit)
}

internal fun FeedBatchSender.blockAfterJournalFailure(batchId: Long, paths: List<String>) = synchronized(lock) {
    val batch = batches[batchId] ?: return@synchronized
    paths.forEach { path ->
        val file = batch.files[path]
        if (file?.status?.isInProgress() == true) {
            setStatusLocked(
                batch,
                path,
                FeedBatchFileStatus.FAILED,
                "Undo journal could not be saved; transfer was not queued to protect recovery",
            )
        }
    }
    finishIfCompleteLocked(batch)
    publishLocked()
}

internal fun FeedBatchSender.blockAfterPreflightError(batchId: Long, paths: List<String>, message: String?) = synchronized(lock) {
    val batch = batches[batchId] ?: return@synchronized
    paths.forEach {
        setStatusLocked(batch, it, FeedBatchFileStatus.BLOCKED_SPACE, message ?: "Space check failed")
    }
    finishIfCompleteLocked(batch)
    publishLocked()
}

internal fun FeedBatchSender.markEnqueueFailure(batchId: Long, paths: List<String>, message: String?) = synchronized(lock) {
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

internal fun FeedBatchSender.markCancelled(batchId: Long, paths: List<String>) = synchronized(lock) {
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

internal fun FeedBatchSender.report(batchId: Long): FeedBatchSendReport = synchronized(lock) {
    batches[batchId]?.toReport() ?: error("Unknown feed batch $batchId")
}

internal fun FeedBatchSender.publishLocked() {
    while (batches.size > MAX_REPORTS) {
        val completedId = batches.values.firstOrNull { batch ->
            batch.files.values.none { it.status.isInProgress() } &&
                (batch.files.values.none { it.status == FeedBatchFileStatus.MOVED } || batch.undoSettled)
        }?.id ?: break
        batches.remove(completedId)
    }
    _reports.value = batches.values.map { it.toReport() }
}

private fun FeedBatchSender.MutableBatch.toReport() = FeedBatchSendReport(
    batchId = id,
    destinationPath = destinationPath,
    files = files.values.map { FeedBatchFileResult(it.path, it.status, it.message) },
    enqueuedCount = enqueuedCount,
    spaceCheck = spaceCheck,
    undoRoundId = undoRoundId,
    undoSettled = undoSettled,
    undoAvailable = undoAvailable,
)
