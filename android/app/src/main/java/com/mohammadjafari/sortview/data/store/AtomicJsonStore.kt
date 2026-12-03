package com.mohammadjafari.sortview.data.store

import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * P0.3 — the single base class for every new JSON store (rule R7 of
 * TODOLIST v2). Future stores (FolderSessionStore, UndoJournal,
 * integrity_ignore.json, android_prefs.json v2, ...) must sit on this
 * class so they all share the same durability contract:
 *
 * - **Atomic writes**: the payload goes to `<name>.tmp` in the SAME
 *   directory, is `fd.sync()`-ed, then `rename`d over the real file, so a
 *   kill mid-write can never leave a half-written JSON behind.
 * - **`schemaVersion` + `migrate`**: the store OWNS the `schemaVersion`
 *   field — it injects `currentSchemaVersion` on write and strips it
 *   before decoding `T`, so payload types stay free of version noise.
 *   Files on an older version are walked upward through `migrations`
 *   (keyed by the version being migrated FROM); a missing step simply
 *   attempts a lenient decode.
 * - **Concurrency**: one `ReentrantLock` serializes load/update/flush in
 *   a single process. `update {}` mutates the in-memory copy and marks
 *   the store dirty; `flush()` is the only disk writer.
 * - **Corrupt file recovery**: a file that fails to parse (or whose
 *   payload fails to decode) is RENAMED to `<name>.json.corrupt` — never
 *   deleted — and the store starts safely from `defaultFactory()`
 *   (rule R7: corrupt file -> *.corrupt + safe start from empty).
 *
 * Pure JVM (java.io/nio + kotlinx.serialization only): fully unit-testable
 * without Android. I/O happens on the caller's thread — stores built on
 * top of this class are responsible for calling it from Dispatchers.IO.
 */
class AtomicJsonStore<T : Any>(
    private val file: File,
    private val serializer: KSerializer<T>,
    private val defaultFactory: () -> T,
    private val currentSchemaVersion: Int = CURRENT_SCHEMA_VERSION,
    private val migrations: Map<Int, (JsonObject) -> JsonObject> = emptyMap(),
    private val json: Json = DEFAULT_JSON,
) {

    private val lock = ReentrantLock()
    private var cached: T? = null
    private var dirty = false

    /**
     * Returns the current state. First call reads the file from disk
     * (missing file -> `defaultFactory()`), later calls return the
     * in-memory copy made by [update]/[flush].
     */
    fun load(): T = lock.withLock { loadLocked() }

    /**
     * Applies [transform] to the in-memory state and marks the store
     * dirty WITHOUT touching the disk — this is what enables the ~500 ms
     * debounce pattern of P1.1. Returns the new state.
     */
    fun update(transform: (T) -> T): T = lock.withLock {
        val next = transform(loadLocked())
        cached = next
        dirty = true
        next
    }

    /**
     * Convenience for fire-and-forget writers (P0.4/P2.4 stores):
     * [update] + [flush] under one lock acquisition.
     */
    fun updateAndFlush(transform: (T) -> T): T = lock.withLock {
        val next = transform(loadLocked())
        cached = next
        dirty = true
        flushLocked()
        next
    }

    /**
     * Atomically persists the in-memory state if it is dirty (or if the
     * backing file does not exist yet). Returns true when bytes were
     * actually written. May throw IOException — call from Dispatchers.IO.
     */
    fun flush(): Boolean = lock.withLock { flushLocked() }

    // ------------------------------------------------------------------
    // internals — all called with [lock] held
    // ------------------------------------------------------------------

    private fun loadLocked(): T {
        cached?.let { return it }
        if (!file.exists()) {
            val fresh = defaultFactory()
            cached = fresh
            dirty = true
            return fresh
        }
        try {
            var doc = json.parseToJsonElement(file.readText()).jsonObject
            var version = versionOf(doc)
            while (version < currentSchemaVersion) {
                // Missing step = unknown legacy layout: try a lenient
                // decode instead of giving up (it may just work, since
                // ignoreUnknownKeys tolerates extra fields).
                val step = migrations[version] ?: break
                doc = step(doc)
                version++
            }
            val payload = JsonObject(
                doc.toMutableMap().apply { remove(SCHEMA_VERSION_KEY) },
            )
            val decoded = json.decodeFromJsonElement(serializer, payload)
            cached = decoded
            dirty = false
            return decoded
        } catch (e: SerializationException) {
            return recoverCorrupt(e)
        } catch (e: IllegalArgumentException) {
            // Non-object root (e.g. "[1,2]") throws IAE from jsonObject.
            return recoverCorrupt(e)
        }
    }

    private fun flushLocked(): Boolean {
        val value = cached ?: return false
        if (!dirty && file.exists()) return false
        val payload = json.encodeToJsonElement(serializer, value).jsonObject
        val doc = JsonObject(
            java.util.LinkedHashMap(payload).apply {
                put(SCHEMA_VERSION_KEY, JsonPrimitive(currentSchemaVersion))
            },
        )
        val bytes = doc.toString().encodeToByteArray()
        val tmp = File(file.parentFile, file.name + TMP_SUFFIX)
        file.parentFile?.mkdirs()
        FileOutputStream(tmp).use { out ->
            out.write(bytes)
            out.flush()
            out.fd.sync()
        }
        try {
            Files.move(
                tmp.toPath(),
                file.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            // Some filesystems (FAT/exFAT SD cards) have no atomic rename;
            // fall back to a plain replace — the tmp+fsync half of the
            // contract still holds.
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        dirty = false
        return true
    }

    private fun versionOf(doc: JsonObject): Int =
        (doc[SCHEMA_VERSION_KEY] as? JsonPrimitive)?.intOrNull ?: 0

    private fun recoverCorrupt(cause: Exception): T {
        quarantine(cause)
        val fresh = defaultFactory()
        cached = fresh
        dirty = true
        return fresh
    }

    /**
     * Best-effort rename of the broken file to `*.corrupt` (timestamped
     * if a previous `.corrupt` exists). NEVER deletes the bytes; if the
     * rename itself fails the broken file simply stays where it is.
     */
    private fun quarantine(cause: Exception) {
        try {
            val base = File(file.parentFile, file.name + CORRUPT_SUFFIX)
            val dest = if (base.exists()) {
                File(file.parentFile, "${file.name}$CORRUPT_SUFFIX.${System.currentTimeMillis()}")
            } else {
                base
            }
            file.renameTo(dest)
        } catch (_: Exception) {
            // Quarantine is best-effort; recovery (fresh default) must
            // never crash because of it.
        }
    }

    companion object {
        const val SCHEMA_VERSION_KEY = "schemaVersion"
        const val CORRUPT_SUFFIX = ".corrupt"
        const val TMP_SUFFIX = ".tmp"
        const val CURRENT_SCHEMA_VERSION = 1

        /**
         * Lenient on unknown keys (forward compatibility, mirrors the
         * FeedPrefs contract), explicit on defaults, compact output.
         */
        val DEFAULT_JSON: Json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }
}
