package com.mohammadjafari.sortview.media.probe

import com.mohammadjafari.sortview.data.store.AtomicJsonStore
import com.mohammadjafari.sortview.media.MediaGroup
import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.Serializable

@Serializable
internal data class ProbeCacheEntryDto(
    val kind: String,
    val status: String,
    val reason: String,
    val width: Int? = null,
    val height: Int? = null,
    val durationMs: Long? = null,
    val detectedFormat: String? = null,
    val probeVersion: Int = PROBE_VERSION,
)

@Serializable
internal data class ProbeCacheDoc(
    val entries: Map<String, ProbeCacheEntryDto> = emptyMap(),
)

/**
 * Crash-safe disk cache for [ProbeResult] entries (S20) built on [AtomicJsonStore].
 *
 * Keyed by SHA-256 of `volumeId|canonicalPath|size|mtime|probeVersion|depth`
 * so any file modification, volume change, or walker version bump automatically
 * invalidates stale entries. Any corrupted or outdated entry is silently ignored.
 */
class ProbeCache(
    cacheFile: File,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
) {
    private val lock = Any()
    private val store = AtomicJsonStore(
        file = cacheFile,
        serializer = ProbeCacheDoc.serializer(),
        defaultFactory = { ProbeCacheDoc() },
        currentSchemaVersion = PROBE_VERSION,
    )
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
            runCatching { store.updateAndFlush { ProbeCacheDoc() } }
        }
    }

    fun size(): Int = synchronized(lock) {
        ensureLoaded()
        entries.size
    }

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        val doc = runCatching { store.load() }.getOrNull() ?: return
        for ((k, dto) in doc.entries) {
            val parsed = dto.toProbeResult() ?: continue
            entries[k] = parsed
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
        val snapshot = LinkedHashMap<String, ProbeCacheEntryDto>(entries.size)
        for ((k, v) in entries) {
            snapshot[k] = v.toDto()
        }
        runCatching { store.updateAndFlush { ProbeCacheDoc(entries = snapshot) } }
        dirtyCount = 0
    }

    private fun ProbeResult.toDto() = ProbeCacheEntryDto(
        kind = kind.name,
        status = status.name,
        reason = reason.name,
        width = width,
        height = height,
        durationMs = durationMs,
        detectedFormat = detectedFormat,
        probeVersion = probeVersion,
    )

    private fun ProbeCacheEntryDto.toProbeResult(): ProbeResult? {
        if (probeVersion != PROBE_VERSION) return null
        return try {
            ProbeResult(
                kind = MediaGroup.valueOf(kind),
                status = IntegrityStatus.valueOf(status),
                reason = ProbeReason.valueOf(reason),
                width = width,
                height = height,
                durationMs = durationMs,
                detectedFormat = detectedFormat,
                probeVersion = probeVersion,
            )
        } catch (_: Throwable) {
            null
        }
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 10_000
        private const val FLUSH_BATCH_SIZE = 32
        private val HEX = "0123456789abcdef".toCharArray()
    }
}
