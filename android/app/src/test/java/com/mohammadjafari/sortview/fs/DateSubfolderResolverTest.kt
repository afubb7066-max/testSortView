package com.mohammadjafari.sortview.fs

import com.mohammadjafari.sortview.core.model.DateSubfolderFormat
import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DateSubfolderResolverTest {
    private val date = LocalDate.of(2024, 3, 5)

    @Test
    fun formatsDateIntoEachSupportedLayout() {
        val candidates = candidates(exif = date)

        assertNull(DateSubfolderResolver.resolve(candidates, "OFF"))
        assertEquals("2024", DateSubfolderResolver.resolve(candidates, "YYYY"))
        assertEquals("2024_03", DateSubfolderResolver.resolve(candidates, "YYYY_MM"))
        assertEquals("2024/03", DateSubfolderResolver.resolve(candidates, "YYYY_SLASH_MM"))
        assertEquals("2024_03_05", DateSubfolderResolver.resolve(candidates, "YYYY_MM_DD"))
    }

    @Test
    fun choosesCandidatesInExifMetadataFilenameAndLastModifiedOrder() {
        val exif = LocalDate.of(2024, 1, 2)
        val metadata = LocalDate.of(2024, 2, 3)
        val filename = LocalDate.of(2024, 3, 4)
        val modified = LocalDate.of(2024, 4, 5)

        assertEquals("2024_01_02", DateSubfolderResolver.resolve(
            candidates(exif, metadata, filename, modified), DateSubfolderFormat.YYYY_MM_DD,
        ))
        assertEquals("2024_02_03", DateSubfolderResolver.resolve(
            candidates(metadata = metadata, filename = filename, modified = modified), DateSubfolderFormat.YYYY_MM_DD,
        ))
        assertEquals("2024_03_04", DateSubfolderResolver.resolve(
            candidates(filename = filename, modified = modified), DateSubfolderFormat.YYYY_MM_DD,
        ))
        assertEquals("2024_04_05", DateSubfolderResolver.resolve(
            candidates(modified = modified), DateSubfolderFormat.YYYY_MM_DD,
        ))
    }

    @Test
    fun destinationResolverUsesPerFileDateSegmentsAndSkipsReadsWhenOff() {
        var metadataReads = 0
        val resolver = DateSubfolderDestinationResolver {
            metadataReads++
            candidates(exif = date)
        }
        val source = File("source.jpg")
        val category = File("category")

        assertEquals(
            File(category, "2024/03").path,
            resolver.resolveDestinationPath(source.path, category.path, "YYYY_SLASH_MM"),
        )
        assertEquals(1, metadataReads)
        assertEquals(category.path, resolver.resolveDestinationPath(source.path, category.path, "OFF"))
        assertEquals("OFF must avoid EXIF/metadata reads", 1, metadataReads)
    }

    @Test
    fun enabledFormatUsesUnknownDateWhenNoCandidateIsValid() {
        val candidates = candidates()

        assertEquals("unknown-date", DateSubfolderResolver.resolve(candidates, "YYYY"))
        assertNull(DateSubfolderResolver.resolve(candidates, "not-a-format"))
    }

    @Test
    fun candidateDatesRemainIndependentAndLowerPriorityIsUsedWhenHigherSourceIsAbsent() {
        val candidates = FileDateCandidates(
            exifDateTimeOriginal = null,
            mediaMetadataDate = date,
            filenameDate = date.minusDays(1),
            lastModifiedDate = date.minusDays(2),
        )

        assertEquals("2024_03_05", DateSubfolderResolver.resolve(candidates, "YYYY_MM_DD"))
        assertEquals("2024_03_04", DateSubfolderResolver.resolve(
            candidates.copy(mediaMetadataDate = null), "YYYY_MM_DD",
        ))
    }

    private fun candidates(
        exif: LocalDate? = null,
        metadata: LocalDate? = null,
        filename: LocalDate? = null,
        modified: LocalDate? = null,
    ) = FileDateCandidates(exif, metadata, filename, modified)
}
