package com.mohammadjafari.sortview.fs

import java.io.File
import java.io.IOException
import java.math.BigInteger
import java.nio.file.Files
import java.nio.file.LinkOption

/**
 * Pure path / naming helpers — behavioral ports of the desktop helpers in
 * desktop/main.py (upstream v1.10.3):
 *   normalize_categories L1314, safe_filename_stem L1335,
 *   unique_destination  L1340, same_path            L1353,
 *   natural_key         L1304, file_size_text       L1378.
 * These helpers are the compatibility contract: the Android port must never
 * overwrite a file and must use the exact desktop naming pattern.
 */
object Paths {

    /**
     * Android/data and Android/obb are kernel-locked on Android 11+ for every
     * non-root app; pure path check shared by [PickerListing] and StorageVolumes.
     */
    fun isOsLockedDir(dir: File): Boolean {
        val p = dir.absolutePath.trimEnd('/').lowercase()
        val parts = p.split('/')
        val idx = parts.indexOfLast { it == "android" }
        if (idx < 0 || idx + 1 >= parts.size) return false
        return parts[idx + 1] == "data" || parts[idx + 1] == "obb"
    }

    /** Same chunking as the desktop (TRANSFER_CHUNK_SIZE, main.py L330): 2 MiB. */
    const val TRANSFER_CHUNK_SIZE: Int = 2 * 1024 * 1024

    /** Desktop default thumbnail size (DEFAULT_THUMB, main.py L317). */
    const val DEFAULT_THUMB: Int = 168

    /**
     * Port of the stem/suffix rules behind Path.stem / Path.suffix:
     * "a.b.c" -> ("a.b", ".c"); ".profile" -> (".profile", ""); "name" -> ("name", "").
     */
    fun splitName(name: String): Pair<String, String> {
        val idx = name.lastIndexOf('.')
        return if (idx <= 0) name to "" else name.substring(0, idx) to name.substring(idx)
    }

    /**
     * Port of unique_destination (main.py L1340). Never returns an existing
     * path; duplicates become "stem (1).ext", "stem (2).ext", ... A reserved
     * set lets the caller hold names for in-flight transfers.
     */
    fun uniqueDestination(base: File, reserved: Set<String> = emptySet()): File {
        val parent = base.parentFile
        val (stem, suffix) = splitName(base.name)
        var candidate = base
        var i = 1
        while (Files.exists(candidate.toPath(), LinkOption.NOFOLLOW_LINKS) || candidate.absolutePath in reserved) {
            candidate = File(parent, "$stem ($i)$suffix")
            i++
        }
        return candidate
    }

    /** Port of same_path (main.py L1353): canonical path comparison. */
    fun samePath(a: File?, b: File?): Boolean {
        if (a == null || b == null) return false
        return try {
            a.canonicalPath == b.canonicalPath
        } catch (_: Exception) {
            a.absolutePath == b.absolutePath
        }
    }

    /** Canonical path spelling used by category-keyed Android preferences. */
    fun normalizedPath(path: String): String {
        val trimmed = path.trim()
        if (trimmed.isEmpty()) return ""
        val file = File(trimmed)
        return try {
            file.canonicalPath
        } catch (_: Exception) {
            file.absoluteFile.toPath().normalize().toString()
        }
    }

    /**
     * v1.3.1: true when [file] belongs to [root] — a direct child, or at
     * any depth when [recursive]. Pure parent-chain walking (no stat), so
     * it is safe to call on the UI thread and JVM-testable. The root
     * itself is NOT inside the root; siblings and unrelated trees fail.
     */
    fun isInsideFolder(root: File, file: File, recursive: Boolean): Boolean {
        if (samePath(root, file)) return false
        val parent = file.parentFile ?: return false
        if (!recursive) return samePath(parent, root)
        var dir: File = parent
        while (true) {
            if (samePath(dir, root)) return true
            dir = dir.parentFile ?: return false
        }
    }

    /**
     * v1.3.1: a cheap fingerprint of [dir]'s TOP LEVEL for the silent
     * ON_RESUME sync — the sorted entry names joined with "\n", nothing
     * else. One readdir total: no per-entry stat, no lastModified read
     * (a FUSE stat per entry is exactly the cost v1.3.1 removed from the
     * scanner). The names alone catch every externally visible add,
     * delete and rename at the top level; a file/directory swap under the same
     * name is missed, but the extension-table scanner misses it too, so
     * the fingerprint stays consistent with what a rescan would produce.
     *
     * Returns null when [dir] is not a readable directory — callers treat
     * null as "unknown, do nothing" (a vanished folder must surface its
     * error through a user action, not a background rescan).
     */
    fun topLevelFingerprint(dir: File): String? {
        val entries = try {
            dir.listFiles() ?: return null
        } catch (_: Exception) {
            return null
        }
        if (entries.isEmpty()) return ""
        val names = arrayOfNulls<String>(entries.size)
        for (i in entries.indices) names[i] = entries[i].name
        names.sort()
        return names.joinToString("\n")
    }

    /**
     * Port of safe_filename_stem (main.py L1335): keep letters/digits and
     * " _-." (Unicode aware, like Python's str.isalnum); else a timestamp.
     */
    fun safeFilenameStem(stem: String): String {
        val cleaned = stem.filter { it.isLetterOrDigit() || it == ' ' || it == '_' || it == '-' || it == '.' }.trim()
        return cleaned.ifEmpty { (System.currentTimeMillis() / 1000).toString() }
    }

    /**
     * Port of natural_key (main.py L1304): digits compare as numbers, text
     * lowercased. Digit chunks become [BigInteger]: desktop Python int is
     * unbounded, but Int conversion threw NumberFormatException on digit
     * runs of 10+ digits (millisecond timestamps like "1700000000000.jpg")
     * and — swallowed by the scan's generic catch — blanked the whole
     * folder into "scan failed".
     */
    fun naturalKey(text: String): List<Any> {
        val parts = mutableListOf<Any>()
        var last = 0
        for (m in digits.findAll(text)) {
            if (m.range.first > last) parts.add(text.substring(last, m.range.first).lowercase())
            parts.add(BigInteger(m.value))
            last = m.range.last + 1
        }
        if (last < text.length) parts.add(text.substring(last).lowercase())
        return parts
    }

    /** Stable lexicographic comparison over naturalKey (desktop sort "Name" mode). */
    fun compareNatural(a: String, b: String): Int {
        val ka = naturalKey(a)
        val kb = naturalKey(b)
        val n = minOf(ka.size, kb.size)
        for (i in 0 until n) {
            val x = ka[i]
            val y = kb[i]
            val c = when {
                x is BigInteger && y is BigInteger -> x.compareTo(y)
                x is String && y is String -> x.compareTo(y)
                else -> x.toString().compareTo(y.toString())
            }
            if (c != 0) return c
        }
        return ka.size - kb.size
    }

    /** Port of file_size_text (main.py L1378): "1.2 MB" style human sizes. */
    fun fileSizeText(bytes: Long): String {
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var f = bytes.toFloat()
        for (u in units) {
            if (f < 1024f || u == units[units.size - 1]) {
                return if (u == "B") "${f.toInt()} B" else String.format("%.1f %s", f, u)
            }
            f /= 1024f
        }
        return ""
    }

    /**
     * Port of force_unlink (main.py L1360): retry the delete after clearing
     * the write protection; every other failure propagates to the caller so
     * the transfer is reported as failed and the source survives.
     */
    fun forceUnlink(f: File) {
        if (f.delete()) return
        try {
            f.setWritable(true)
        } catch (_: Exception) {
        }
        if (!f.delete()) {
            throw IOException("cannot delete: ${f.absolutePath}")
        }
    }

    /**
     * v1.4.0: true when both paths live inside the SAME storage volume
     * (/storage/emulated/<n>/… for the shared internal emulation, or
     * /storage/<UUID>/… for an SD card / USB-OTG drive). The transfer
     * engine uses it to allow the instant non-atomic rename retry INSIDE
     * one volume (FUSE/exFAT/FAT32 rejects ATOMIC_MOVE) while cross-volume
     * pairs (internal ↔ SD) keep the verified copy path — rename(2) can
     * never cross a mount point, so a plain move retry there would turn
     * into an unverified copy+delete.
     */
    fun sameStorageVolume(a: File, b: File): Boolean {
        return try {
            storageVolumeId(a) == storageVolumeId(b)
        } catch (_: Exception) {
            false
        }
    }

    /** Stable per-volume identity of a path, shared by transfers and folder sessions. */
    fun storageVolumeId(f: File): String {
        val canon = f.canonicalFile.absolutePath.trimEnd('/')
        val parts = canon.split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return "/"
        if (parts[0] == "storage" && parts.size >= 2) {
            // /storage/emulated/<n>/… is ONE shared volume (the internal
            // emulation view every app sees); /storage/<UUID>/… is a
            // removable volume addressed by its FAT volume UUID.
            // /sdcard & friends are symlinks — canonicalFile above has
            // already resolved them into one of the two shapes.
            return if (parts[1] == "emulated") {
                if (parts.size >= 3) "storage/emulated/${parts[2]}" else "storage/emulated"
            } else {
                "storage/${parts[1]}"
            }
        }
        // Outside /storage: the first segment (e.g. /data) — the app's
        // transfers never live there, the comparison stays total anyway.
        return parts[0]
    }

    private val digits = Regex("\\d+")
}
