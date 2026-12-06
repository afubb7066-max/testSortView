package com.mohammadjafari.sortview.data

import android.content.ContentResolver
import android.net.Uri
import java.io.File
import java.io.IOException

/**
 * Thin Android SAF adapter over pure-JVM [CategorySetStore] (filesDir/category_sets).
 * Takes [filesDir] + [resolver] directly (zero Android `Context` dependency).
 */
class CategorySets(
    filesDir: File,
    private val resolver: ContentResolver,
) {
    private val store = CategorySetStore(File(filesDir, "category_sets"))

    fun save(name: String, categories: List<Category>): File = store.save(name, categories)

    fun list(): List<String> = store.list()

    fun read(fileName: String): List<Category> = store.read(fileName)

    /** export_category_set_to_file (main.py L2761-2769): {"name": "export", ...}. */
    fun exportTo(uri: Uri, categories: List<Category>) {
        val payload = store.encodeSet("export", categories)
        val out = resolver.openOutputStream(uri, "wt")
            ?: throw IOException("cannot open output stream: $uri")
        out.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
    }

    /** Bounded SAF import; the caller runs stream IO and JSON parsing off the main thread. */
    fun importFrom(uri: Uri): List<Category> {
        val stream = resolver.openInputStream(uri)
            ?: throw IOException("cannot open input stream: $uri")
        return stream.use(store::importSet)
    }
}
