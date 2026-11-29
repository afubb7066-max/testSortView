package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.data.AndroidPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * JVM tests for the v1.3.0 language override decision table
 * ([AndroidPrefs.resolvedLanguageOverride]).
 *
 * The v1.2.0 bug: "follow the system" was stored as "" and peekLanguage
 * then fell through to config.json — where saveConfig had parked the
 * DEVICE language on first run, so picking "system" silently restored
 * that stale language instead of following the device. "system" is now a
 * real stored state that short-circuits the peek.
 */
class PrefsLanguageTest {

    @Test
    fun `explicit system never falls through to config`() {
        // The core regression: "system" must resolve to "" (follow the
        // system) and NEVER be reported as "no override" (null).
        assertEquals("", AndroidPrefs.resolvedLanguageOverride("system"))
        assertEquals("", AndroidPrefs.resolvedLanguageOverride("SYSTEM"))
        assertEquals("", AndroidPrefs.resolvedLanguageOverride(" system "))
    }

    @Test
    fun `fa and en resolve to themselves`() {
        assertEquals("fa", AndroidPrefs.resolvedLanguageOverride("fa"))
        assertEquals("en", AndroidPrefs.resolvedLanguageOverride("en"))
        assertEquals("fa", AndroidPrefs.resolvedLanguageOverride("FA"))
    }

    @Test
    fun `missing or legacy empty means fall through to config`() {
        // null (no key in android_prefs.json) and "" (legacy v1.2.0 files
        // that never stored an explicit choice) keep the v1.2.0 fallback:
        // consult the desktop-owned config.json language.
        assertNull(AndroidPrefs.resolvedLanguageOverride(null))
        assertNull(AndroidPrefs.resolvedLanguageOverride(""))
        assertNull(AndroidPrefs.resolvedLanguageOverride("de"))
    }
}
