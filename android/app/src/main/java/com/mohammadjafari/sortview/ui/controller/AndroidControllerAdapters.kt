package com.mohammadjafari.sortview.ui.controller

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.mohammadjafari.sortview.core.controller.AvatarImagePort
import com.mohammadjafari.sortview.core.controller.CategorySetsPort
import com.mohammadjafari.sortview.core.controller.ThumbPort
import com.mohammadjafari.sortview.core.model.Category
import com.mohammadjafari.sortview.data.CategorySets
import com.mohammadjafari.sortview.media.ThumbnailEngine
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Android SAF adapter for the platform-neutral category-set port. */
class CategorySetsStore(private val sets: CategorySets) : CategorySetsPort {
    override fun save(name: String, categories: List<Category>): File = sets.save(name, categories)
    override fun list(): List<String> = sets.list()
    override fun read(fileName: String): List<Category> = sets.read(fileName)
    override fun displayName(uri: String): String = Uri.parse(uri).lastPathSegment ?: uri
    override fun exportTo(uri: String, categories: List<Category>) = sets.exportTo(Uri.parse(uri), categories)
    override fun importFrom(uri: String): List<Category> = sets.importFrom(Uri.parse(uri))
}

/** Context-bound thumbnail engine adapter; Bitmap remains on the app side. */
class ThumbEnginePort(private val engine: ThumbnailEngine) : ThumbPort<Bitmap> {
    override fun invalidate() = engine.invalidate()

    override suspend fun thumbnailFor(path: String, ext: String, reqPx: Int): Bitmap? =
        engine.thumbnailFor(path, ext, reqPx)
}

/** SAF image decoder/encoder for private category-avatar copies. */
class AndroidAvatarImageAdapter(
    private val resolver: ContentResolver,
) : AvatarImagePort {
    override suspend fun saveScaledAvatar(sourceUri: String, destination: File, maxDimPx: Int): Boolean {
        val uri = Uri.parse(sourceUri)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("not an image")

        var sample = 1
        var width = bounds.outWidth
        var height = bounds.outHeight
        while (width / 2 >= maxDimPx && height / 2 >= maxDimPx) {
            sample *= 2
            width /= 2
            height /= 2
        }
        val source = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: throw IOException("cannot open the picked image")
        val cropped = centerCropSquare(source, maxDimPx)
        destination.parentFile?.mkdirs()
        FileOutputStream(destination).use { cropped.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        return true
    }

    private fun centerCropSquare(source: Bitmap, targetPx: Int): Bitmap {
        val shortSide = minOf(source.width, source.height)
        val scaled = if (shortSide > targetPx) {
            val factor = targetPx.toFloat() / shortSide
            Bitmap.createScaledBitmap(
                source,
                (source.width * factor).toInt().coerceAtLeast(1),
                (source.height * factor).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            source
        }
        val side = minOf(scaled.width, scaled.height)
        return Bitmap.createBitmap(
            scaled,
            (scaled.width - side) / 2,
            (scaled.height - side) / 2,
            side,
            side,
        )
    }
}
