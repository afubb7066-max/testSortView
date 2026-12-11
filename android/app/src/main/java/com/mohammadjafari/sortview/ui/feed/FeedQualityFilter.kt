package com.mohammadjafari.sortview.ui.feed

import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.media.probe.ProbeCache
import com.mohammadjafari.sortview.media.probe.ProbeDepth
import com.mohammadjafari.sortview.media.probe.ProbeResult
import com.mohammadjafari.sortview.scan.FileMeta
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

enum class FeedQualityDateSource {
    FILE_MODIFIED,
    /** EXIF/media recording date only; the filename and mtime are not fallbacks. */
    MEDIA_RECORDED,
}

/** Immutable criteria consumed by the feed-quality filter; all constraints combine with AND. */
data class FeedQualityFilterSpec(
    val minimumSizeBytesExclusive: Long? = null,
    val maximumSizeBytesExclusive: Long? = null,
    val minimumLongEdgePixelsInclusive: Int? = null,
    val minimumShortEdgePixelsInclusive: Int? = null,
    val minimumVideoDurationMsExclusive: Long? = null,
    val maximumVideoDurationMsExclusive: Long? = null,
    val fromDateInclusive: LocalDate? = null,
    val throughDateInclusive: LocalDate? = null,
    val dateSource: FeedQualityDateSource = FeedQualityDateSource.FILE_MODIFIED,
) {
    init {
        require(minimumSizeBytesExclusive == null || minimumSizeBytesExclusive >= 0L)
        require(maximumSizeBytesExclusive == null || maximumSizeBytesExclusive >= 0L)
        require(minimumSizeBytesExclusive == null || maximumSizeBytesExclusive == null ||
            minimumSizeBytesExclusive < maximumSizeBytesExclusive)
        require(minimumLongEdgePixelsInclusive == null || minimumLongEdgePixelsInclusive > 0)
        require(minimumShortEdgePixelsInclusive == null || minimumShortEdgePixelsInclusive > 0)
        require(minimumVideoDurationMsExclusive == null || minimumVideoDurationMsExclusive >= 0L)
        require(maximumVideoDurationMsExclusive == null || maximumVideoDurationMsExclusive >= 0L)
        require(minimumVideoDurationMsExclusive == null || maximumVideoDurationMsExclusive == null ||
            minimumVideoDurationMsExclusive < maximumVideoDurationMsExclusive)
        require(fromDateInclusive == null || throughDateInclusive == null ||
            !fromDateInclusive.isAfter(throughDateInclusive))
    }

    val hasDateRange: Boolean get() = fromDateInclusive != null || throughDateInclusive != null
    val needsProbeData: Boolean get() = minimumLongEdgePixelsInclusive != null ||
        minimumShortEdgePixelsInclusive != null || minimumVideoDurationMsExclusive != null ||
        maximumVideoDurationMsExclusive != null
    val isActive: Boolean get() = minimumSizeBytesExclusive != null || maximumSizeBytesExclusive != null ||
        needsProbeData || hasDateRange
}

/** Cache miss while scanning is provisional; Completed(null) means no usable cached result remains. */
sealed interface FeedQualityProbeSnapshot {
    data object Pending : FeedQualityProbeSnapshot
    data class Completed(val result: ProbeResult?) : FeedQualityProbeSnapshot
}

data class FeedQualityFilterResult(
    val files: List<SortFile>,
    /** Probe-dependent candidates retained temporarily while their probe result is still pending. */
    val pendingProbeCount: Int,
    val excludedCount: Int,
)

/**
 * Pure filtering over scan metadata and ProbeCache snapshots; performs no file or metadata reads.
 * Missing required file metadata or a completed probe value fails closed; an in-flight probe remains
 * provisionally visible and increments [FeedQualityFilterResult.pendingProbeCount].
 */
internal object FeedQualityFilter {
    fun apply(
        files: List<SortFile>,
        spec: FeedQualityFilterSpec,
        fileMetadata: Map<String, FileMeta> = emptyMap(),
        mediaRecordedDates: Map<String, LocalDate> = emptyMap(),
        probeSnapshots: Map<String, FeedQualityProbeSnapshot> = emptyMap(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): FeedQualityFilterResult {
        if (!spec.isActive) return FeedQualityFilterResult(files.toList(), 0, 0)

        var pendingProbeCount = 0
        val included = files.filter { file ->
            val metadata = fileMetadata[file.path]
            if (!matchesFileCriteria(file.path, spec, metadata, mediaRecordedDates, zone)) return@filter false
            if (!spec.needsProbeData) return@filter true

            when (val snapshot = probeSnapshots[file.path] ?: FeedQualityProbeSnapshot.Pending) {
                FeedQualityProbeSnapshot.Pending -> {
                    pendingProbeCount++
                    true
                }
                is FeedQualityProbeSnapshot.Completed -> matchesProbeCriteria(snapshot.result, spec)
            }
        }
        return FeedQualityFilterResult(included, pendingProbeCount, files.size - included.size)
    }

    /** Resolve exact-depth cache entries on IO; callers mark finished misses in [completedPaths]. */
    suspend fun readProbeSnapshots(
        files: List<SortFile>,
        fileMetadata: Map<String, FileMeta>,
        volumeId: String,
        cache: ProbeCache,
        depth: ProbeDepth,
        completedPaths: Set<String> = emptySet(),
    ): Map<String, FeedQualityProbeSnapshot> = withContext(Dispatchers.IO) {
        require(volumeId.isNotBlank()) { "volumeId must not be blank" }
        val context = currentCoroutineContext()
        buildMap(files.size) {
            files.forEach { file ->
                context.ensureActive()
                val metadata = fileMetadata[file.path]
                val result = metadata?.let { meta ->
                    val key = cache.keyFor(
                        volumeId = volumeId,
                        canonicalPath = meta.canonicalPath,
                        size = meta.sizeBytes,
                        mtime = meta.lastModifiedMillis,
                        depth = depth,
                    )
                    cache.get(key)
                }
                put(
                    file.path,
                    when {
                        result != null -> FeedQualityProbeSnapshot.Completed(result)
                        file.path in completedPaths -> FeedQualityProbeSnapshot.Completed(null)
                        else -> FeedQualityProbeSnapshot.Pending
                    },
                )
            }
        }
    }

    private fun matchesFileCriteria(
        path: String,
        spec: FeedQualityFilterSpec,
        metadata: FileMeta?,
        mediaRecordedDates: Map<String, LocalDate>,
        zone: ZoneId,
    ): Boolean {
        val needsSize = spec.minimumSizeBytesExclusive != null || spec.maximumSizeBytesExclusive != null
        val needsModifiedDate = spec.hasDateRange && spec.dateSource == FeedQualityDateSource.FILE_MODIFIED
        if ((needsSize || needsModifiedDate) && metadata == null) return false

        if (metadata != null) {
            if (spec.minimumSizeBytesExclusive?.let { metadata.sizeBytes <= it } == true) return false
            if (spec.maximumSizeBytesExclusive?.let { metadata.sizeBytes >= it } == true) return false
            if (needsModifiedDate) {
                val modifiedDate = runCatching {
                    Instant.ofEpochMilli(metadata.lastModifiedMillis).atZone(zone).toLocalDate()
                }.getOrNull() ?: return false
                if (!modifiedDate.inRange(spec)) return false
            }
        }

        if (spec.hasDateRange && spec.dateSource == FeedQualityDateSource.MEDIA_RECORDED) {
            val recordedDate = mediaRecordedDates[path] ?: return false
            if (!recordedDate.inRange(spec)) return false
        }
        return true
    }

    private fun matchesProbeCriteria(result: ProbeResult?, spec: FeedQualityFilterSpec): Boolean {
        result ?: return false
        val needsResolution = spec.minimumLongEdgePixelsInclusive != null ||
            spec.minimumShortEdgePixelsInclusive != null
        if (needsResolution) {
            val width = result.width?.takeIf { it > 0 } ?: return false
            val height = result.height?.takeIf { it > 0 } ?: return false
            val longEdge = maxOf(width, height)
            val shortEdge = minOf(width, height)
            if (spec.minimumLongEdgePixelsInclusive?.let { longEdge < it } == true) return false
            if (spec.minimumShortEdgePixelsInclusive?.let { shortEdge < it } == true) return false
        }

        val needsDuration = spec.minimumVideoDurationMsExclusive != null ||
            spec.maximumVideoDurationMsExclusive != null
        if (needsDuration) {
            if (result.kind != MediaGroup.VIDEO) return false
            val duration = result.durationMs?.takeIf { it > 0L } ?: return false
            if (spec.minimumVideoDurationMsExclusive?.let { duration <= it } == true) return false
            if (spec.maximumVideoDurationMsExclusive?.let { duration >= it } == true) return false
        }
        return true
    }

    private fun LocalDate.inRange(spec: FeedQualityFilterSpec): Boolean =
        (spec.fromDateInclusive == null || !isBefore(spec.fromDateInclusive)) &&
            (spec.throughDateInclusive == null || !isAfter(spec.throughDateInclusive))
}
