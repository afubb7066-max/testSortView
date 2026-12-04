package com.mohammadjafari.sortview.data

import com.mohammadjafari.sortview.core.model.normalizeCategories
import com.mohammadjafari.sortview.fs.Paths
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Pure-JVM file persistence and JSON codec for desktop-compatible category sets
 * (compatibility contract #3): `{"name": "...", "categories": [{"name": "...", "path": "..."}]}`.
 */
class CategorySetStore(private val dir: File) {

    private val json = Json { prettyPrint = true }

    /** save_category_set (main.py L2728-2736): safe_filename_stem(name) + ".json". */
    fun save(name: String, categories: List<Category>): File {
        val clean = name.trim()
        dir.mkdirs()
        val fp = File(dir, Paths.safeFilenameStem(clean) + ".json")
        writeSetFile(fp, clean, categories)
        return fp
    }

    /** load_category_set list step (main.py L2739): sorted by name.lowercase(). */
    fun list(): List<String> =
        (dir.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: emptyArray())
            .map { it.name }
            .sortedBy { it.lowercase() }

    /** Parse a saved set: normalizeCategories decides validity. */
    fun read(fileName: String): List<Category> =
        parseSet(File(dir, fileName).readText(Charsets.UTF_8))

    fun encodeSet(name: String, categories: List<Category>): String =
        json.encodeToString(JsonObject.serializer(), buildSetJson(name, categories))

    fun parseSet(text: String): List<Category> {
        val obj = Json.parseToJsonElement(text) as? JsonObject
            ?: throw IOException("not a JSON object")
        return normalizeCategories(categoriesOf(obj))
    }

    private fun categoriesOf(obj: JsonObject): List<Category> =
        (obj["categories"] as? JsonArray)?.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val n = (o["name"] as? JsonPrimitive)?.content ?: ""
            val p = (o["path"] as? JsonPrimitive)?.content ?: ""
            Category(n, p)
        } ?: emptyList()

    private fun buildSetJson(name: String, categories: List<Category>): JsonObject =
        buildJsonObject {
            put("name", name)
            put("categories", buildJsonArray {
                normalizeCategories(categories).forEach { c ->
                    add(buildJsonObject {
                        put("name", c.name)
                        put("path", c.path)
                    })
                }
            })
        }

    /** Atomic write: tmp + fsync + rename. */
    private fun writeSetFile(fp: File, name: String, categories: List<Category>) {
        val payload = encodeSet(name, categories)
        val tmp = File(fp.parentFile, fp.name + ".tmp")
        FileOutputStream(tmp).use { fos ->
            fos.write(payload.toByteArray(Charsets.UTF_8))
            fos.flush()
            fos.fd.sync()
        }
        if (!tmp.renameTo(fp)) {
            fp.delete()
            if (!tmp.renameTo(fp)) tmp.delete()
        }
    }
}
