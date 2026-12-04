package com.mohammadjafari.sortview.fs

/** Events the engine emits; order mirrors the desktop signals (main.py L1469). */
sealed class TransferEvent {
    data class Started(val src: String, val dstDir: String) : TransferEvent()
    data class Finished(val src: String, val newPath: String) : TransferEvent()
    data class Error(
        val src: String,
        val message: String,
        val kind: TransferFailureKind = TransferFailureKind.GENERAL,
    ) : TransferEvent()
}

enum class TransferFailureKind { GENERAL, INVALID_DESTINATION }

/** Transfer aborted because a failure leaves the source file untouched. */
open class TransferException(message: String) : Exception(message)

/** The destination is outside writable mounted storage, or could not be prepared. */
class InvalidDestinationException(message: String) : TransferException(message)

/** The user asked to cancel; destination leftovers are cleaned up. */
class TransferCancelled(message: String) : TransferException(message)

internal fun Throwable?.asTransferError(src: String): TransferEvent.Error {
    val failure = this
    return TransferEvent.Error(
        src = src,
        message = failure?.message ?: failure?.javaClass?.simpleName ?: "Error",
        kind = if (failure is InvalidDestinationException) {
            TransferFailureKind.INVALID_DESTINATION
        } else {
            TransferFailureKind.GENERAL
        },
    )
}

/**
 * Synchronous queue counters. They deliberately do NOT ride the event
 * flow: a StateFlow conflates to the latest counts (all a counter consumer
 * ever needs) and its updates are synchronous, so no queue tick can ever
 * be dropped (v1.0.2).
 */
data class QueueState(val queued: Int, val active: Int, val batchEnqueued: Int)
