package com.mohammadjafari.sortview.ui.feed

import com.mohammadjafari.sortview.core.controller.FeedBatchFileResult
import com.mohammadjafari.sortview.core.controller.FeedBatchFileStatus
import com.mohammadjafari.sortview.core.controller.FeedBatchSendReport
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.media.MediaGroup
import org.junit.Assert.assertEquals
import org.junit.Test

class FeedVisibilityTest {

    private val first = file("/feed/a.jpg")
    private val second = file("/feed/b.jpg")
    private val third = file("/feed/c.jpg")

    @Test
    fun `hidden and pending paths disappear from the cached sorted snapshot immediately`() {
        val cachedOrder = listOf(first, second, third)

        assertEquals(
            listOf(second, third),
            visibleFeedFiles(
                orderedFiles = cachedOrder,
                sourcePaths = cachedOrder.mapTo(mutableSetOf()) { it.path },
                hiddenPaths = setOf(first.path),
                pendingTransferPaths = emptySet(),
            ),
        )
        assertEquals(
            listOf(first, third),
            visibleFeedFiles(
                orderedFiles = cachedOrder,
                sourcePaths = cachedOrder.mapTo(mutableSetOf()) { it.path },
                hiddenPaths = emptySet(),
                pendingTransferPaths = setOf(second.path),
            ),
        )
    }

    @Test
    fun `a moved file disappears even before the sorted snapshot is recomputed`() {
        val cachedOrder = listOf(first, second, third)

        assertEquals(
            listOf(second, third),
            visibleFeedFiles(
                orderedFiles = cachedOrder,
                sourcePaths = setOf(second.path, third.path),
                hiddenPaths = emptySet(),
                pendingTransferPaths = emptySet(),
            ),
        )
    }

    @Test
    fun `optimistic hides survive refreshes but clear after failure or settled removal`() {
        val hidden = setOf(first.path, second.path, third.path)

        assertEquals(
            setOf(first.path, second.path),
            retainFeedHiddenPaths(
                hiddenPaths = hidden,
                sourcePaths = setOf(first.path, second.path, third.path),
                pendingTransferPaths = setOf(first.path),
                errorPaths = setOf(third.path),
                scanning = true,
            ),
        )
        assertEquals(
            setOf(first.path),
            retainFeedHiddenPaths(
                hiddenPaths = hidden,
                sourcePaths = setOf(first.path),
                pendingTransferPaths = setOf(first.path),
                errorPaths = setOf(third.path),
                scanning = false,
            ),
        )
    }

    @Test
    fun `batch completion does not reveal an overlapping active transfer`() {
        val report = FeedBatchSendReport(
            batchId = 7,
            destinationPath = "/categories/sorted",
            files = listOf(
                FeedBatchFileResult(first.path, FeedBatchFileStatus.MOVED),
                FeedBatchFileResult(second.path, FeedBatchFileStatus.SKIPPED),
                FeedBatchFileResult(third.path, FeedBatchFileStatus.FAILED),
            ),
            enqueuedCount = 2,
            spaceCheck = null,
        )

        assertEquals(
            setOf(third.path),
            feedBatchPathsToReveal(report, pendingTransferPaths = setOf(second.path)),
        )
    }

    private fun file(path: String) = SortFile(path, path.substringAfterLast('/'), MediaGroup.IMAGE)
}
