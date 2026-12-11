package com.mohammadjafari.sortview.fs

import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import com.mohammadjafari.sortview.media.MediaGroup
import java.io.File
import java.time.Clock
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.ResolverStyle
import java.util.Locale

/**
 * Keeps date candidates separate; the caller (S35) owns source precedence.
 */
internal data class FileDateCandidates(
    val exifDateTimeOriginal: LocalDate?,
    val mediaMetadataDate: LocalDate?,
    val filenameDate: LocalDate?,
    val lastModifiedDate: LocalDate?,
)

/** Blocking platform reads used by [DateExtractor.extract]; call it on an IO dispatcher. */
internal interface DateMetadataReader {
    fun exifDateTimeOriginal(file: File): String?
    fun mediaMetadataDate(file: File): String?
}

/** Parses independent file-date sources and applies one shared validity window. */
internal object DateExtractor {
    private val minimumDate = LocalDate.of(1990, 1, 1)
    private val fileNameDateToken = Regex("(?<!\\d)(\\d{8}|\\d{4}[-._]\\d{2}[-._]\\d{2})(?!\\d)")
    private val compactMetadataDate = Regex(
        """^(\d{8})T(\d{6})(?:\.(\d{1,9}))?(Z|[+-]\d{2}:?\d{2})?$""",
        RegexOption.IGNORE_CASE,
    )
    private val offsetWithoutColon = Regex("([+-]\\d{2})(\\d{2})$")
    private val compactExifDate = DateTimeFormatterBuilder()
        .appendPattern("uuuu:MM:dd")
        .toFormatter(Locale.ROOT)
        .withResolverStyle(ResolverStyle.STRICT)
    private val compactIsoDate = DateTimeFormatter.BASIC_ISO_DATE.withResolverStyle(ResolverStyle.STRICT)
    private val isoLocalDate = DateTimeFormatter.ISO_LOCAL_DATE
    private val exifDateTime = DateTimeFormatterBuilder()
        .appendPattern("uuuu:MM:dd HH:mm:ss")
        .toFormatter(Locale.ROOT)
        .withResolverStyle(ResolverStyle.STRICT)
    private val spacedDateTime = DateTimeFormatterBuilder()
        .appendPattern("uuuu-MM-dd HH:mm:ss")
        .optionalStart()
        .appendFraction(java.time.temporal.ChronoField.NANO_OF_SECOND, 0, 9, true)
        .optionalEnd()
        .toFormatter(Locale.ROOT)
        .withResolverStyle(ResolverStyle.STRICT)

    /** Reads the applicable platform metadata plus filename and filesystem timestamp. */
    fun extract(
        file: File,
        group: MediaGroup,
        clock: Clock = Clock.systemDefaultZone(),
        reader: DateMetadataReader = AndroidDateMetadataReader,
    ): FileDateCandidates {
        val exifValue = if (group == MediaGroup.IMAGE) {
            sourceOrNull { reader.exifDateTimeOriginal(file) }
        } else {
            null
        }
        val mediaValue = if (group == MediaGroup.VIDEO || group == MediaGroup.AUDIO) {
            sourceOrNull { reader.mediaMetadataDate(file) }
        } else {
            null
        }
        val modifiedMillis = sourceOrNull { file.lastModified() }
        return parseSources(file.name, exifValue, mediaValue, modifiedMillis, clock)
    }

    /** Pure entry point for callers that already have the raw source values. */
    fun parseSources(
        fileName: String,
        exifDateTimeOriginal: String? = null,
        mediaMetadataDate: String? = null,
        lastModifiedMillis: Long? = null,
        clock: Clock = Clock.systemDefaultZone(),
    ): FileDateCandidates = FileDateCandidates(
        exifDateTimeOriginal = fromExifDateTimeOriginal(exifDateTimeOriginal, clock),
        mediaMetadataDate = fromMediaMetadataDate(mediaMetadataDate, clock),
        filenameDate = fromFileName(fileName, clock),
        lastModifiedDate = fromLastModified(lastModifiedMillis, clock),
    )

    /** Parses IMG_YYYYMMDD, PXL_YYYYMMDD, WhatsApp IMG-YYYYMMDD-WA, and ISO date tokens. */
    fun fromFileName(fileName: String, clock: Clock = Clock.systemDefaultZone()): LocalDate? =
        fileNameDateToken.findAll(fileName).firstNotNullOfOrNull { match ->
            val token = match.groupValues[1]
            val parsed = if (token.length == 8) {
                parseOrNull { LocalDate.parse(token, compactIsoDate) }
            } else {
                parseOrNull { LocalDate.parse(token.replace('.', '-').replace('_', '-'), isoLocalDate) }
            }
            valid(parsed, clock)
        }

    /** EXIF DateTimeOriginal has no required timezone; its camera-local date is retained. */
    fun fromExifDateTimeOriginal(value: String?, clock: Clock = Clock.systemDefaultZone()): LocalDate? {
        val text = value?.trim()?.takeIf { it.length >= 10 } ?: return null
        val date = parseOrNull { LocalDate.parse(text.take(10), compactExifDate) }
            ?: parseOrNull { LocalDateTime.parse(text.take(19), exifDateTime).toLocalDate() }
        return valid(date, clock)
    }

    /** Parses METADATA_KEY_DATE, converting offset timestamps into the clock's local zone. */
    fun fromMediaMetadataDate(value: String?, clock: Clock = Clock.systemDefaultZone()): LocalDate? {
        val text = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val date = parseOffsetDate(text, clock.zone)
            ?: parseCompactMetadataDate(text, clock.zone)
            ?: parseOrNull { LocalDateTime.parse(text, DateTimeFormatter.ISO_LOCAL_DATE_TIME).toLocalDate() }
            ?: parseOrNull { LocalDateTime.parse(text, spacedDateTime).toLocalDate() }
            ?: parseOrNull { LocalDate.parse(text, isoLocalDate) }
            ?: parseOrNull { LocalDate.parse(text, compactIsoDate) }
        return valid(date, clock)
    }

    /** Converts filesystem milliseconds into the local calendar date. */
    fun fromLastModified(lastModifiedMillis: Long?, clock: Clock = Clock.systemDefaultZone()): LocalDate? {
        if (lastModifiedMillis == null || lastModifiedMillis <= 0L) return null
        val date = parseOrNull { Instant.ofEpochMilli(lastModifiedMillis).atZone(clock.zone).toLocalDate() }
        return valid(date, clock)
    }

    private fun parseOffsetDate(value: String, zone: ZoneId): LocalDate? {
        val normalized = normalizeOffset(value)
        val zoned = parseOrNull { ZonedDateTime.parse(normalized, DateTimeFormatter.ISO_DATE_TIME) }
            ?.withZoneSameInstant(zone)
            ?.toLocalDate()
        val offset = parseOrNull { OffsetDateTime.parse(normalized, DateTimeFormatter.ISO_DATE_TIME) }
            ?.atZoneSameInstant(zone)
            ?.toLocalDate()
        val instant = parseOrNull { Instant.parse(normalized).atZone(zone).toLocalDate() }
        return zoned ?: offset ?: instant
    }

    private fun parseCompactMetadataDate(value: String, zone: ZoneId): LocalDate? {
        val match = compactMetadataDate.matchEntire(value) ?: return null
        val date = parseOrNull { LocalDate.parse(match.groupValues[1], compactIsoDate) } ?: return null
        val timeText = match.groupValues[2]
        val fraction = match.groupValues[3].takeIf { it.isNotEmpty() }
        val nanos = fraction?.take(9)?.padEnd(9, '0')?.toIntOrNull() ?: 0
        val time = parseOrNull {
            LocalTime.of(
                timeText.substring(0, 2).toInt(),
                timeText.substring(2, 4).toInt(),
                timeText.substring(4, 6).toInt(),
                nanos,
            )
        } ?: return null
        val localDateTime = LocalDateTime.of(date, time)
        val rawOffset = match.groupValues[4]
        if (rawOffset.isEmpty()) return localDateTime.toLocalDate()
        val offsetText = when {
            rawOffset.equals("Z", ignoreCase = true) -> "Z"
            rawOffset.length == 5 -> rawOffset.substring(0, 3) + ":" + rawOffset.substring(3)
            else -> rawOffset
        }
        val offset = parseOrNull { ZoneOffset.of(offsetText) } ?: return null
        return localDateTime.toInstant(offset).atZone(zone).toLocalDate()
    }

    /** Android/QuickTime metadata sometimes emits a numeric offset without a colon. */
    private fun normalizeOffset(value: String): String {
        val match = offsetWithoutColon.find(value) ?: return value
        return value.replaceRange(match.range, "${match.groupValues[1]}:${match.groupValues[2]}")
    }

    private fun valid(date: LocalDate?, clock: Clock): LocalDate? {
        if (date == null || date.isBefore(minimumDate)) return null
        return date.takeUnless { it.isAfter(LocalDate.now(clock).plusDays(1)) }
    }

    private inline fun <T> parseOrNull(block: () -> T): T? = try {
        block()
    } catch (_: DateTimeException) {
        null
    }

    private inline fun <T> sourceOrNull(block: () -> T): T? = try {
        block()
    } catch (_: Exception) {
        null
    }
}

private object AndroidDateMetadataReader : DateMetadataReader {
    override fun exifDateTimeOriginal(file: File): String? = try {
        ExifInterface(file.absolutePath).getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
    } catch (_: Exception) {
        null
    }

    override fun mediaMetadataDate(file: File): String? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)
        } catch (_: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
                // A failed metadata read must not mask filename/mtime candidates.
            }
        }
    }
}
