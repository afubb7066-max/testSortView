package com.mohammadjafari.sortview.fs

/** Events the engine emits; order mirrors the desktop signals (main.py L1469). */
sealed class TransferEvent {
    data class Started(val src: String, val dstDir: String) : TransferEvent()
    data class Finished(
        val src: String,
        val newPath: String,
        val journalTicket: com.mohammadjafari.sortview.core.model.TransferJournalTicket? = null,
    ) : TransferEvent()
    data class Error(
        val src: String,
        val message: String,
        val kind: TransferFailureKind = TransferFailureKind.GENERAL,
        val journalTicket: com.mohammadjafari.sortview.core.model.TransferJournalTicket? = null,
    ) : TransferEvent()

    /** A queued (not yet started) transfer removed by the user/service cancel action. */
    data class Cancelled(
        val src: String,
        val journalTicket: com.mohammadjafari.sortview.core.model.TransferJournalTicket? = null,
    ) : TransferEvent()
}

/** Detailed result for dropping queued work while retaining the legacy count API. */
data class TransferCancellationResult(
    val droppedCount: Int,
    val droppedSources: List<String> = emptyList(),
) {
    init {
        require(droppedCount >= 0) { "droppedCount must not be negative" }
        require(droppedSources.none(String::isBlank)) { "droppedSources must not contain blank paths" }
        require(droppedSources.distinct().size == droppedSources.size) { "droppedSources must be unique" }
        require(droppedSources.size <= droppedCount) { "droppedSources cannot exceed droppedCount" }
    }
}

enum class TransferFailureKind { GENERAL, INVALID_DESTINATION, JOURNAL_WRITE }

/** A journal failure is surfaced clearly; before deletion the source remains untouched. */
class UndoJournalWriteFailure(
    val userMessage: String,
    cause: Throwable,
) : Exception(userMessage, cause)

internal fun Exception.asUndoJournalWriteFailure(message: String): UndoJournalWriteFailure =
    this as? UndoJournalWriteFailure ?: UndoJournalWriteFailure(message, this)

/** Transfer aborted because a failure leaves the source file untouched. */
open class TransferException(message: String) : Exception(message)

/** The destination is outside writable mounted storage, or could not be prepared. */
class InvalidDestinationException(message: String) : TransferException(message)

/** The user asked to cancel; destination leftovers are cleaned up. */
class TransferCancelled(message: String) : TransferException(message)

internal fun Throwable?.asTransferError(
    src: String,
    journalTicket: com.mohammadjafari.sortview.core.model.TransferJournalTicket? = null,
): TransferEvent.Error {
    val failure = this
    return TransferEvent.Error(
        src = src,
        message = when (failure) {
            is UndoJournalWriteFailure -> failure.userMessage
            else -> failure?.message ?: failure?.javaClass?.simpleName ?: "Error"
        },
        kind = when (failure) {
            is InvalidDestinationException -> TransferFailureKind.INVALID_DESTINATION
            is UndoJournalWriteFailure -> TransferFailureKind.JOURNAL_WRITE
            else -> TransferFailureKind.GENERAL
        },
        journalTicket = journalTicket,
    )
}

/**
 * Synchronous queue counters. They deliberately do NOT ride the event
 * flow: a StateFlow conflates to the latest counts (all a counter consumer
 * ever needs) and its updates are synchronous, so no queue tick can ever
 * be dropped (v1.0.2).
 */
data class QueueState(val queued: Int, val active: Int, val batchEnqueued: Int)
