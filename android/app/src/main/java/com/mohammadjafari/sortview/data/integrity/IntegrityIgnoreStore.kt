package com.mohammadjafari.sortview.data.integrity

import com.mohammadjafari.sortview.data.store.AtomicJsonStore
import com.mohammadjafari.sortview.media.probe.IgnoreLookup
import java.io.File
import kotlinx.serialization.Serializable

@Serializable
internal data class IntegrityIgnoreDoc(
    val ignored: List<String> = emptyList(),
)

/**
 * Persistent "It's fine — ignore" store for the Corrupt File Scanner (S25).
 *
 * Built directly on [AtomicJsonStore] (`filesDir/integrity_ignore.json`).
 * Keys include `canonicalPath|size|mtime`, so if an ignored file is modified
 * or truncated later, it is re-evaluated cleanly.
 */
class IntegrityIgnoreStore(
    storeFile: File,
) : IgnoreLookup {
    private val store = AtomicJsonStore(
        file = storeFile,
        serializer = IntegrityIgnoreDoc.serializer(),
        defaultFactory = { IntegrityIgnoreDoc() },
        currentSchemaVersion = 1,
    )

    fun signatureFor(file: File): String {
        val canonical = runCatching { file.canonicalPath }.getOrElse { file.absolutePath }
        return signatureFor(canonical, file.length(), file.lastModified())
    }

    fun signatureFor(canonicalPath: String, size: Long, mtime: Long): String =
        "$canonicalPath|$size|$mtime"

    override fun isIgnored(file: File): Boolean =
        signatureFor(file) in store.load().ignored

    fun isIgnored(canonicalPath: String, size: Long, mtime: Long): Boolean =
        signatureFor(canonicalPath, size, mtime) in store.load().ignored

    fun ignore(file: File) {
        val key = signatureFor(file)
        runCatching {
            store.updateAndFlush { doc ->
                if (key in doc.ignored) doc else doc.copy(ignored = doc.ignored + key)
            }
        }
    }

    fun ignore(canonicalPath: String, size: Long, mtime: Long) {
        val key = signatureFor(canonicalPath, size, mtime)
        runCatching {
            store.updateAndFlush { doc ->
                if (key in doc.ignored) doc else doc.copy(ignored = doc.ignored + key)
            }
        }
    }

    fun unignore(canonicalPath: String, size: Long, mtime: Long) {
        val key = signatureFor(canonicalPath, size, mtime)
        runCatching {
            store.updateAndFlush { doc ->
                if (key !in doc.ignored) doc else doc.copy(ignored = doc.ignored - key)
            }
        }
    }

    fun count(): Int = store.load().ignored.size

    fun clearAll() {
        runCatching { store.updateAndFlush { IntegrityIgnoreDoc() } }
    }
}
