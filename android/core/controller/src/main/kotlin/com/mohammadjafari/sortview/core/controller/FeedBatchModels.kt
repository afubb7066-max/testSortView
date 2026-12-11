package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.fs.TransferSpaceCheckResult

/** Per-file enqueue decisions reported by [UndoController.doEnqueue]. */
enum class FeedEnqueueDisposition {
    PENDING,
    QUEUED,
    SKIPPED_SAME_FOLDER,
    ALREADY_QUEUED,
    INVALID_DESTINATION,
}

enum class FeedBatchRejection {
    ANOTHER_BATCH_ACTIVE,
}

enum class FeedBatchFileStatus {
    CHECKING_SPACE,
    QUEUING,
    QUEUED,
    MOVED,
    FAILED,
    SKIPPED,
    BLOCKED_SPACE,
    BLOCKED_DESTINATION,
    CANCELLED,
}

data class FeedBatchFileResult(
    val path: String,
    val status: FeedBatchFileStatus,
    val message: String? = null,
)

data class FeedBatchSendReport(
    val batchId: Long,
    val destinationPath: String,
    val files: List<FeedBatchFileResult>,
    val enqueuedCount: Int,
    val spaceCheck: TransferSpaceCheckResult?,
    val rejection: FeedBatchRejection? = null,
) {
    val totalCount: Int get() = files.size
    val movedCount: Int get() = files.count { it.status == FeedBatchFileStatus.MOVED }
    val failedCount: Int get() = files.count {
        it.status == FeedBatchFileStatus.FAILED ||
            it.status == FeedBatchFileStatus.BLOCKED_SPACE ||
            it.status == FeedBatchFileStatus.BLOCKED_DESTINATION
    }
    val skippedCount: Int get() =
        files.count { it.status == FeedBatchFileStatus.SKIPPED || it.status == FeedBatchFileStatus.CANCELLED }
    val isComplete: Boolean get() = files.none { it.status.isInProgress() }
}

internal fun FeedBatchFileStatus.isInProgress(): Boolean =
    this == FeedBatchFileStatus.CHECKING_SPACE ||
        this == FeedBatchFileStatus.QUEUING ||
        this == FeedBatchFileStatus.QUEUED
