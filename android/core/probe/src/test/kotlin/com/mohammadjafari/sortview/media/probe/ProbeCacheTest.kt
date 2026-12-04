package com.mohammadjafari.sortview.media.probe

import com.mohammadjafari.sortview.media.MediaGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Pure-JVM tests for [ProbeCache] + [InMemoryProbeCacheStorage] inside `:core:probe`,
 * independent of `:data:store` disk persistence.
 */
class ProbeCacheTest {

    private fun okResult(version: Int = PROBE_VERSION) = ProbeResult(
        kind = MediaGroup.IMAGE,
        status = IntegrityStatus.OK,
        reason = ProbeReason.OK,
        probeVersion = version,
    )

    @Test
    fun keyForChangesWhenAnyInputChanges() {
        val cache = ProbeCache()
        val base = cache.keyFor("vol1", "/a/b.jpg", 100L, 1000L, ProbeDepth.QUICK)
        assertNotEquals(base, cache.keyFor("vol2", "/a/b.jpg", 100L, 1000L, ProbeDepth.QUICK))
        assertNotEquals(base, cache.keyFor("vol1", "/a/c.jpg", 100L, 1000L, ProbeDepth.QUICK))
        assertNotEquals(base, cache.keyFor("vol1", "/a/b.jpg", 101L, 1000L, ProbeDepth.QUICK))
        assertNotEquals(base, cache.keyFor("vol1", "/a/b.jpg", 100L, 1001L, ProbeDepth.QUICK))
        assertNotEquals(base, cache.keyFor("vol1", "/a/b.jpg", 100L, 1000L, ProbeDepth.DEEP))
        assertNotEquals(base, cache.keyFor("vol1", "/a/b.jpg", 100L, 1000L, ProbeDepth.QUICK, PROBE_VERSION + 1))
    }

    @Test
    fun lruEvictionAndStaleVersionFilteringWorkInMemory() {
        val backing = InMemoryProbeCacheStorage()
        val cache1 = ProbeCache(storage = backing, maxEntries = 2)
        cache1.put("k1", okResult(), flushNow = true)
        cache1.put("k2", okResult(), flushNow = true)
        // Touch k1 so k2 becomes least-recently used
        assertEquals(IntegrityStatus.OK, cache1.get("k1")?.status)
        cache1.put("k3", okResult(), flushNow = true)

        assertEquals(2, cache1.size())
        assertNull(cache1.get("k2"))
        assertEquals(IntegrityStatus.OK, cache1.get("k1")?.status)
        assertEquals(IntegrityStatus.OK, cache1.get("k3")?.status)

        // Stale probeVersion entries from storage are ignored on reload
        backing.save(mapOf("stale" to okResult(version = PROBE_VERSION - 1), "fresh" to okResult()))
        val cache2 = ProbeCache(storage = backing, maxEntries = 4)
        assertNull(cache2.get("stale"))
        assertEquals(IntegrityStatus.OK, cache2.get("fresh")?.status)
    }
}
