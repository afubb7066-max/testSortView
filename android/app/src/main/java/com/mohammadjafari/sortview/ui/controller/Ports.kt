package com.mohammadjafari.sortview.ui.controller

import android.graphics.Bitmap
import android.net.Uri
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.core.model.StatusMessage
import com.mohammadjafari.sortview.data.Category
import com.mohammadjafari.sortview.data.CategorySets
import com.mohammadjafari.sortview.fs.TransferEvent
import com.mohammadjafari.sortview.media.ThumbnailEngine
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

/** Adapter over the real [com.mohammadjafari.sortview.fs.TransferEngine] (facade wiring). */
class TransferEnginePort(private val engine: com.mohammadjafari.sortview.fs.TransferEngine) : TransferPort {
    override val events: Flow<TransferEvent> = engine.events
    override fun enqueue(src: String, dst: String): Boolean = engine.enqueue(src, dst)
    override fun cancelAll(): Int = engine.cancelAll()
    override fun isIdle(): Boolean = engine.isIdle()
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

/**
 * The category-set store surface (filesDir/category_sets + the SAF
 * import/export). The real store is Context-bound, so the JVM tests
 * inject a fake through this port.
 */
interface CategorySetsPort {
    fun save(name: String, categories: List<Category>): File
    fun list(): List<String>
    fun read(fileName: String): List<Category>
    fun exportTo(uri: Uri, categories: List<Category>)
    fun importFrom(uri: Uri): List<Category>
}

/** Adapter over the real [CategorySets] (facade wiring). */
class CategorySetsStore(private val sets: CategorySets) : CategorySetsPort {
    override fun save(name: String, categories: List<Category>): File = sets.save(name, categories)
    override fun list(): List<String> = sets.list()
    override fun read(fileName: String): List<Category> = sets.read(fileName)
    override fun exportTo(uri: Uri, categories: List<Category>) = sets.exportTo(uri, categories)
    override fun importFrom(uri: Uri): List<Category> = sets.importFrom(uri)
}
