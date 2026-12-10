package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.core.model.FeedShortcutPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedShortcutPreferencesTest {

    @Test
    fun `defaults stay small and keep first and last available as selectable actions`() {
        assertEquals(3, FeedShortcutPreferences.DEFAULTS.size)
        assertTrue(FeedShortcutPreferences.DEFAULTS.size <= FeedShortcutPreferences.MAX_PINNED)
        assertTrue(FeedShortcutPreferences.FIRST_FILE in FeedShortcutPreferences.ALL_IDS)
        assertTrue(FeedShortcutPreferences.LAST_FILE in FeedShortcutPreferences.ALL_IDS)
    }

    @Test
    fun `normalization preserves order and first-last while removing duplicates and stale ids`() {
        val normalized = FeedShortcutPreferences.normalize(
            listOf(
                FeedShortcutPreferences.LAST_FILE,
                "removed_action",
                FeedShortcutPreferences.FIRST_FILE,
                FeedShortcutPreferences.LAST_FILE,
                FeedShortcutPreferences.SEND_TO_CATEGORY,
                FeedShortcutPreferences.RANGE_ANCHOR,
                FeedShortcutPreferences.TOGGLE_SOUND,
                FeedShortcutPreferences.OPEN_WITH,
            ),
        )

        assertEquals(
            listOf(
                FeedShortcutPreferences.LAST_FILE,
                FeedShortcutPreferences.FIRST_FILE,
                FeedShortcutPreferences.SEND_TO_CATEGORY,
                FeedShortcutPreferences.RANGE_ANCHOR,
                FeedShortcutPreferences.TOGGLE_SOUND,
            ),
            normalized,
        )
        assertEquals(FeedShortcutPreferences.MAX_PINNED, normalized.size)
    }

    @Test
    fun `normalization accepts an empty selection`() {
        assertTrue(FeedShortcutPreferences.normalize(emptyList()).isEmpty())
    }
}
