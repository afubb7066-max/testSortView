package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.Category
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.core.model.StatusMessage
import com.mohammadjafari.sortview.core.model.TransferEnqueueRequest
import com.mohammadjafari.sortview.core.model.TransferJournalTicket
import com.mohammadjafari.sortview.fs.TransferEngine
import com.mohammadjafari.sortview.fs.TransferEvent
import com.mohammadjafari.sortview.fs.TransferCancellationResult
import kotlinx.coroutines.flow.Flow
import java.io.File

/** Platform-neutral seams used by domain controllers; Android adapters live in `:app`. */
interface ScanPort {
    fun scanFolder()
    fun openFolderWithCache(path: String)
    fun updateFolderFingerprint()
    fun fileToSortFile(file: File): SortFile
    var statusAfterRescan: StatusMessage?
}

/** Transfer-engine surface required by the undo pipeline. */
interface TransferPort {
    val events: Flow<TransferEvent>
    fun enqueue(src: String, dst: String): Boolean
    fun enqueue(src: String, dst: String, journalTicket: TransferJournalTicket?): Boolean = enqueue(src, dst)
    fun enqueueBatch(requests: List<TransferEnqueueRequest>): List<Boolean> = requests.map { request ->
        enqueue(request.src, request.dstDir, request.journalTicket)
    }
    fun cancelAll(): Int
    fun cancelAllPending(): TransferCancellationResult =
        TransferCancellationResult(droppedCount = cancelAll())
    fun isIdle(): Boolean
}

/** Adapter over the pure-JVM transfer engine. */
class TransferEnginePort(private val engine: TransferEngine) : TransferPort {
    override val events: Flow<TransferEvent> = engine.events
    override fun enqueue(src: String, dst: String): Boolean = engine.enqueue(src, dst)
    override fun enqueue(src: String, dst: String, journalTicket: TransferJournalTicket?): Boolean =
        engine.enqueue(src, dst, journalTicket)
    override fun enqueueBatch(requests: List<TransferEnqueueRequest>): List<Boolean> =
        engine.enqueueBatch(requests)
    override fun cancelAll(): Int = engine.cancelAll()
    override fun cancelAllPending(): TransferCancellationResult = engine.cancelAllPending()
    override fun isIdle(): Boolean = engine.isIdle()
}

/** Config writer implemented by the config-owning controller. */
interface ConfigPort {
    fun saveConfig()
}

/** Thumbnail surface with a caller-selected result type, so Bitmap stays in `:app`. */
interface ThumbPort<T : Any> {
    fun invalidate()
    suspend fun thumbnailFor(path: String, ext: String, reqPx: Int): T?
}

/** Category-set persistence and SAF operations; URIs cross this seam as strings. */
interface CategorySetsPort {
    fun save(name: String, categories: List<Category>): File
    fun list(): List<String>
    fun read(fileName: String): List<Category>
    fun displayName(uri: String): String
    fun exportTo(uri: String, categories: List<Category>)
    fun importFrom(uri: String): List<Category>
}

/** Android image decode/encode boundary used by the category-avatar workflow. */
interface AvatarImagePort {
    suspend fun saveScaledAvatar(sourceUri: String, destination: File, maxDimPx: Int): Boolean
}
