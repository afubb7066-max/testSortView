package com.mohammadjafari.sortview.core.model

/** Opaque identifiers carried from enqueue to the transfer worker. */
data class TransferJournalTicket(
    val roundId: String,
    val entryId: String,
) {
    init {
        require(roundId.isNotBlank()) { "roundId must not be blank" }
        require(entryId.isNotBlank()) { "entryId must not be blank" }
    }
}

/** Platform-neutral size/mtime snapshot collected by the IO transfer worker. */
data class TransferFileFingerprint(
    val size: Long,
    val mtime: Long,
) {
    init {
        require(size >= 0L) { "fingerprint size must be non-negative" }
        require(mtime >= 0L) { "fingerprint mtime must be non-negative" }
    }
}

enum class TransferJournalMilestone {
    PREPARED,
    DESTINATION_RESERVED,
    RENAME_PREPARED,
    COPYING,
    VERIFIED,
    SOURCE_REMOVED,
    RENAMED,
    COMMITTED,
    FAILED,
}

/** Synchronous write-through callback; transfer workers must invoke it off the main thread. */
data class TransferJournalUpdate(
    val ticket: TransferJournalTicket,
    val milestone: TransferJournalMilestone,
    val sourcePath: String,
    val destinationDirectory: String? = null,
    val destinationPath: String? = null,
    val sourceFingerprint: TransferFileFingerprint? = null,
    val destinationFingerprint: TransferFileFingerprint? = null,
    val failureReason: String? = null,
) {
    init {
        require(sourcePath.isNotBlank()) { "sourcePath must not be blank" }
        require(destinationDirectory == null || destinationDirectory.isNotBlank()) {
            "destinationDirectory must not be blank"
        }
        require(destinationPath == null || destinationPath.isNotBlank()) {
            "destinationPath must not be blank"
        }
        require(failureReason == null || milestone == TransferJournalMilestone.FAILED) {
            "failureReason is only valid for FAILED updates"
        }
        when (milestone) {
            TransferJournalMilestone.PREPARED -> require(destinationDirectory != null)
            TransferJournalMilestone.DESTINATION_RESERVED,
            TransferJournalMilestone.RENAME_PREPARED -> require(destinationPath != null && sourceFingerprint != null)
            TransferJournalMilestone.COPYING,
            TransferJournalMilestone.SOURCE_REMOVED,
            TransferJournalMilestone.COMMITTED -> require(destinationPath != null)
            TransferJournalMilestone.VERIFIED,
            TransferJournalMilestone.RENAMED -> require(destinationPath != null && destinationFingerprint != null)
            TransferJournalMilestone.FAILED -> Unit
        }
    }
}

/** A synchronous checkpoint port used by [com.mohammadjafari.sortview.fs.TransferEngine]. */
fun interface TransferJournalPort {
    fun record(update: TransferJournalUpdate)
}

object NoOpTransferJournalPort : TransferJournalPort {
    override fun record(update: TransferJournalUpdate) = Unit
}
