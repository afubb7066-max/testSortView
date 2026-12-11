package com.mohammadjafari.sortview.fs

import com.mohammadjafari.sortview.media.MediaGroup
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DateExtractorTest {
    private val zone = ZoneId.of("America/Los_Angeles")
    private val clock = Clock.fixed(Instant.parse("2024-01-10T20:00:00Z"), zone)

    @Test
    fun parsesCameraAndMessagingFilenameDates() {
        assertEquals(LocalDate.of(2024, 1, 8), DateExtractor.fromFileName("IMG_20240108_120000.jpg", clock))
        assertEquals(LocalDate.of(2024, 1, 9), DateExtractor.fromFileName("PXL_20240109_120000000.jpg", clock))
        assertEquals(LocalDate.of(2024, 1, 10), DateExtractor.fromFileName("IMG-20240110-WA0001.jpg", clock))
        assertEquals(LocalDate.of(2024, 1, 9), DateExtractor.fromFileName("WhatsApp Image 2024-01-09 at 12.30.00.jpeg", clock))
        assertNull(DateExtractor.fromFileName("IMG_20240230_120000.jpg", clock))
    }

    @Test
    fun rejectsDatesBefore1990AndLaterThanTomorrow() {
        assertNull(DateExtractor.fromFileName("IMG_19891231.jpg", clock))
        assertEquals(LocalDate.of(1990, 1, 1), DateExtractor.fromFileName("IMG_19900101.jpg", clock))
        assertEquals(LocalDate.of(2024, 1, 11), DateExtractor.fromFileName("IMG_20240111.jpg", clock))
        assertNull(DateExtractor.fromFileName("IMG_20240112.jpg", clock))
        assertNull(DateExtractor.fromExifDateTimeOriginal("1989:12:31 23:59:59", clock))
    }

    @Test
    fun parsesExifDateTimeOriginalAsCameraLocalDate() {
        assertEquals(
            LocalDate.of(2024, 1, 9),
            DateExtractor.fromExifDateTimeOriginal("2024:01:09 23:45:10", clock),
        )
        assertNull(DateExtractor.fromExifDateTimeOriginal("not an EXIF date", clock))
    }

    @Test
    fun convertsMetadataTimestampsIntoTheConfiguredLocalTimezone() {
        assertEquals(
            LocalDate.of(2024, 1, 10),
            DateExtractor.fromMediaMetadataDate("20240111T003000.000Z", clock),
        )
        assertEquals(
            LocalDate.of(2024, 1, 10),
            DateExtractor.fromMediaMetadataDate("2024-01-11T00:30:00.000+0000", clock),
        )
        assertNull(DateExtractor.fromMediaMetadataDate("20240112T080000.000Z", clock))
        assertNull(DateExtractor.fromMediaMetadataDate("invalid", clock))
    }

    @Test
    fun convertsLastModifiedFromEpochMillisIntoLocalDate() {
        val beforeMidnight = Instant.parse("2024-01-11T07:30:00Z").toEpochMilli()
        val afterTomorrow = Instant.parse("2024-01-12T08:00:00Z").toEpochMilli()
        assertEquals(LocalDate.of(2024, 1, 10), DateExtractor.fromLastModified(beforeMidnight, clock))
        assertNull(DateExtractor.fromLastModified(afterTomorrow, clock))
        assertNull(DateExtractor.fromLastModified(0L, clock))
        assertNull(DateExtractor.fromLastModified(null, clock))
    }

    @Test
    fun keepsRawSourcesSeparateAndReadsOnlyMetadataForMatchingMediaGroup() {
        val file = File.createTempFile("IMG_20240109_", ".jpg")
        try {
            assertTrue(file.setLastModified(Instant.parse("2024-01-07T12:00:00Z").toEpochMilli()))
            val reader = FakeDateMetadataReader(
                exif = "2024:01:08 12:00:00",
                media = "2024-01-10T12:00:00Z",
            )
            val candidates = DateExtractor.extract(file, MediaGroup.IMAGE, clock, reader)
            assertEquals(LocalDate.of(2024, 1, 8), candidates.exifDateTimeOriginal)
            assertEquals(LocalDate.of(2024, 1, 9), candidates.filenameDate)
            assertEquals(LocalDate.of(2024, 1, 7), candidates.lastModifiedDate)
            assertNull(candidates.mediaMetadataDate)
            assertEquals(1, reader.exifCalls)
            assertEquals(0, reader.mediaCalls)
        } finally {
            file.delete()
        }
    }

    @Test
    fun readsMetadataDateForVideoWithoutTryingExif() {
        val file = File.createTempFile("VID-20240109-WA", ".mp4")
        try {
            val reader = FakeDateMetadataReader(media = "20240110T003000.000Z")
            val candidates = DateExtractor.extract(file, MediaGroup.VIDEO, clock, reader)
            assertEquals(LocalDate.of(2024, 1, 9), candidates.mediaMetadataDate)
            assertEquals(0, reader.exifCalls)
            assertEquals(1, reader.mediaCalls)
        } finally {
            file.delete()
        }
    }

    private class FakeDateMetadataReader(
        private val exif: String? = null,
        private val media: String? = null,
    ) : DateMetadataReader {
        var exifCalls = 0
        var mediaCalls = 0

        override fun exifDateTimeOriginal(file: File): String? {
            exifCalls++
            return exif
        }

        override fun mediaMetadataDate(file: File): String? {
            mediaCalls++
            return media
        }
    }
}
