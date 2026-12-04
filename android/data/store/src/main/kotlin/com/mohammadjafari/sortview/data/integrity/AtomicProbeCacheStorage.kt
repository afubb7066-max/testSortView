package com.mohammadjafari.sortview.data.integrity

import com.mohammadjafari.sortview.data.store.AtomicJsonStore
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.media.probe.IntegrityStatus
import com.mohammadjafari.sortview.media.probe.PROBE_VERSION
import com.mohammadjafari.sortview.media.probe.ProbeCache
import com.mohammadjafari.sortview.media.probe.ProbeCacheStorage
import com.mohammadjafari.sortview.media.probe.ProbeReason
import com.mohammadjafari.sortview.media.probe.ProbeResult
import java.io.File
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
 * Crash-safe [AtomicJsonStore] implementation of [ProbeCacheStorage].
 *
 * Lives in `data.integrity` so `media.probe` remains completely independent of
 * storage/serialization libraries (direction: `data -> probe`).
 */
class AtomicProbeCacheStorage(
    cacheFile: File,
) : ProbeCacheStorage {
    private val store = AtomicJsonStore(
        file = cacheFile,
        serializer = ProbeCacheDoc.serializer(),
        defaultFactory = { ProbeCacheDoc() },
        currentSchemaVersion = PROBE_VERSION,
    )

    override fun load(): Map<String, ProbeResult> {
        val doc = runCatching { store.load() }.getOrNull() ?: return emptyMap()
        val out = LinkedHashMap<String, ProbeResult>(doc.entries.size)
        for ((k, dto) in doc.entries) {
            val parsed = dto.toProbeResult() ?: continue
            out[k] = parsed
        }
        return out
    }

    override fun save(entries: Map<String, ProbeResult>) {
        val snapshot = LinkedHashMap<String, ProbeCacheEntryDto>(entries.size)
        for ((k, v) in entries) {
            snapshot[k] = v.toDto()
        }
        runCatching { store.updateAndFlush { ProbeCacheDoc(entries = snapshot) } }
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
}

/** Convenience factory creating a disk-backed [ProbeCache] using [AtomicProbeCacheStorage]. */
fun createDiskProbeCache(
    cacheFile: File,
    maxEntries: Int = ProbeCache.DEFAULT_MAX_ENTRIES,
): ProbeCache = ProbeCache(
    storage = AtomicProbeCacheStorage(cacheFile),
    maxEntries = maxEntries,
)
