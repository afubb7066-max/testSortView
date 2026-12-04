package com.mohammadjafari.sortview.media

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.os.ParcelFileDescriptor
import android.util.LruCache
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Two-level (memory LRU + atomic disk PNG) thumbnail engine for video frames,
 * PDF page 0, and archive cover images.
 *
 * Archive extraction, sampled bitmap decode/downscale, and disk-cache helpers
 * live in `ThumbnailDecoders.kt`.
 */
class ThumbnailEngine(cacheRootDir: File) {

    private val cacheDir: File = File(cacheRootDir, "thumbs")

    private val memory = object : LruCache<String, Bitmap>(MEMORY_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    /** Caps parallel video decodes to bound frame-decode memory on mobile devices. */
    private val videoPermits = Semaphore(
        maxOf(2, minOf(4, Runtime.getRuntime().availableProcessors() / 2)),
    )

    /** Evicts the memory LRU on rescan; disk entries self-invalidate via mtime/size key. */
    fun invalidate() {
        memory.evictAll()
    }

    /**
     * Returns the preview bitmap for video/PDF/archive files, or `null` when
     * the caller should render the gradient type card. Any non-cancellation
     * [Throwable] (including OOM on huge frames) degrades safely to `null`.
     */
    suspend fun thumbnailFor(path: String, ext: String, reqPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        try {
            thumbnailForInner(path, ext, reqPx)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun thumbnailForInner(path: String, ext: String, reqPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        val file = File(path)
        val e = ext.lowercase().removePrefix(".")
        val canPreview = e == "pdf" || playsAsVideo(file, e) || e in ARCHIVE_EXTS
        if (!file.isFile || !canPreview) return@withContext null

        val key = thumbCacheKey(file, reqPx)
        memory.get(key)?.let { return@withContext it }

        val cacheFile = File(cacheDir, "$key.png")
        if (cacheFile.isFile) {
            val cached = decodeSampledBitmap(cacheFile, reqPx)
            if (cached != null) {
                memory.put(key, cached)
                return@withContext cached
            }
            cacheFile.delete()
        }
        cacheDir.mkdirs()

        val generated = when {
            playsAsVideo(file, e) -> videoFrame(file, reqPx)
            e == "pdf" -> pdfFirstPage(file, reqPx)
            else -> extractFirstArchiveImage(file, e, cacheDir, reqPx)
        } ?: return@withContext null

        memory.put(key, generated)
        writeThumbCacheSafely(File(cacheDir, "$key.png"), generated)
        generated
    }

    private suspend fun videoFrame(file: File, reqPx: Int): Bitmap? = videoPermits.withPermit {
        withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                val frame = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(400_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST)
                frame?.let { downscaleBitmap(it, reqPx) }
            } catch (_: Exception) {
                null
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    private suspend fun pdfFirstPage(file: File, reqPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            try {
                val renderer = PdfRenderer(pfd)
                try {
                    if (renderer.pageCount <= 0) return@withContext null
                    val page = renderer.openPage(0)
                    try {
                        val maxSidePts = maxOf(page.width, page.height).coerceAtLeast(1)
                        val scale = (reqPx * 2f) / maxSidePts
                        val outW = (page.width * scale).toInt().coerceIn(1, 1600)
                        val outH = (page.height * scale).toInt().coerceAtLeast(1).coerceAtMost(1600)
                        val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        downscaleBitmap(bmp, reqPx)
                    } finally {
                        try {
                            page.close()
                        } catch (_: Exception) {
                        }
                    }
                } finally {
                    try {
                        renderer.close()
                    } catch (_: Exception) {
                    }
                }
            } finally {
                try {
                    pfd.close()
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        /** ~32 MB of decoded tiles — keeps a big visible window warm. */
        private const val MEMORY_KB = 32 * 1024
    }
}
