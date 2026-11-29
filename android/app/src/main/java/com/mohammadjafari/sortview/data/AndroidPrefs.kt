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
     * v1.2.0: in-app language override — "fa" / "en", "" = follow the
     * system. NEVER written to config.json: the desktop owns that key and
     * would overwrite it (contract #1). The in-app switch must survive the
     * desktop round-trips untouched.
     */
    val language: String = "",
)

class AndroidPrefs(app: Application) {

    private val file = File(app.filesDir, "android_prefs.json")
    private val json = Json { ignoreUnknownKeys = true }

    fun load(): FeedPrefs = try {
        if (file.isFile) {
            json.decodeFromString(FeedPrefs.serializer(), file.readText())
        } else {
            FeedPrefs()
        }
    } catch (_: Exception) {
        // Corrupt file -> defaults; the next save rewrites it cleanly.
        FeedPrefs()
    }

    fun save(prefs: FeedPrefs) {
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

    companion object {
        /**
         * Quick language peek used by MainActivity.attachBaseContext before
         * anything else exists: the android_prefs.json override first
         * (v1.2.0 in-app switch), then the config.json language the DESKTOP
         * wrote (the desktop owns that key), then "" = follow the system.
         */
        fun peekLanguage(context: Context): String {
            val override = try {
                val f = File(context.filesDir, "android_prefs.json")
                if (!f.exists()) "" else {
                    val el = Json.parseToJsonElement(f.readText(Charsets.UTF_8))
                    val lang = ((el as? kotlinx.serialization.json.JsonObject)
                        ?.get("language") as? kotlinx.serialization.json.JsonPrimitive)
                        ?.content?.trim()?.lowercase()
                    if (lang == "fa" || lang == "en") lang else ""
                }
            } catch (_: Exception) {
                ""
            }
            if (override.isNotEmpty()) return override
            return AppConfigStore.peekLanguage(context)
        }
    }
}
