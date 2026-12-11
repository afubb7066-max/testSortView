package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.data.FeedUndoStack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM contract tests for single-file and grouped feed undo actions. */
class FeedUndoStackTest {

    @Test
    fun `pop returns newest action first then null when empty`() {
        val stack = FeedUndoStack()
        assertNull(stack.pop())
        assertEquals(0, stack.size)

        stack.push("/a.jpg")
        stack.push(listOf("/b.mp4", "/c.pdf"))
        stack.push("/d.png")

        assertEquals(3, stack.size)
        assertEquals(listOf("/d.png"), stack.pop())
        assertEquals(listOf("/b.mp4", "/c.pdf"), stack.pop())
        assertEquals(listOf("/a.jpg"), stack.pop())
        assertNull(stack.pop())
    }

    @Test
    fun `range paths are deduplicated and stay in one ordered action`() {
        val stack = FeedUndoStack()
        stack.push(listOf("/a.jpg", "/b.jpg", "/a.jpg"))

        assertEquals(1, stack.size)
        assertEquals(listOf("/a.jpg", "/b.jpg"), stack.pop())
    }

    @Test
    fun `remove drops the whole action containing a path`() {
        val stack = FeedUndoStack()
        stack.push("/a.jpg")
        stack.push(listOf("/b.mp4", "/c.pdf"))
        stack.push("/d.png")

        assertTrue(stack.remove("/c.pdf"))
        assertFalse(stack.remove("/c.pdf"))
        assertEquals(listOf("/d.png"), stack.pop())
        assertEquals(listOf("/a.jpg"), stack.pop())
        assertNull(stack.pop())
    }

    @Test
    fun `resending a path moves it to newest action without duplicate`() {
        val stack = FeedUndoStack()
        stack.push(listOf("/a.jpg", "/b.jpg"))
        stack.push("/c.mp4")
        stack.push("/a.jpg")

        assertEquals(listOf("/a.jpg"), stack.pop())
        assertEquals(listOf("/c.mp4"), stack.pop())
        // The unrelated member of the original range remains undoable.
        assertEquals(listOf("/b.jpg"), stack.pop())
        assertNull(stack.pop())
    }

    @Test
    fun `round id removes only its action after a path is resent`() {
        val stack = FeedUndoStack()
        stack.push(listOf("/a.jpg", "/b.jpg"), "round-old")
        stack.push(listOf("/a.jpg"), "round-new")

        assertTrue(stack.removeAction("round-old"))
        assertEquals(listOf("/a.jpg"), stack.pop())
        assertNull(stack.pop())
    }

    @Test
    fun `clear forgets all actions`() {
        val stack = FeedUndoStack()
        stack.push("/a.jpg")
        stack.push(listOf("/b.mp4", "/c.pdf"))
        stack.clear()

        assertEquals(0, stack.size)
        assertNull(stack.pop())
    }
}
