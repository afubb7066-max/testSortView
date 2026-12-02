package com.mohammadjafari.sortview.data

import android.app.Application
import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Android-only settings that must NOT enter config.json — the desktop
 * normalize drops unknown keys (compatibility contract #1), so any new
 * Android-only preference written there would be silently erased the next
 * time the desktop app saved its config. v1.1.0 therefore keeps feed
 * preferences in a SEPARATE file (filesDir/android_prefs.json): no extra
 * DataStore dependency, an atomic tmp+rename write, and unknown keys are
 * tolerated on read so future fields stay forward-compatible.
 *
 * v1.2.0: the file becomes the general Android-only preference store —
 * media playback switches (sound / autoplay / loop), the feed file-type
 * filter and the in-app language override ("" = follow the system) join
 * the feed prefs, still outside config.json.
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
    /**
     * v1.2.0: which [MediaGroup] names the feed lists (empty = everything).
     * Stored as a plain list so the JSON stays friendly to hand edits.
     */
    val typeFilter: List<String> = emptyList(),
    /**
     * v1.2.0: in-app language override — "fa" / "en", "system" = explicitly
     * follow the system, "" = never set (legacy v1.2.0 files: fall back to
     * the config.json language the DESKTOP wrote). NEVER written to
     * config.json: the desktop owns that key and would overwrite it
     * (contract #1). The in-app switch must survive the desktop round-trips
     * untouched.
     *
     * v1.3.0 FIX: v1.2.0 stored "" for "follow the system" and the peek
     * then fell through to config.json — where saveConfig had parked the
     * DEVICE language on first run, so "system" silently restored that
     * stale value. "system" is now a real stored state (see
     * [AndroidPrefs.resolvedLanguageOverride]): once the user picks it,
     * config.json is never consulted again.
     */
    val language: String = "",
    /**
     * v1.3.0: profile pictures of the categories — key = category path,
     * value = a PRIVATE copy inside filesDir/category_avatars/ (a 256×256
     * JPEG the app re-encoded on pick, so deleting/moving the original in
     * the gallery can never blank the avatar). The Instagram-style send
     * sheet, quick dock, swipe hints and setup rows all read this map.
     */
    val categoryAvatars: Map<String, String> = emptyMap(),
    /**
     * v1.3.0: how many files each category received from the feed — used
     * to sort the send sheet (pinned first, then most-used, then config
     * order). Key = category path, value = lifetime send count.
     */
    val categoryUsage: Map<String, Int> = emptyMap(),
    /** v1.3.0: show the bottom quick-shortcut bar (false = swipe+send-sheet only). */
    val showQuickDock: Boolean = true,
    /** v1.3.0: the one-time swipe-quick-send guide has been shown already. */
    val swipeGuideSeen: Boolean = false,
    /**
     * v1.5.1: the last folders the user PICKED in the storage picker
     * (newest first, max 5 — PickerListing.mergeRecent). Lives here in
     * android_prefs.json — NEVER config.json (contract #1). Powers the
     * «پوشه‌های اخیر» section on the picker's storages page.
     */
    val recentPickerPaths: List<String> = emptyList(),
)

class AndroidPrefs(app: Application) {

    private val file = File(app.filesDir, "android_prefs.json")
    private val json = Json { ignoreUnknownKeys = true }

    fun load(): FeedPrefs = synchronized(ioLock) {
        try {
            if (file.isFile) {
                json.decodeFromString(FeedPrefs.serializer(), file.readText())
            } else {
                FeedPrefs()
            }
        } catch (_: Exception) {
            // Corrupt file -> defaults; the next save rewrites it cleanly.
            FeedPrefs()
        }
    }

    fun save(prefs: FeedPrefs) {
        synchronized(ioLock) {
            try {
                val tmp = File(file.parentFile, file.name + ".tmp")
                tmp.writeText(json.encodeToString(FeedPrefs.serializer(), prefs))
                if (!tmp.renameTo(file)) {
                    tmp.copyTo(file, overwrite = true)
                    tmp.delete()
                }
            } catch (_: Exception) {
                // Preferences are cosmetic — never let a disk error surface.
            }
        }
    }

    companion object {
        /**
         * v1.5.3 hardening: the ONE mutex every android_prefs.json read and
         * write through [load] / [save] serializes on — companion-level on
         * purpose: the facade and ui/PickerSupport each hold their OWN
         * AndroidPrefs instance, so a per-instance lock would not stand
         * between the two writers.
         *
         * Both writers (FeedController.persistPrefs and
         * PickerSupport.rememberPickerPath, both on Dispatchers.IO) save
         * through the SAME fixed tmp path — android_prefs.json.tmp. Two
         * saves colliding in the same millisecond could interleave their
         * writeText streams on that one file and race the rename: in the
         * worst case android_prefs.json itself stays torn, the next load()
         * falls back to defaults and every preference silently resets
         * (language, dock pins, avatar map, recents ring). With the lock,
         * the tmp+rename critical section belongs to exactly one writer at
         * a time; the atomic rename keeps every concurrent reader
         * (peekLanguage) on a complete old-or-new document.
         *
         * The writers' fresh-read MERGE (v1.5.3 part 7a) is the separate
         * semantic guarantee the lock does not have to provide: the gap
         * between a writer's load and save is a microseconds-wide window
         * and both fire on distinct user actions.
         */
        private val ioLock = Any()

        /**
         * Pure decision table shared by [peekLanguage] and the JVM tests
         * (the file peek itself needs an Android Context):
         *
         *  - "fa" / "en"  -> that language;
         *  - "system"     -> "" (follow the system) and NEVER fall through
         *                    to config.json — the v1.2.0 bug;
         *  - anything else (missing, "", legacy junk) -> null, meaning
         *                    "no in-app override; consult config.json".
         */
        internal fun resolvedLanguageOverride(stored: String?): String? =
            when (stored?.trim()?.lowercase()) {
                "fa" -> "fa"
                "en" -> "en"
                "system" -> ""
                else -> null
            }

        /**
         * Quick language peek used by MainActivity.attachBaseContext before
         * anything else exists: the android_prefs.json override first
         * (v1.2.0 in-app switch), then the config.json language the DESKTOP
         * wrote (the desktop owns that key), then "" = follow the system.
         *
         * v1.3.0: an explicit "system" choice short-circuits here — the
         * stale device language saveConfig wrote into config.json on first
         * run must never resurrect after the user chose "follow system".
         */
        fun peekLanguage(context: Context): String {
            val stored = try {
                val f = File(context.filesDir, "android_prefs.json")
                if (!f.exists()) null else {
                    val el = Json.parseToJsonElement(f.readText(Charsets.UTF_8))
                    ((el as? kotlinx.serialization.json.JsonObject)
                        ?.get("language") as? kotlinx.serialization.json.JsonPrimitive)
                        ?.content
                }
            } catch (_: Exception) {
                null
            }
            when (val resolved = resolvedLanguageOverride(stored)) {
                "fa", "en", "" -> return resolved
                else -> {} // null = no override — fall through to config.json
            }
            return AppConfigStore.peekLanguage(context)
        }
    }
}
