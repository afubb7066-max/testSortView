package com.mohammadjafari.sortview.ui.feed

import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.media.MediaGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedPlayerPoolTest {

    private data class FakePlayer(val id: Int) {
        var path: String? = null
        var playing = false
        var prepareCount = 0
        var clearCount = 0
        var releaseCount = 0
    }

    private class FakeSlot(id: Int) : FeedPlayerSlot<FakePlayer> {
        override val player = FakePlayer(id)

        override fun prepare(file: SortFile) {
            check(player.releaseCount == 0)
            player.path = file.path
            player.prepareCount++
        }

        override fun play() {
            player.playing = true
        }

        override fun pause() {
            player.playing = false
        }

        override fun clear() {
            player.path = null
            player.clearCount++
        }

        override fun release() {
            pause()
            clear()
            player.releaseCount++
        }
    }

    private val created = mutableListOf<FakeSlot>()
    private val pool = FeedPlayerPool {
        FakeSlot(created.size).also(created::add)
    }

    @Test
    fun `prepared successor is promoted without another prepare and pool stays at two`() {
        val first = file("/feed/first.mp4")
        val second = file("/feed/second.mp4")
        val third = file("/feed/third.mp4")
        val active = pool.activate(first, autoplay = true)
        val prefetched = requireNotNull(pool.preload(second))

        assertNotSame(active, prefetched)
        assertEquals(2, pool.playerCount)
        assertEquals(1, created[1].player.prepareCount)
        assertFalse(created[1].player.playing)

        val promoted = pool.activate(second, autoplay = true)
        assertSame(prefetched, promoted)
        assertEquals(1, created[1].player.prepareCount)
        assertEquals(second.path, pool.activePath)
        assertTrue(created[1].player.playing)
        assertFalse(created[0].player.playing)

        pool.preload(third)
        assertEquals(2, pool.playerCount)
        assertEquals(third.path, pool.prefetchedPath)
        assertEquals(2, created.count { it.player.releaseCount == 0 })
    }

    @Test
    fun `changing successor clears the old file handle`() {
        pool.activate(file("/feed/current.mp4"), autoplay = true)
        pool.preload(file("/feed/old-next.mp4"))
        val oldNext = created[1].player

        pool.preload(file("/feed/new-next.mp4"))

        assertEquals(1, oldNext.clearCount)
        assertEquals(2, oldNext.prepareCount)
        assertEquals("/feed/new-next.mp4", oldNext.path)
        assertEquals("/feed/new-next.mp4", pool.prefetchedPath)
        assertEquals(2, pool.playerCount)
    }

    @Test
    fun `releasePath clears matching active and prefetched media`() {
        val current = file("/feed/current.mp4")
        val next = file("/feed/next.mp4")
        pool.activate(current, autoplay = true)
        pool.preload(next)

        assertTrue(pool.releasePath(next.path))
        assertNull(pool.prefetchedPath)
        assertNull(created[1].player.path)
        assertEquals(current.path, pool.activePath)
        assertTrue(pool.releasePath(current.path))
        assertNull(pool.activePath)
        assertNull(created[0].player.path)
        assertFalse(pool.releasePath("/feed/not-loaded.mp4"))
    }

    @Test
    fun `stop and disposal cleanup release every slot and allow recreation`() {
        pool.activate(file("/feed/current.mp4"), autoplay = true)
        pool.preload(file("/feed/next.mp4"))
        val oldPlayers = created.map { it.player }

        pool.onStop()
        val afterStopReleaseCounts = oldPlayers.map { it.releaseCount }
        pool.onDispose()

        assertEquals(listOf(1, 1), afterStopReleaseCounts)
        assertEquals(0, pool.playerCount)
        assertNull(pool.activePlayer)
        assertNull(pool.prefetchedPath)
        assertTrue(oldPlayers.all { it.releaseCount == 1 })

        pool.activate(file("/feed/after-resume.mp4"), autoplay = false)
        pool.preload(file("/feed/after-resume-next.mp4"))
        assertEquals(2, pool.playerCount)
        assertNotSame(oldPlayers.first(), pool.activePlayer)
        assertTrue(created.count { it.player.releaseCount == 0 } <= 2)

        pool.onDispose()
        assertEquals(0, created.count { it.player.releaseCount == 0 })
    }

    @Test
    fun `clearing active media preserves its reusable player instance`() {
        val current = file("/feed/current.mp4")
        val active = pool.activate(current, autoplay = true)

        assertSame(active, pool.clearActive())

        assertNull(pool.activePath)
        assertNull(created.single().player.path)
        assertEquals(1, pool.playerCount)
    }

    private fun file(path: String) = SortFile(
        path = path,
        name = path.substringAfterLast('/'),
        group = MediaGroup.VIDEO,
    )
}
