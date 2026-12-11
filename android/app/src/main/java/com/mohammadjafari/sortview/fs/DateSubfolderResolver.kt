package com.mohammadjafari.sortview.fs

import com.mohammadjafari.sortview.core.model.DateSubfolderFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Resolves date candidates to a safe relative destination segment. */
internal object DateSubfolderResolver {
    private const val UNKNOWN_DATE = "unknown-date"
    private val yearFormat = DateTimeFormatter.ofPattern("uuuu", Locale.ROOT)
    private val yearMonthFormat = DateTimeFormatter.ofPattern("uuuu_MM", Locale.ROOT)
    private val yearSlashMonthFormat = DateTimeFormatter.ofPattern("uuuu/MM", Locale.ROOT)
    private val yearMonthDayFormat = DateTimeFormatter.ofPattern("uuuu_MM_dd", Locale.ROOT)

    /**
     * Uses the S35 precedence EXIF → media metadata → filename → lastModified.
     * OFF adds no segment; enabled layouts put missing/invalid dates in unknown-date.
     */
    fun resolve(candidates: FileDateCandidates, formatKey: String): String? =
        resolve(candidates, DateSubfolderFormat.fromStorageKey(formatKey))

    fun resolve(candidates: FileDateCandidates, layout: DateSubfolderFormat): String? {
        if (layout == DateSubfolderFormat.OFF) return null
        val date = candidates.exifDateTimeOriginal
            ?: candidates.mediaMetadataDate
            ?: candidates.filenameDate
            ?: candidates.lastModifiedDate
        return date?.let { formatDate(it, layout) } ?: UNKNOWN_DATE
    }

    private fun formatDate(date: LocalDate, layout: DateSubfolderFormat): String = when (layout) {
        DateSubfolderFormat.OFF -> ""
        DateSubfolderFormat.YYYY -> date.format(yearFormat)
        DateSubfolderFormat.YYYY_MM -> date.format(yearMonthFormat)
        DateSubfolderFormat.YYYY_SLASH_MM -> date.format(yearSlashMonthFormat)
        DateSubfolderFormat.YYYY_MM_DD -> date.format(yearMonthDayFormat)
    }
}
