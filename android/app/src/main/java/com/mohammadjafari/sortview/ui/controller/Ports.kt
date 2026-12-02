package com.mohammadjafari.sortview.ui.controller

import android.graphics.Bitmap
import com.mohammadjafari.sortview.fs.TransferEvent
import com.mohammadjafari.sortview.media.ThumbnailEngine
import com.mohammadjafari.sortview.ui.SortFile
import com.mohammadjafari.sortview.ui.StatusMessage
import kotlinx.coroutines.flow.Flow
import java.io.File

/**
 * v1.5.3 refactor (docs/REFACTOR_PLAN.md): the narrow ports controllers
 * talk to instead of each other's concrete classes. They keep the
 * dependency graph acyclic (the plan allows interfaces/lambdas) and let
 * the JVM tests inject fakes. The facade wires the real implementations.
 */

/**
 * The scan side of the facade: explicit rescans, the v1.5.2 cache-first
 * folder open, the ON_RESUME fingerprint bookkeeping and the SortFile
 * factory. Implemented by SortViewModel until refactor part 2, then by
 * ScanController.
 */
interface ScanPort {
    /** The full [SortViewModel.scanFolder] rescan (clears the grid). */
    fun scanFolder()

    /** The v1.5.2 cache-first open (fresh listing: no scan; stale: one silent settle). */
    fun openFolderWithCache(path: String)

    /** Recompute the ON_RESUME fingerprint + the 1.5 s cache restamp after in-app changes. */
    fun updateFolderFingerprint()

    /** The scanner's SortFile factory (name -> MediaGroup fast path). */
    fun fileToSortFile(file: File): SortFile

    /**
     * The status the NEXT real scan reports when it finishes (written by
     * the undo round in onUndoFinished, consumed by scanFolder — owner:
     * ScanController from refactor part 2 on).
     */
    var statusAfterRescan: StatusMessage?
}

/**
 * The transfer engine surface the undo pipeline needs. Implemented by an
 * adapter over TransferHub.engine(app); JVM tests inject a fake.
 */
interface TransferPort {
    /** Engine outcome events (Started / Finished / Error). */
    val events: Flow<TransferEvent>

    /** Enqueue one safe move (same-folder pairs are refused by the caller). */
    fun enqueue(src: String, dst: String): Boolean

    /** Notification Stop action parity: cancel everything, return the dropped count. */
    fun cancelAll(): Int

    /** True while the queue has no active worker. */
    fun isIdle(): Boolean
}

/** The config.json writer (implemented by AppSettings). */
interface ConfigPort {
    fun saveConfig()
}

/**
 * The thumbnail engine surface the scan controller needs. The real engine
 * is Context-bound (its constructor reads the app cache dir), so the JVM
 * tests inject a no-op fake through this port.
 */
interface ThumbPort {
    /** Clear the memory level — every rescan and cache clear. */
    fun invalidate()

    /** On-demand decode for one grid tile (visible tiles only). */
    suspend fun thumbnailFor(path: String, ext: String, reqPx: Int): Bitmap?
}

/** Adapter over the real [ThumbnailEngine] (facade wiring). */
class ThumbEnginePort(private val engine: ThumbnailEngine) : ThumbPort {
    override fun invalidate() = engine.invalidate()
    override suspend fun thumbnailFor(path: String, ext: String, reqPx: Int): Bitmap? =
        engine.thumbnailFor(path, ext, reqPx)
}
