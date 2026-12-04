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

    /** import_category_set_from_file (main.py L2771-2781): read + normalize. */
    fun importFrom(uri: Uri): List<Category> {
        val text = resolver.openInputStream(uri)?.use { stream ->
            stream.readBytes().toString(Charsets.UTF_8)
        } ?: throw IOException("cannot open input stream: $uri")
        return store.parseSet(text)
    }
}
