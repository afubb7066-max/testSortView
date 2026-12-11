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

/** A transfer queued together so its PREPARED journal entries can be persisted as one batch. */
data class TransferEnqueueRequest(
    val src: String,
    val dstDir: String,
    val journalTicket: TransferJournalTicket? = null,
) {
    init {
        require(src.isNotBlank()) { "source path must not be blank" }
        require(dstDir.isNotBlank()) { "destination directory must not be blank" }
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
    val recoveryMarkerPath: String? = null,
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
        require(recoveryMarkerPath == null || recoveryMarkerPath.isNotBlank()) {
            "recoveryMarkerPath must not be blank"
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

    /** Persist a worker batch's write-ahead entries; durable stores should override atomically. */
    fun recordBatch(updates: List<TransferJournalUpdate>) {
        require(updates.all { it.milestone == TransferJournalMilestone.PREPARED }) {
            "recordBatch accepts PREPARED entries only"
        }
        updates.forEach(::record)
    }

    /** Persist a directory created for this round so Undo can remove it if it stays empty. */
    fun recordCreatedDirectory(roundId: String, path: String) = Unit

    /** Keep transfer ownership markers until a deferred COMMITTED batch is durably flushed. */
    fun deferRecoveryMarkerCleanupUntilCommitFlush(): Boolean = false
}

object NoOpTransferJournalPort : TransferJournalPort {
    override fun record(update: TransferJournalUpdate) = Unit
}
