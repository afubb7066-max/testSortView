package com.mohammadjafari.sortview.ui

import android.app.Application
import com.mohammadjafari.sortview.appGraph
import com.mohammadjafari.sortview.data.AndroidPrefs
import com.mohammadjafari.sortview.fs.PickerListing
import com.mohammadjafari.sortview.media.ThumbnailEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Support layer for the full-screen storage picker — shares the app-wide
 * [ThumbnailEngine] and [AndroidPrefs] wired in `AppGraph`.
 */
class PickerSupport(
    private val thumbs: ThumbnailEngine,
    private val prefs: AndroidPrefs,
) {
    constructor(app: Application) : this(
        thumbs = app.appGraph.thumbnailEngine,
        prefs = app.appGraph.androidPrefs,
    )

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
