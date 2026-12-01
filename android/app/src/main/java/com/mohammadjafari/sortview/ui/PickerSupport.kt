package com.mohammadjafari.sortview.ui

import android.app.Application
import com.mohammadjafari.sortview.data.AndroidPrefs
import com.mohammadjafari.sortview.fs.PickerListing
import com.mohammadjafari.sortview.media.ThumbnailEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * v1.5.1: the small support layer of the full-screen storage picker —
 * keeps ui/StoragePickerScreen.kt decoupled from SortViewModel (the
 * ViewModel itself stays untouched by the picker).
 *
 *  - thumbnails: a dedicated ThumbnailEngine instance with the SAME
 *    two-level cache design. The disk cache (cacheDir/thumbs) is shared
 *    with the grid engine, so a video frame rendered in the picker is
 *    never decoded twice; the extra memory LRU exists only while the
 *    picker dialog is on screen and is released when it closes.
 *  - recents: a SAFE co-writer on android_prefs.json — every write
 *    re-reads the CURRENT file and merges (PickerListing.mergeRecent),
 *    so it can never clobber a preference the ViewModel saved meanwhile;
 *    both writers stay whole-file, fresh-read-then-merge.
 */
class PickerSupport(app: Application) {

    private val thumbs = ThumbnailEngine(app)
    private val prefs = AndroidPrefs(app)

    /** Own IO scope: a recents write must survive the picker's disposal. */
    private val ioScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    /** Video frame / pdf / archive-cover thumbnails for the file rows. */
    suspend fun loadThumbnail(path: String, ext: String, reqPx: Int) =
        thumbs.thumbnailFor(path, ext, reqPx)

    /** The last picked folders (newest first, capped at 5). */
    fun recentPickerPaths(): List<String> = prefs.load().recentPickerPaths

    /** Records a pick in the recents ring (fresh read + merge + save, on IO). */
    fun rememberPickerPath(path: String) {
        ioScope.launch {
            val current = prefs.load()
            val merged = PickerListing.mergeRecent(current.recentPickerPaths, path)
            if (merged != current.recentPickerPaths) {
                prefs.save(current.copy(recentPickerPaths = merged))
            }
        }
    }
}
