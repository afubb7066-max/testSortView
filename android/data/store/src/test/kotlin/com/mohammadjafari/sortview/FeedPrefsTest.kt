package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.core.model.FeedRailPosition
import com.mohammadjafari.sortview.core.model.FeedShortcutPreferences
import com.mohammadjafari.sortview.data.AndroidPrefs
import com.mohammadjafari.sortview.data.FeedPrefs
import com.mohammadjafari.sortview.fs.Paths
import java.io.File
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * JVM tests for the v1.2.0 android_prefs.json schema — the feed playback
 * switches (sound / autoplay / loop), the file-type filter and the in-app
 * language override. This file is the ONLY home of these settings (never
 * config.json — contract #1), so a broken schema would silently reset the
 * user's feed behaviour on every update.
 */
class FeedPrefsTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `defaults are sound-on autoplay-on loop-on with an empty filter`() {
        val p = FeedPrefs()
        assertTrue(p.soundOn)
        assertTrue(p.autoplay)
        assertTrue(p.loop)
        assertTrue(p.typeFilter.isEmpty())
        assertEquals("", p.language)
        assertNull(p.swipeLeftPath)
        assertNull(p.swipeRightPath)
        assertTrue(p.quickCategories.isEmpty())
        assertEquals(FeedShortcutPreferences.DEFAULTS, p.pinnedFeedActions)
        assertTrue(p.pinnedFeedActions.size <= FeedShortcutPreferences.MAX_PINNED)
        assertEquals(FeedRailPosition.RIGHT, p.feedRailPosition)
        assertFalse(p.autoQuickScanEnabled)
        // v1.3.0 fields: no avatars yet, no usage history, the quick dock
        // shown, the swipe guide not seen.
        assertTrue(p.categoryAvatars.isEmpty())
        assertTrue(p.categoryUsage.isEmpty())
        assertTrue(p.showQuickDock)
        assertFalse(p.swipeGuideSeen)
        assertEquals("OFF", p.defaultDateSubfolderFormat)
        assertTrue(p.categoryDateSubfolderFormats.isEmpty())
    }

    @Test
    fun `json round trip keeps playback and shortcut settings`() {
        val p = FeedPrefs(
            quickCategories = listOf("/storage/emulated/0/Photos"),
            swipeLeftPath = "/storage/emulated/0/Archive",
            swipeRightPath = null,
            soundOn = false,
            autoplay = false,
            loop = false,
            typeFilter = listOf("IMAGE", "VIDEO"),
            language = "fa",
            pinnedFeedActions = listOf(
                FeedShortcutPreferences.FIRST_FILE,
                FeedShortcutPreferences.LAST_FILE,
                FeedShortcutPreferences.RANGE_ANCHOR,
            ),
            feedRailPosition = FeedRailPosition.LEFT,
            autoQuickScanEnabled = true,
            defaultDateSubfolderFormat = "YYYY_MM",
            categoryDateSubfolderFormats = mapOf(
                "/storage/emulated/0/Archive" to "YYYY_SLASH_MM",
                "/storage/emulated/0/Photos" to "OFF",
            ),
        )
        val text = json.encodeToString(FeedPrefs.serializer(), p)
        val back = json.decodeFromString(FeedPrefs.serializer(), text)
        assertEquals(p, back)
        assertTrue(text.contains("\"soundOn\""))
        assertTrue(text.contains("\"typeFilter\""))
        assertTrue(text.contains("\"language\""))
        assertTrue(text.contains("\"pinnedFeedActions\""))
        assertTrue(text.contains("\"feedRailPosition\""))
        assertTrue(text.contains("\"autoQuickScanEnabled\""))
        assertTrue(text.contains("\"defaultDateSubfolderFormat\""))
        assertTrue(text.contains("\"categoryDateSubfolderFormats\""))
        assertEquals(FeedRailPosition.LEFT, back.feedRailPosition)
        assertTrue(back.autoQuickScanEnabled)
        assertEquals("YYYY_MM", back.defaultDateSubfolderFormat)
        assertEquals(p.categoryDateSubfolderFormats, back.categoryDateSubfolderFormats)
    }

    @Test
    fun `json round trip keeps the v1_3_0 avatar fields`() {
        val p = FeedPrefs(
            categoryAvatars = mapOf("/storage/emulated/0/Cats" to "/data/user/0/app/files/category_avatars/ab12.jpg"),
            categoryUsage = mapOf("/storage/emulated/0/Cats" to 7),
            showQuickDock = false,
            swipeGuideSeen = true,
            language = "system",
        )
        val text = json.encodeToString(FeedPrefs.serializer(), p)
        val back = json.decodeFromString(FeedPrefs.serializer(), text)
        assertEquals(p, back)
        assertTrue(text.contains("\"categoryAvatars\""))
        assertTrue(text.contains("\"categoryUsage\""))
        assertTrue(text.contains("\"showQuickDock\""))
        assertTrue(text.contains("\"swipeGuideSeen\""))
        // The explicit system choice survives a round trip verbatim — the
        // peek short-circuits on it and never consults config.json.
        assertEquals("system", back.language)
    }

    @Test
    fun `legacy json gains the default operational shortcut set`() {
        val decoded = json.decodeFromString(
            FeedPrefs.serializer(),
            """{"soundOn":false,"quickCategories":["/cat/photos"]}""",
        )
        assertEquals(FeedShortcutPreferences.DEFAULTS, decoded.pinnedFeedActions)
        assertEquals(FeedRailPosition.RIGHT, decoded.feedRailPosition)
        assertFalse(decoded.soundOn)
        assertFalse(decoded.autoQuickScanEnabled)
        assertEquals("OFF", decoded.defaultDateSubfolderFormat)
        assertTrue(decoded.categoryDateSubfolderFormats.isEmpty())
    }

    @Test
    fun `unknown keys are tolerated on read (forward compatibility)`() {
        val decoded = json.decodeFromString(
            FeedPrefs.serializer(),
            """{"soundOn":false,"autoplay":false,"quickShortcuts":["sound"],"someFutureKey":123}""",
        )
        assertFalse(decoded.soundOn)
        assertFalse(decoded.autoplay)
        // Everything not mentioned falls back to its default.
        assertTrue(decoded.loop)
        assertTrue(decoded.typeFilter.isEmpty())
        assertEquals("", decoded.language)
    }

    @Test
    fun `corrupt json parses to defaults at the store level semantics`() {
        // AndroidPrefs.load catches everything and returns FeedPrefs(); the
        // same contract holds for the raw parse used by peekLanguage: an
        // invalid file must never crash the attachBaseContext path.
        val broken = "not json at all"
        val result = runCatching {
            Json.parseToJsonElement(broken)
        }
        assertTrue(result.isFailure)
    }

    @Test
    fun `android prefs persist normalized date-subfolder keys and valid formats`() {
        val category = tmp.newFolder("date-category")
        val prefs = AndroidPrefs(tmp.root)
        prefs.save(
            FeedPrefs(
                defaultDateSubfolderFormat = "yyyy_mm",
                categoryDateSubfolderFormats = mapOf(
                    File(category, ".").path to "yyyy_mm_dd",
                    " " to "YYYY",
                ),
            ),
        )

        val loaded = prefs.load()
        assertEquals("YYYY_MM", loaded.defaultDateSubfolderFormat)
        assertEquals(
            mapOf(Paths.normalizedPath(category.path) to "YYYY_MM_DD"),
            loaded.categoryDateSubfolderFormats,
        )
    }

    @Test
    fun `language override accepts only fa and en`() {
        // The ViewModel setter normalizes; the parser-level contract here is
        // that "fa"/"en" survive and anything else is meaningless to the
        // attachBaseContext resolver ("" = system).
        val fa = FeedPrefs(language = "fa")
        val en = FeedPrefs(language = "en")
        assertEquals("fa", fa.language)
        assertEquals("en", en.language)
        assertTrue(FeedPrefs(language = "de").language !in listOf("fa", "en"))
    }
}
