package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.core.model.Category
import com.mohammadjafari.sortview.core.model.formatMediaDurationMs
import com.mohammadjafari.sortview.core.model.resolveQuickCategories
import com.mohammadjafari.sortview.core.model.sortFeedCategories
import com.mohammadjafari.sortview.core.model.swipeProgress
import com.mohammadjafari.sortview.core.model.swipeStickerText
import com.mohammadjafari.sortview.core.model.toggleFeedTypeFilter
import com.mohammadjafari.sortview.core.model.typeAllowed
import com.mohammadjafari.sortview.core.model.typeBucket
import com.mohammadjafari.sortview.media.MediaGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM tests for feed type filtering, category sorting, quick-dock
 * resolution, swipe progress/sticker math, and duration formatting.
 */
class FeedLogicTest {

    @Test
    fun mediaGroupsKeepTheirOwnBucket() {
        assertEquals("IMAGE", typeBucket(MediaGroup.IMAGE))
        assertEquals("VIDEO", typeBucket(MediaGroup.VIDEO))
        assertEquals("AUDIO", typeBucket(MediaGroup.AUDIO))
    }

    @Test
    fun everyNonMediaGroupMapsToOther() {
        assertEquals("OTHER", typeBucket(MediaGroup.DOC))
        assertEquals("OTHER", typeBucket(MediaGroup.ARCHIVE))
        assertEquals("OTHER", typeBucket(MediaGroup.CODE))
        assertEquals("OTHER", typeBucket(MediaGroup.SUB))
        assertEquals("OTHER", typeBucket(MediaGroup.EXE))
        assertEquals("OTHER", typeBucket(MediaGroup.OTHER))
    }

    @Test
    fun emptyFilterMeansEverythingPasses() {
        MediaGroup.entries.forEach { group ->
            assertTrue(typeAllowed(group, emptyList()))
        }
    }

    @Test
    fun untickingAudioKeepsPdfsAndArchivesVisibleWhenOtherIsTicked() {
        val filter = listOf("IMAGE", "VIDEO", "OTHER")
        assertTrue(typeAllowed(MediaGroup.DOC, filter))
        assertTrue(typeAllowed(MediaGroup.ARCHIVE, filter))
        assertTrue(typeAllowed(MediaGroup.CODE, filter))
        assertTrue(typeAllowed(MediaGroup.SUB, filter))
        assertTrue(typeAllowed(MediaGroup.EXE, filter))
        assertTrue(typeAllowed(MediaGroup.OTHER, filter))
        assertTrue(typeAllowed(MediaGroup.IMAGE, filter))
        assertTrue(typeAllowed(MediaGroup.VIDEO, filter))
        assertFalse(typeAllowed(MediaGroup.AUDIO, filter))
    }

    @Test
    fun onlyOtherTickedHidesMediaButKeepsDocuments() {
        val filter = listOf("OTHER")
        assertFalse(typeAllowed(MediaGroup.IMAGE, filter))
        assertFalse(typeAllowed(MediaGroup.VIDEO, filter))
        assertFalse(typeAllowed(MediaGroup.AUDIO, filter))
        assertTrue(typeAllowed(MediaGroup.DOC, filter))
        assertTrue(typeAllowed(MediaGroup.ARCHIVE, filter))
    }

    @Test
    fun toggleFeedTypeFilterExpandsEmptyAndTogglesIndividualChips() {
        val all = listOf("IMAGE", "VIDEO", "AUDIO", "OTHER")
        val afterUntickAudio = toggleFeedTypeFilter(emptyList(), "AUDIO", all)
        assertEquals(listOf("IMAGE", "VIDEO", "OTHER"), afterUntickAudio)

        val afterRetickAudio = toggleFeedTypeFilter(afterUntickAudio, "AUDIO", all)
        assertEquals(listOf("IMAGE", "VIDEO", "OTHER", "AUDIO"), afterRetickAudio)

        val afterUntickVideo = toggleFeedTypeFilter(afterUntickAudio, "VIDEO", all)
        assertEquals(listOf("IMAGE", "OTHER"), afterUntickVideo)
    }

    @Test
    fun sortFeedCategoriesOrdersPinnedThenMostUsedThenConfigAndFiltersQuery() {
        val cats = listOf(
            Category("Alpha", "/tmp/a"),
            Category("Beta", "/tmp/b"),
            Category("Gamma", "/tmp/c"),
            Category("Delta", "/tmp/d"),
        )
        val sorted = sortFeedCategories(
            categories = cats,
            query = "",
            quickCategories = listOf("/tmp/d"),
            categoryUsage = mapOf("/tmp/b" to 5, "/tmp/c" to 2),
        )
        assertEquals(listOf("Delta", "Beta", "Gamma", "Alpha"), sorted.map { it.name })

        val filtered = sortFeedCategories(
            categories = cats,
            query = "ga",
            quickCategories = listOf("/tmp/d"),
            categoryUsage = mapOf("/tmp/b" to 5),
        )
        assertEquals(listOf("Gamma"), filtered.map { it.name })
    }

    @Test
    fun resolveQuickCategoriesFallsBackWhenUnpinnedAndRespectsPinOrder() {
        val cats = listOf(
            Category("One", "/tmp/1"),
            Category("Two", "/tmp/2"),
            Category("Three", "/tmp/3"),
        )
        assertEquals(listOf("One", "Two"), resolveQuickCategories(cats, emptyList(), maxCount = 2).map { it.name })
        assertEquals(
            listOf("Three", "One"),
            resolveQuickCategories(cats, listOf("/tmp/3", "/tmp/missing", "/tmp/1"), maxCount = 6).map { it.name },
        )
    }

    @Test
    fun swipeProgressAndStickerTextAndDurationFormatting() {
        assertEquals("← Trash", swipeStickerText(-1, "Trash"))
        assertEquals("→ Keep", swipeStickerText(1, "Keep"))
        assertEquals(0f, swipeProgress(0f, 1000), 0.001f)
        assertEquals(1f, swipeProgress(350f, 1000), 0.001f)
        assertEquals(1f, swipeProgress(-600f, 1000), 0.001f)
        assertEquals("0:00", formatMediaDurationMs(-500))
        assertEquals("0:09", formatMediaDurationMs(9_900))
        assertEquals("2:05", formatMediaDurationMs(125_000))
    }
}
