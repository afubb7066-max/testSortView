package com.mohammadjafari.sortview.ui.grid

import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.media.MediaGroup
import org.junit.Assert.assertEquals
import org.junit.Test

class GridBatchVisibilityTest {
    @Test
    fun acceptedFilesDisappearImmediatelyAndFailedFilesReturnWhenNoLongerInFlight() {
        val files = listOf("one.jpg", "two.jpg", "three.jpg").map { name ->
            SortFile("/source/$name", name, MediaGroup.IMAGE)
        }
        val visibleWhilePending = gridFilesVisibleDuringTransfer(
            files = files,
            pendingTransferPaths = setOf(files[0].path),
            movingPaths = setOf(files[1].path),
        )
        assertEquals(listOf(files[2]), visibleWhilePending)

        // A terminal failure clears its in-flight marker, so that source is selectable again.
        val visibleAfterFirstFails = gridFilesVisibleDuringTransfer(
            files = files,
            pendingTransferPaths = emptySet(),
            movingPaths = setOf(files[1].path),
        )
        assertEquals(listOf(files[0], files[2]), visibleAfterFirstFails)

        val visibleAfterQueueDrains = gridFilesVisibleDuringTransfer(
            files = files,
            pendingTransferPaths = emptySet(),
            movingPaths = emptySet(),
        )
        assertEquals(files, visibleAfterQueueDrains)
    }
}
