package com.mohammadjafari.sortview.data

import com.mohammadjafari.sortview.core.model.normalizeCategories
import com.mohammadjafari.sortview.fs.Paths
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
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

    companion object {
        /** Hard limit for SAF import payloads, measured in bytes before UTF-8 decoding. */
        const val MAX_IMPORT_BYTES = 1_048_576

        /** Hard limit for raw `categories` array entries, before normalization. */
        const val MAX_IMPORT_CATEGORIES = 10_000

        private const val IMPORT_READ_BUFFER_SIZE = 8 * 1024
    }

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

    fun parseSet(text: String): List<Category> = parseSet(text, maxEntries = null)

    /** Bounded SAF import: read at most the byte limit, then cap raw entries before normalization. */
    fun importSet(input: InputStream): List<Category> {
        val text = readImportBytes(input).toString(Charsets.UTF_8)
        return parseSet(text, maxEntries = MAX_IMPORT_CATEGORIES)
    }

    private fun parseSet(text: String, maxEntries: Int?): List<Category> {
        val obj = Json.parseToJsonElement(text) as? JsonObject
            ?: throw IOException("not a JSON object")
        return normalizeCategories(categoriesOf(obj, maxEntries))
    }

    private fun categoriesOf(obj: JsonObject, maxEntries: Int?): List<Category> {
        val entries = obj["categories"] as? JsonArray ?: return emptyList()
        if (maxEntries != null && entries.size > maxEntries) {
            throw IOException("category set exceeds $maxEntries entries")
        }
        return entries.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val n = (o["name"] as? JsonPrimitive)?.content ?: ""
            val p = (o["path"] as? JsonPrimitive)?.content ?: ""
            Category(n, p)
        }
    }

    private fun readImportBytes(input: InputStream): ByteArray {
        val output = ByteArrayOutputStream(minOf(MAX_IMPORT_BYTES, IMPORT_READ_BUFFER_SIZE))
        val buffer = ByteArray(IMPORT_READ_BUFFER_SIZE)
        var total = 0
        while (true) {
            val requested = minOf(buffer.size, MAX_IMPORT_BYTES - total + 1)
            val count = input.read(buffer, 0, requested)
            when {
                count < 0 -> return output.toByteArray()
                count == 0 -> {
                    val next = input.read()
                    if (next < 0) return output.toByteArray()
                    if (total == MAX_IMPORT_BYTES) throw importTooLarge()
                    output.write(next)
                    total++
                }
                count > MAX_IMPORT_BYTES - total -> throw importTooLarge()
                else -> {
                    output.write(buffer, 0, count)
                    total += count
                }
            }
        }
    }

    private fun importTooLarge() = IOException("category set exceeds $MAX_IMPORT_BYTES bytes")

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
