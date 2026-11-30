package com.mohammadjafari.sortview.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.4.0: pin the fast-seal contract that keeps the feed Undo off its
 * 15 s deadline for sub-millisecond transfers (rename-only sends).
 *
 * The ViewModel now runs `undo.sealIfQueueIdle()` at the tail of
 * onTransferFinished / onTransferError whenever the engine queue is idle,
 * plus a reconcile+seal at the head of undoFeedSend. The coordinator
 * contract underneath: the LAST report-back closes the batch immediately,
 * with no extra progress tick needed — and a re-booked leftover round
 * (the drain-vs-event race) seals in the same pass instead of sitting
 * open until something else happens to check.
 */
class UndoSealFastPathTest {

    @Test
    fun `the last report back seals the batch immediately`() {
        val undo = UndoCoordinator()
        undo.openBatchIfClosed()
        undo.expect(1)
        assertTrue(undo.record("a", "b"))
        // The v1.4.0 tail of onTransferFinished: seal at once, no idle tick.
        assertTrue(undo.sealIfQueueIdle())
        assertFalse(undo.hasOpenBatch)
    }

    @Test
    fun `an idle seal waits for every expected report`() {
        val undo = UndoCoordinator()
        undo.openBatchIfClosed()
        undo.expect(2)
        assertTrue(undo.record("a", "b"))
        // The second file is still in flight — the seal must NOT close yet.
        assertFalse(undo.sealIfQueueIdle())
        undo.reportBackWithoutPair() // the second file reported back failed
        assertTrue(undo.sealIfQueueIdle())
        assertFalse(undo.hasOpenBatch)
    }

    @Test
    fun `a re-booked leftover round seals in one pass`() {
        // The phantom-open scenario: a pair already booked by the backlog
        // drain lands on the live collector after the batch was sealed.
        // It is re-booked as its own single round (v1.0.3) — and the new
        // tail seal closes that round right away instead of leaving an
        // open batch that locked Undo behind the 15 s deadline.
        val undo = UndoCoordinator()
        undo.openBatchIfClosed()
        undo.expect(1)
        assertTrue(undo.record("a", "b"))
        assertTrue(undo.sealIfQueueIdle()) // the drain path sealed the round
        // The live event arrives late and re-books (v1.0.3 branch):
        undo.openBatchIfClosed()
        undo.expect(1)
        assertTrue(undo.record("a", "b"))
        assertTrue(undo.sealIfQueueIdle()) // v1.4.0: closed immediately
        assertFalse(undo.hasOpenBatch)
    }

    @Test
    fun `seal without an open batch is a no-op`() {
        val undo = UndoCoordinator()
        assertFalse(undo.sealIfQueueIdle())
        assertFalse(undo.hasOpenBatch)
    }
}
