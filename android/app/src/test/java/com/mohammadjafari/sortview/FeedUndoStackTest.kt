package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.data.FeedUndoStack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests for the v1.3.0 feed sent-files stack behind the rail Undo
 * button. The ordering contract matters on device: after every send the
 * pager auto-advances, so the rail Undo must restore the MOST RECENTLY
 * SENT path — never the file currently on screen (the v1.2.0 bug that
 * made the button permanently report "nothing to undo").
 */
class FeedUndoStackTest {

    @Test
    fun `pop returns newest first, then null when empty`() {
        val s = FeedUndoStack()
        assertNull(s.pop())
        assertEquals(0, s.size)

        s.push("/a.jpg")
        s.push("/b.mp4")
        s.push("/c.pdf")

        assertEquals(3, s.size)
        assertEquals("/c.pdf", s.pop())
        assertEquals("/b.mp4", s.pop())
        assertEquals("/a.jpg", s.pop())
        assertNull(s.pop())
    }

    @Test
    fun `remove drops one specific path and keeps the order`() {
        val s = FeedUndoStack()
        s.push("/a.jpg")
        s.push("/b.mp4")
        s.push("/c.pdf")

        // The Snackbar Undo removes exactly its own file...
        assertTrue(s.remove("/b.mp4"))
        assertFalse(s.remove("/b.mp4"))
        // ...and the rail Undo continues with the newest remaining one.
        assertEquals("/c.pdf", s.pop())
        assertEquals("/a.jpg", s.pop())
        assertNull(s.pop())
    }

    @Test
    fun `pushing the same path again moves it to the top`() {
        val s = FeedUndoStack()
        s.push("/a.jpg")
        s.push("/b.mp4")
        // A re-send (undo then send again) must not duplicate or hide /a.
        s.push("/a.jpg")

        assertEquals(2, s.size)
        assertEquals("/a.jpg", s.pop())
        assertEquals("/b.mp4", s.pop())
    }

    @Test
    fun `clear forgets everything`() {
        val s = FeedUndoStack()
        s.push("/a.jpg")
        s.push("/b.mp4")
        s.clear()
        assertEquals(0, s.size)
        assertNull(s.pop())
    }
}
