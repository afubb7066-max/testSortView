package com.mohammadjafari.sortview.ui.feed

import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.media.probe.IntegrityStatus
import com.mohammadjafari.sortview.media.probe.InMemoryProbeCacheStorage
import com.mohammadjafari.sortview.media.probe.ProbeCache
import com.mohammadjafari.sortview.media.probe.ProbeDepth
import com.mohammadjafari.sortview.media.probe.ProbeReason
import com.mohammadjafari.sortview.media.probe.ProbeResult
import com.mohammadjafari.sortview.scan.FileMeta
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedQualityFilterTest {
    private val zone = ZoneOffset.UTC

    @Test
    fun sizeAndModifiedDateUseFileMetadataWithoutWaitingForProbe() {
        val included = file("large-in-range.jpg")
        val tooSmall = file("small-in-range.jpg")
        val outsideDate = file("large-out-of-range.jpg")
        val missingMetadata = file("missing-metadata.jpg")
        val files = listOf(included, tooSmall, outsideDate, missingMetadata)
        val metadata = mapOf(
            included.path to meta(included.path, 2_000, date("2024-03-10")),
            tooSmall.path to meta(tooSmall.path, 100, date("2024-03-10")),
            outsideDate.path to meta(outsideDate.path, 2_000, date("2024-03-20")),
        )

        val result = FeedQualityFilter.apply(
            files = files,
            spec = FeedQualityFilterSpec(
                minimumSizeBytesExclusive = 1_000,
                fromDateInclusive = LocalDate.parse("2024-03-01"),
                throughDateInclusive = LocalDate.parse("2024-03-15"),
            ),
            fileMetadata = metadata,
            zone = zone,
        )

        assertEquals(listOf(included), result.files)
        assertEquals(0, result.pendingProbeCount)
        assertEquals(3, result.excludedCount)
    }

    @Test
    fun sizeThresholdsAreStrictAndDateRangeEndpointsAreInclusive() {
        val lowerBoundary = file("lower-boundary.jpg")
        val inRange = file("in-range.jpg")
        val upperBoundary = file("upper-boundary.jpg")
        val files = listOf(lowerBoundary, inRange, upperBoundary)
        val metadata = mapOf(
            lowerBoundary.path to meta(lowerBoundary.path, 100, date("2024-03-01")),
            inRange.path to meta(inRange.path, 500, date("2024-03-15")),
            upperBoundary.path to meta(upperBoundary.path, 1_000, date("2024-03-15")),
        )

        val result = FeedQualityFilter.apply(
            files,
            FeedQualityFilterSpec(
                minimumSizeBytesExclusive = 100,
                maximumSizeBytesExclusive = 1_000,
                fromDateInclusive = LocalDate.parse("2024-03-01"),
                throughDateInclusive = LocalDate.parse("2024-03-15"),
            ),
            fileMetadata = metadata,
            zone = zone,
        )

        assertEquals(listOf(inRange), result.files)
    }

    @Test
    fun dateSourceExplicitlySelectsModifiedOrMediaRecordedDate() {
        val file = file("capture.jpg")
        val metadata = mapOf(file.path to meta(file.path, 500, date("2025-02-10")))
        val mediaDate = mapOf(file.path to LocalDate.parse("2024-05-02"))
        val range = FeedQualityFilterSpec(
            fromDateInclusive = LocalDate.parse("2024-05-01"),
            throughDateInclusive = LocalDate.parse("2024-05-03"),
        )

        val recordedDate = FeedQualityFilter.apply(
            listOf(file),
            range.copy(dateSource = FeedQualityDateSource.MEDIA_RECORDED),
            fileMetadata = metadata,
            mediaRecordedDates = mediaDate,
            zone = zone,
        )
        val modifiedDate = FeedQualityFilter.apply(
            listOf(file),
            range.copy(dateSource = FeedQualityDateSource.FILE_MODIFIED),
            fileMetadata = metadata,
            mediaRecordedDates = mediaDate,
            zone = zone,
        )
        val missingRecordedDate = FeedQualityFilter.apply(
            listOf(file),
            range.copy(dateSource = FeedQualityDateSource.MEDIA_RECORDED),
            fileMetadata = metadata,
            zone = zone,
        )

        assertEquals(listOf(file), recordedDate.files)
        assertTrue(modifiedDate.files.isEmpty())
        assertTrue(missingRecordedDate.files.isEmpty())
    }

    @Test
    fun resolutionAndVideoDurationComeFromTheMatchingProbeCacheEntry() = kotlinx.coroutines.runBlocking {
        val video = file("portrait.mp4", MediaGroup.VIDEO)
        val metadata = meta(video.path, 10_000, date("2024-01-01"))
        val cache = ProbeCache(InMemoryProbeCacheStorage())
        val depth = ProbeDepth.QUICK
        val key = cache.keyFor("volume-1", metadata.canonicalPath, metadata.sizeBytes, metadata.lastModifiedMillis, depth)
        cache.put(
            key,
            ProbeResult(
                kind = MediaGroup.VIDEO,
                status = IntegrityStatus.OK,
                reason = ProbeReason.OK,
                width = 1_080,
                height = 1_920,
                durationMs = 120_000,
            ),
        )

        val snapshots = FeedQualityFilter.readProbeSnapshots(
            files = listOf(video),
            fileMetadata = mapOf(video.path to metadata),
            volumeId = "volume-1",
            depth = depth,
            lookup = cacheLookup(cache),
            completedPaths = setOf(video.path),
        )
        val result = FeedQualityFilter.apply(
            files = listOf(video),
            spec = FeedQualityFilterSpec(
                minimumLongEdgePixelsInclusive = 1_920,
                minimumShortEdgePixelsInclusive = 1_080,
                minimumVideoDurationMsExclusive = 30_000,
                maximumVideoDurationMsExclusive = 300_000,
            ),
            fileMetadata = mapOf(video.path to metadata),
            probeSnapshots = snapshots,
            zone = zone,
        )

        assertEquals(listOf(video), result.files)
        assertEquals(0, result.pendingProbeCount)
    }

    @Test
    fun completedZeroVideoDurationDoesNotPassADurationFilter() {
        val video = file("zero-duration.mp4", MediaGroup.VIDEO)
        val result = FeedQualityFilter.apply(
            files = listOf(video),
            spec = FeedQualityFilterSpec(maximumVideoDurationMsExclusive = 30_000),
            probeSnapshots = mapOf(
                video.path to FeedQualityProbeSnapshot.Completed(
                    ProbeResult(MediaGroup.VIDEO, IntegrityStatus.SUSPECT, durationMs = 0),
                ),
            ),
        )

        assertTrue(result.files.isEmpty())
        assertEquals(0, result.pendingProbeCount)
    }

    @Test
    fun pendingProbesStayVisibleUntilCompletionThenUnknownDimensionsFailClosed() = kotlinx.coroutines.runBlocking {
        val pending = file("pending.mp4", MediaGroup.VIDEO)
        val completedWithoutDimensions = file("unknown.jpg")
        val metadata = mapOf(
            pending.path to meta(pending.path, 2_000, date("2024-01-01")),
            completedWithoutDimensions.path to meta(completedWithoutDimensions.path, 2_000, date("2024-01-01")),
        )
        val cache = ProbeCache(InMemoryProbeCacheStorage())
        val snapshots = FeedQualityFilter.readProbeSnapshots(
            files = listOf(pending, completedWithoutDimensions),
            fileMetadata = metadata,
            volumeId = "volume-1",
            depth = ProbeDepth.QUICK,
            lookup = cacheLookup(cache),
            completedPaths = setOf(completedWithoutDimensions.path),
        )
        val spec = FeedQualityFilterSpec(minimumLongEdgePixelsInclusive = 1_280)

        val duringProbe = FeedQualityFilter.apply(listOf(pending, completedWithoutDimensions), spec, metadata, probeSnapshots = snapshots)
        val afterProbe = FeedQualityFilter.apply(
            listOf(pending, completedWithoutDimensions),
            spec,
            metadata,
            probeSnapshots = snapshots + (pending.path to FeedQualityProbeSnapshot.Completed(
                ProbeResult(MediaGroup.VIDEO, IntegrityStatus.SUSPECT, width = null, height = null),
            )),
        )

        assertEquals(listOf(pending), duringProbe.files)
        assertEquals(1, duringProbe.pendingProbeCount)
        assertTrue(afterProbe.files.isEmpty())
        assertEquals(0, afterProbe.pendingProbeCount)
    }

    private fun cacheLookup(cache: ProbeCache) = FeedQualityProbeLookup { volumeId, metadata, depth ->
        val key = cache.keyFor(
            volumeId = volumeId,
            canonicalPath = metadata.canonicalPath,
            size = metadata.sizeBytes,
            mtime = metadata.lastModifiedMillis,
            depth = depth,
        )
        cache.get(key)
    }

    private fun file(name: String, group: MediaGroup = MediaGroup.IMAGE) = SortFile("/media/$name", name, group)

    private fun meta(path: String, size: Long, modified: Long) =
        FileMeta(canonicalPath = path, sizeBytes = size, lastModifiedMillis = modified)

    private fun date(value: String): Long =
        Instant.parse("${value}T00:00:00Z").toEpochMilli()
}
