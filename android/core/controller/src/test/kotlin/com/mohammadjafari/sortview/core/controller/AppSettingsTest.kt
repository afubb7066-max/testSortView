package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.core.controller.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests for the pure restore rules extracted from SortViewModel's
 * config block in refactor part 1 (docs/REFACTOR_PLAN.md) — no Android
 * framework involved.
 */
class AppSettingsTest {

    // ---------------- savedFolderRules (desktop L1963-1978) ----------------

    @Test
    fun `a folder the user never selected is ignored`() {
        val (saved, selected) = AppSettings.savedFolderRules("/storage/emulated/0/DCIM", false)
        assertEquals("", saved)
        assertFalse(selected)
    }

    @Test
    fun `a user-selected folder is restored as-is`() {
        val (saved, selected) = AppSettings.savedFolderRules("/storage/emulated/0/DCIM", true)
        assertEquals("/storage/emulated/0/DCIM", saved)
        assertTrue(selected)
    }

    @Test
    fun `the candidate folder is trimmed before use`() {
        val (saved, selected) = AppSettings.savedFolderRules("  /storage/emulated/0/DCIM  ", true)
        assertEquals("/storage/emulated/0/DCIM", saved)
        assertTrue(selected)
    }

    @Test
    fun `the Windows Desktop-to_sort default is dropped`() {
        // Forward slashes: File() on Android (Linux) splits on '/' only, so
        // the guard compares the last segment against "to_sort" and its
        // parent against "desktop".
        val (saved, selected) = AppSettings.savedFolderRules("C:/Users/spot/Desktop/to_sort", true)
        assertEquals("", saved)
        assertFalse(selected)
    }

    @Test
    fun `to_sort outside the desktop folder is kept`() {
        val (saved, selected) = AppSettings.savedFolderRules("/storage/emulated/0/to_sort", true)
        assertEquals("/storage/emulated/0/to_sort", saved)
        assertTrue(selected)
    }

    // ---------------- resolveLanguage (config.json contract) ----------------

    @Test
    fun `an explicit fa in config wins over the device language`() {
        assertEquals("fa", AppSettings.resolveLanguage("fa", "en"))
    }

    @Test
    fun `an explicit en in config wins over the device language`() {
        assertEquals("en", AppSettings.resolveLanguage("en", "fa"))
    }

    @Test
    fun `an unknown saved value falls back to the device language`() {
        assertEquals("fa", AppSettings.resolveLanguage("", "fa"))
        assertEquals("en", AppSettings.resolveLanguage("", "en"))
        assertEquals("fa", AppSettings.resolveLanguage("de", "fa"))
    }
}
