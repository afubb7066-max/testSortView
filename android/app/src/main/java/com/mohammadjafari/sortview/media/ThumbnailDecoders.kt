package com.mohammadjafari.sortview.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream

/**
 * Archive-entry image extraction, sampled bitmap decode/downscale, and
 * atomic disk-cache helpers used by [ThumbnailEngine].
 */

/** Extracts and decodes the first image inside a zip/tar/gz/7z archive. */
internal suspend fun extractFirstArchiveImage(
    file: File,
    ext: String,
    cacheDir: File,
    reqPx: Int,
): Bitmap? = withContext(Dispatchers.IO) {
    var tmp: File? = null
    try {
        tmp = File.createTempFile("svthumb", ".bin", cacheDir)
        val found = when (ext) {
            "zip" -> copyFirstZipImage(file, tmp)
            "tar" -> copyFirstTarImage(file, tmp, gzip = false)
            "gz" -> copyFirstTarImage(file, tmp, gzip = true)
            "7z" -> copyFirstSevenZImage(file, tmp)
            else -> false
        }
        if (!found) return@withContext null
        decodeSampledBitmap(tmp, reqPx)
    } catch (_: Exception) {
        null
    } finally {
        tmp?.delete()
    }
}

private fun copyFirstZipImage(file: File, out: File): Boolean {
    ZipFile(file).use { zf ->
        val entries = zf.entries()
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            if (entry.isDirectory) continue
            if (!isArchiveImageName(entry.name)) continue
            val size = entry.size
            if (size <= 0 || size > MAX_ARCHIVE_IMAGE_BYTES) continue
            zf.getInputStream(entry).use { input ->
                if (!copyBounded(input, out, size)) return false
            }
            return true
        }
    }
    return false
}

private fun copyFirstTarImage(file: File, out: File, gzip: Boolean): Boolean {
    FileInputStream(file).use { fis ->
        val raw: InputStream = if (gzip) GZIPInputStream(fis) else fis
        val tin = TarArchiveInputStream(raw)
        try {
            while (true) {
                val entry = tin.nextTarEntry ?: break
                if (!entry.isFile) continue
                if (!isArchiveImageName(entry.name)) continue
                val size = entry.size
                if (size <= 0 || size > MAX_ARCHIVE_IMAGE_BYTES) continue
                if (!copyBounded(tin, out, size)) return false
                return true
            }
        } finally {
            try {
                tin.close()
            } catch (_: Exception) {
            }
        }
    }
    return false
}

private fun copyFirstSevenZImage(file: File, out: File): Boolean {
    val sz = SevenZFile(file)
    try {
        for (entry in sz.entries) {
            if (!isArchiveImageName(entry.name)) continue
            val size = entry.size
            if (size <= 0 || size > MAX_ARCHIVE_IMAGE_BYTES) continue
            val input = sz.getInputStream(entry) ?: continue
            input.use {
                if (!copyBounded(input, out, size)) return false
            }
            return true
        }
    } finally {
        try {
            sz.close()
        } catch (_: Exception) {
        }
    }
    return false
}

/** Copy at most [limit] bytes of [input] into [out]; returns false on overflow or empty read. */
private fun copyBounded(input: InputStream, out: File, limit: Long): Boolean {
    FileOutputStream(out).use { fos ->
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > limit) {
                fos.close()
                out.delete()
                return false
            }
            fos.write(buf, 0, n)
        }
        fos.flush()
        return total > 0
    }
}

private fun isArchiveImageName(name: String): Boolean {
    val base = name.substringAfterLast('/').substringAfterLast('\\')
    val ext = base.substringAfterLast('.', "").lowercase()
    return ext in IMAGE_EXTS
}

/** Cache key composition: canonical path | mtime | size | requested size | tag. */
internal fun thumbCacheKey(file: File, reqPx: Int): String {
    val src = try {
        "${file.canonicalPath}|${file.lastModified()}|${file.length()}|$reqPx|android-v1"
    } catch (_: Exception) {
        "$file|$reqPx|android-v1"
    }
    val digest = MessageDigest.getInstance("SHA-1").digest(src.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
}

/** Atomic PNG cache write via temp file + flush + fsync + rename. */
internal fun writeThumbCacheSafely(target: File, bitmap: Bitmap) {
    var tmp: File? = null
    try {
        tmp = File(target.parentFile, target.name + ".tmp" + System.nanoTime())
        FileOutputStream(tmp).use { fos ->
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)) {
                throw IOException("PNG compress failed")
            }
            fos.flush()
            fos.fd.sync()
        }
        if (!tmp.renameTo(target)) tmp.delete()
    } catch (_: Exception) {
        tmp?.delete()
    }
}

/** Two-pass bounds + sampled bitmap decode scaled to fit [reqPx]. */
internal fun decodeSampledBitmap(file: File, reqPx: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val opts = BitmapFactory.Options().apply {
        inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, reqPx * 2)
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
    return downscaleBitmap(decoded, reqPx)
}

private fun computeSampleSize(width: Int, height: Int, target: Int): Int {
    var sample = 1
    var maxSide = maxOf(width, height)
    while (maxSide > target) {
        maxSide /= 2
        sample *= 2
    }
    return sample
}

/** Scales [src] down to fit inside a `[reqPx] x [reqPx]` square, keeping aspect ratio. */
internal fun downscaleBitmap(src: Bitmap, reqPx: Int): Bitmap {
    val maxSide = maxOf(src.width, src.height)
    if (maxSide <= reqPx) return src
    val scale = reqPx.toFloat() / maxSide
    val w = (src.width * scale).toInt().coerceAtLeast(1)
    val h = (src.height * scale).toInt().coerceAtLeast(1)
    val out = Bitmap.createScaledBitmap(src, w, h, true)
    if (out !== src) src.recycle()
    return out
}
