package com.mohammadjafari.sortview.ui.feed

import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.controller.FeedBatchFileResult
import com.mohammadjafari.sortview.core.controller.FeedBatchFileStatus
import com.mohammadjafari.sortview.core.controller.FeedBatchRejection
import com.mohammadjafari.sortview.core.controller.FeedBatchSendReport
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class FeedBatchFailureDetailsTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Test
    fun includesOnlyFailedFilesAndReportsHowManyNamesWereOmitted() {
        val report = report(
            files = listOf(
                file("a.jpg", FeedBatchFileStatus.FAILED),
                file("b.jpg", FeedBatchFileStatus.BLOCKED_SPACE),
                file("c.jpg", FeedBatchFileStatus.SKIPPED),
                file("d.jpg", FeedBatchFileStatus.BLOCKED_DESTINATION),
                file("e.jpg", FeedBatchFileStatus.MOVED),
            ),
        )

        assertEquals(
            FeedBatchFailureDetails(listOf("a.jpg", "b.jpg"), remainingCount = 1),
            feedBatchFailureDetails(report, maxNames = 2),
        )
    }

    @Test
    fun activeBatchRejectionExplainsThatNothingWasQueued() {
        val report = report(
            files = listOf(file("kept.jpg", FeedBatchFileStatus.SKIPPED)),
            rejection = FeedBatchRejection.ANOTHER_BATCH_ACTIVE,
        )

        assertEquals(
            context.getString(R.string.feed_batch_rejected_active),
            feedBatchSummaryMessage(context, report),
        )
    }

    @Test
    fun completedSummaryNamesFailedFiles() {
        val report = report(
            files = listOf(
                file("moved.jpg", FeedBatchFileStatus.MOVED),
                file("broken.mp4", FeedBatchFileStatus.FAILED),
            ),
            enqueuedCount = 2,
        )
        val summary = context.getString(R.string.feed_batch_send_summary, 1, 2, 1, 0)
        val failures = context.getString(R.string.feed_batch_send_failed_files, "broken.mp4")

        assertEquals("$summary\n$failures", feedBatchSummaryMessage(context, report))
    }

    private fun file(name: String, status: FeedBatchFileStatus) =
        FeedBatchFileResult("/source/$name", status)

    private fun report(
        files: List<FeedBatchFileResult>,
        enqueuedCount: Int = 0,
        rejection: FeedBatchRejection? = null,
    ) = FeedBatchSendReport(
        batchId = 1L,
        destinationPath = "/destination",
        files = files,
        enqueuedCount = enqueuedCount,
        spaceCheck = null,
        rejection = rejection,
    )
}
