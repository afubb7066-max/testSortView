package com.mohammadjafari.sortview.data

import java.io.File
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Pure-JVM tests verifying [AppConfigStore], [AndroidPrefs], and [CategorySetStore]
 * work directly on [File] directories with zero Android `Context` dependency.
 */
class AppConfigAndSetsStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun appConfigStoreRoundTripsAndPreservesUnknownDesktopKeys() {
        val dir = tmp.newFolder("files")
        val store = AppConfigStore(dir)
        val initial = buildJsonObject { put("desktop_future_key", JsonPrimitive("keep_me")) }
        val cfg = SortConfig(
            candidateFolder = "/storage/emulated/0/DCIM",
            folderUserSelected = true,
            categories = listOf(Category("Photos", "/storage/emulated/0/Photos")),
            theme = "amoled",
            language = "fa",
        )
        val merged = store.merge(initial, store.knownKeys(cfg, cfg.categories))
        store.save(merged)

        val reloadedRaw = store.load()
        assertEquals("keep_me", (reloadedRaw["desktop_future_key"] as JsonPrimitive).content)
        val parsed = store.parse(reloadedRaw)
        assertEquals(cfg.candidateFolder, parsed.candidateFolder)
        assertEquals(cfg.theme, parsed.theme)
        assertEquals("fa", AppConfigStore.peekLanguage(dir))
    }

    @Test
    fun androidPrefsPeekLanguageOverridesAndSystemShortCircuitsConfigJson() {
        val dir = tmp.newFolder("lang")
        val config = AppConfigStore(dir)
        config.save(config.knownKeys(SortConfig(language = "fa"), emptyList()))
        assertEquals("fa", AndroidPrefs.peekLanguage(dir))

        val prefs = AndroidPrefs(dir)
        prefs.save(FeedPrefs(language = "en"))
        assertEquals("en", AndroidPrefs.peekLanguage(dir))

        prefs.save(FeedPrefs(language = "system"))
        assertEquals("", AndroidPrefs.peekLanguage(dir))
    }

    @Test
    fun categorySetStoreSavesListsAndNormalizes() {
        val dir = tmp.newFolder("sets")
        val store = CategorySetStore(dir)
        store.save("My Set", listOf(Category("  ", "/a/1"), Category("EmptyPath", ""), Category("Dup", "/a/2"), Category("dup", "/a/2")))
        val files = store.list()
        assertEquals(1, files.size)
        assertTrue(files[0].endsWith(".json"))

        val loaded = store.read(files[0])
        assertEquals(listOf(Category("Untitled", "/a/1"), Category("Dup", "/a/2")), loaded)
    }
}
