package com.mohammadjafari.sortview.ui.feed

import java.time.LocalDate

internal enum class FeedSizePreset(val storageKey: String) {
    UNDER_100_KB("under100kb"),
    UNDER_1_MB("under1mb"),
    OVER_10_MB("over10mb"),
    OVER_50_MB("over50mb"),
    OVER_200_MB("over200mb");

    companion object {
        fun fromStorageKey(value: String?): FeedSizePreset? =
            entries.firstOrNull { it.storageKey == value }
    }
}

internal enum class FeedResolutionPreset(
    val storageKey: String,
    val longEdge: Int,
    val shortEdge: Int,
) {
    HD_720("720p", 1_280, 720),
    FULL_HD_1080("1080p", 1_920, 1_080),
    UHD_4K("4k", 3_840, 2_160);

    companion object {
        fun fromStorageKey(value: String?): FeedResolutionPreset? =
            entries.firstOrNull { it.storageKey == value }
    }
}

internal enum class FeedDurationPreset(val storageKey: String) {
    UNDER_5_SECONDS("under5s"),
    UNDER_30_SECONDS("under30s"),
    OVER_5_MINUTES("over5m");

    companion object {
        fun fromStorageKey(value: String?): FeedDurationPreset? =
            entries.firstOrNull { it.storageKey == value }
    }
}

/** A compact, per-folder selection for the S37 filter engine. */
internal data class FeedQualityFilterSelection(
    val size: FeedSizePreset? = null,
    val resolution: FeedResolutionPreset? = null,
    val duration: FeedDurationPreset? = null,
    val fromDate: LocalDate? = null,
    val throughDate: LocalDate? = null,
    val dateSource: FeedQualityDateSource = FeedQualityDateSource.FILE_MODIFIED,
) {
    val isActive: Boolean get() = size != null || resolution != null || duration != null ||
        fromDate != null || throughDate != null

    val activeGroupCount: Int get() = listOf(
        size != null,
        resolution != null,
        duration != null,
        fromDate != null || throughDate != null,
    ).count { it }

    val needsProbeData: Boolean get() = resolution != null || duration != null

    fun toSpec(): FeedQualityFilterSpec {
        val sizeBounds = when (size) {
            FeedSizePreset.UNDER_100_KB -> null to 100L * KIBIBYTE
            FeedSizePreset.UNDER_1_MB -> null to 1L * MEBIBYTE
            FeedSizePreset.OVER_10_MB -> 10L * MEBIBYTE to null
            FeedSizePreset.OVER_50_MB -> 50L * MEBIBYTE to null
            FeedSizePreset.OVER_200_MB -> 200L * MEBIBYTE to null
            null -> null to null
        }
        val resolutionBounds = resolution?.let { it.longEdge to it.shortEdge }
        val durationBounds = when (duration) {
            FeedDurationPreset.UNDER_5_SECONDS -> null to 5_000L
            FeedDurationPreset.UNDER_30_SECONDS -> null to 30_000L
            FeedDurationPreset.OVER_5_MINUTES -> 300_000L to null
            null -> null to null
        }
        return FeedQualityFilterSpec(
            minimumSizeBytesExclusive = sizeBounds.first,
            maximumSizeBytesExclusive = sizeBounds.second,
            minimumLongEdgePixelsInclusive = resolutionBounds?.first,
            minimumShortEdgePixelsInclusive = resolutionBounds?.second,
            minimumVideoDurationMsExclusive = durationBounds.first,
            maximumVideoDurationMsExclusive = durationBounds.second,
            fromDateInclusive = fromDate,
            throughDateInclusive = throughDate,
            dateSource = dateSource,
        )
    }

    companion object {
        private const val KIBIBYTE = 1_024L
        private const val MEBIBYTE = 1_024L * KIBIBYTE
    }
}

/** Versioned codec for [FolderSession.activeFilter]; unknown or malformed fields fail open. */
internal object FeedQualityFilterSelectionCodec {
    private const val VERSION = "q1"

    fun encode(selection: FeedQualityFilterSelection): String {
        if (!selection.isActive) return ""
        return buildList {
            add(VERSION)
            selection.size?.let { add("s=${it.storageKey}") }
            selection.resolution?.let { add("r=${it.storageKey}") }
            selection.duration?.let { add("d=${it.storageKey}") }
            selection.fromDate?.let { add("f=$it") }
            selection.throughDate?.let { add("t=$it") }
            if (selection.fromDate != null || selection.throughDate != null) {
                add("b=${selection.dateSource.name.lowercase(java.util.Locale.ROOT)}")
            }
        }.joinToString(";")
    }

    fun decode(value: String?): FeedQualityFilterSelection {
        val parts = value?.split(';')?.takeIf { it.firstOrNull() == VERSION } ?: return FeedQualityFilterSelection()
        val fields = parts.drop(1).mapNotNull { token ->
            val separator = token.indexOf('=')
            if (separator <= 0) null else token.substring(0, separator) to token.substring(separator + 1)
        }.toMap()
        val fromDate = parseDate(fields["f"])
        val throughDate = parseDate(fields["t"])
        val validRange = fromDate == null || throughDate == null || !fromDate.isAfter(throughDate)
        return FeedQualityFilterSelection(
            size = FeedSizePreset.fromStorageKey(fields["s"]),
            resolution = FeedResolutionPreset.fromStorageKey(fields["r"]),
            duration = FeedDurationPreset.fromStorageKey(fields["d"]),
            fromDate = fromDate.takeIf { validRange },
            throughDate = throughDate.takeIf { validRange },
            dateSource = if (fields["b"] == FeedQualityDateSource.MEDIA_RECORDED.name.lowercase(java.util.Locale.ROOT)) {
                FeedQualityDateSource.MEDIA_RECORDED
            } else {
                FeedQualityDateSource.FILE_MODIFIED
            },
        )
    }

    private fun parseDate(value: String?): LocalDate? =
        value?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
}
