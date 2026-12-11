package com.mohammadjafari.sortview.data

import java.io.File
import com.mohammadjafari.sortview.core.model.DateSubfolderFormat
import com.mohammadjafari.sortview.core.model.FeedRailPosition
import com.mohammadjafari.sortview.core.model.FeedShortcutPreferences
import com.mohammadjafari.sortview.fs.Paths
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Android-only settings kept separate from config.json (compatibility contract #1)
 * in `filesDir/android_prefs.json`. Pure JVM — takes [filesDir] directly.
 */
@Serializable
data class FeedPrefs(
    /** Category paths pinned to the feed quick dock (max 6, tap order). */
    val quickCategories: List<String> = emptyList(),
    /** Category path the horizontal swipe-LEFT send targets; null = off. */
    val swipeLeftPath: String? = null,
    /** Category path the horizontal swipe-RIGHT send targets; null = off. */
    val swipeRightPath: String? = null,
    /** v1.2.0: play the sound of videos/audio (false = muted feed). */
    val soundOn: Boolean = true,
    /** v1.2.0: start playing media automatically when its page settles. */
    val autoplay: Boolean = true,
    /** v1.2.0: loop the current media forever (REPEAT_MODE_ONE parity). */
    val loop: Boolean = true,
    /** v1.2.0: which MediaGroup names the feed lists (empty = everything). */
    val typeFilter: List<String> = emptyList(),
    /** v1.2.0/v1.3.0: in-app language override — "fa" / "en" / "system" / "". */
    val language: String = "",
    /** v1.3.0: profile pictures of the categories (category path -> private JPEG path). */
    val categoryAvatars: Map<String, String> = emptyMap(),
    /** v1.3.0: lifetime feed send count per category path. */
    val categoryUsage: Map<String, Int> = emptyMap(),
    /** v1.3.0: show the bottom destination-category dock. */
    val showQuickDock: Boolean = true,
    /** v1.3.0: the one-time swipe-quick-send guide has been shown already. */
    val swipeGuideSeen: Boolean = false,
    /** v1.5.1: last folders picked in the storage picker (newest first, max 5). */
    val recentPickerPaths: List<String> = emptyList(),
    /** User-pinned operational actions on the feed rail; separate from destination quickCategories. */
    val pinnedFeedActions: List<String> = FeedShortcutPreferences.DEFAULTS,
    /** Physical edge for the feed action rail; defaults right even in RTL. */
    val feedRailPosition: String = FeedRailPosition.RIGHT,
    /** S28: opt-in lightweight background Quick Scan after each folder listing. */
    val autoQuickScanEnabled: Boolean = false,
    /** S35: global date-subfolder layout (OFF, YYYY, YYYY_MM, YYYY_SLASH_MM, or YYYY_MM_DD). */
    val defaultDateSubfolderFormat: String = "OFF",
    /** S35: date-subfolder overrides keyed by normalized category path. */
    val categoryDateSubfolderFormats: Map<String, String> = emptyMap(),
)

class AndroidPrefs(filesDir: File) {

    private val file = File(filesDir, "android_prefs.json")
    private val json = Json { ignoreUnknownKeys = true }

    fun load(): FeedPrefs = synchronized(ioLock) {
        try {
            if (file.isFile) {
                json.decodeFromString(FeedPrefs.serializer(), file.readText())
                    .normalizedDateSubfolderPreferences()
            } else {
                FeedPrefs()
            }
        } catch (_: Exception) {
            FeedPrefs()
        }
    }

    fun save(prefs: FeedPrefs) {
        synchronized(ioLock) {
            try {
                file.parentFile?.mkdirs()
                val tmp = File(file.parentFile, file.name + ".tmp")
                tmp.writeText(json.encodeToString(FeedPrefs.serializer(), prefs.normalizedDateSubfolderPreferences()))
                if (!tmp.renameTo(file)) {
                    tmp.copyTo(file, overwrite = true)
                    tmp.delete()
                }
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        /** Serializes concurrent load/save writers on android_prefs.json. */
        private val ioLock = Any()

        /**
         * Pure decision table shared by [peekLanguage] and JVM unit tests:
         *  - "fa" / "en"  -> that language;
         *  - "system"     -> "" (follow the system, never consult config.json);
         *  - anything else -> null (consult config.json).
         */
        internal fun resolvedLanguageOverride(stored: String?): String? =
            when (stored?.trim()?.lowercase()) {
                "fa" -> "fa"
                "en" -> "en"
                "system" -> ""
                else -> null
            }

        /** Quick language peek from [filesDir]/android_prefs.json, falling back to config.json. */
        fun peekLanguage(filesDir: File): String {
            val stored = try {
                val f = File(filesDir, "android_prefs.json")
                if (!f.exists()) null else {
                    val el = Json.parseToJsonElement(f.readText(Charsets.UTF_8))
                    ((el as? JsonObject)?.get("language") as? JsonPrimitive)?.content
                }
            } catch (_: Exception) {
                null
            }
            when (val resolved = resolvedLanguageOverride(stored)) {
                "fa", "en", "" -> return resolved
                else -> {}
            }
            return AppConfigStore.peekLanguage(filesDir)
        }
    }
}

/** Canonicalizes category preference keys and falls back safely for unknown format values. */
fun FeedPrefs.normalizedDateSubfolderPreferences(): FeedPrefs {
    val formats = linkedMapOf<String, String>()
    categoryDateSubfolderFormats.forEach { (path, format) ->
        val key = Paths.normalizedPath(path)
        if (key.isNotEmpty()) formats[key] = DateSubfolderFormat.fromStorageKey(format).name
    }
    return copy(
        defaultDateSubfolderFormat = DateSubfolderFormat.fromStorageKey(defaultDateSubfolderFormat).name,
        categoryDateSubfolderFormats = formats,
    )
}
