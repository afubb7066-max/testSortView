package com.mohammadjafari.sortview.media.probe

import java.security.MessageDigest

/**
 * Bounded LRU cache for [ProbeResult] entries (S20), decoupled from concrete
 * persistence via [ProbeCacheStorage].
 *
 * Keyed by SHA-256 of `volumeId|canonicalPath|size|mtime|probeVersion|depth`
 * so any file modification, volume change, or walker version bump automatically
 * invalidates stale entries.
 */
class ProbeCache(
    private val storage: ProbeCacheStorage = InMemoryProbeCacheStorage(),
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
) {
    private val lock = Any()
    private var loaded = false
    private val entries = LinkedHashMap<String, ProbeResult>(256, 0.75f, true)
    private var dirtyCount = 0

    fun keyFor(
        volumeId: String,
        canonicalPath: String,
        size: Long,
        mtime: Long,
        depth: ProbeDepth,
        probeVersion: Int = PROBE_VERSION,
    ): String {
        val raw = "$volumeId|$canonicalPath|$size|$mtime|$probeVersion|${depth.name}"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            sb.append(HEX[v ushr 4]).append(HEX[v and 0x0F])
        }
        return sb.toString()
    }

    fun get(key: String): ProbeResult? = synchronized(lock) {
        ensureLoaded()
        entries[key]
    }

    fun put(key: String, result: ProbeResult, flushNow: Boolean = false) {
        synchronized(lock) {
            ensureLoaded()
            entries[key] = result
            trimToMax()
            dirtyCount++
            if (flushNow || dirtyCount >= FLUSH_BATCH_SIZE) {
                flushLocked()
            }
        }
    }

    fun flush() {
        synchronized(lock) {
            if (loaded && dirtyCount > 0) flushLocked()
        }
    }

    fun clear() {
        synchronized(lock) {
            entries.clear()
            loaded = true
            dirtyCount = 0
            runCatching { storage.save(emptyMap()) }
        }
    }

    fun size(): Int = synchronized(lock) {
        ensureLoaded()
        entries.size
    }

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        val persisted = runCatching { storage.load() }.getOrNull() ?: return
        for ((k, v) in persisted) {
            if (v.probeVersion != PROBE_VERSION) continue
            entries[k] = v
        }
        trimToMax()
    }

    private fun trimToMax() {
        while (entries.size > maxEntries) {
            val oldest = entries.keys.firstOrNull() ?: break
            entries.remove(oldest)
        }
    }

    private fun flushLocked() {
        val snapshot = LinkedHashMap<String, ProbeResult>(entries)
        runCatching { storage.save(snapshot) }
        dirtyCount = 0
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 10_000
        private const val FLUSH_BATCH_SIZE = 32
        private val HEX = "0123456789abcdef".toCharArray()
    }
}
