package com.mohammadjafari.sortview.scan

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * v1.5.2: disk-backed cache of the LAST completed scan listing.
 *
 * The v1.3.1 folder fingerprint ([com.mohammadjafari.sortview.fs.Paths.topLevelFingerprint])
 * lives in RAM only: returning from the background reuses it, but once
 * Android kills the process the next cold start always ran a full
 * FolderScanner pass and blanked the grid/feed first. This cache persists
 * that listing in its app-private scan directory (Android wires it to
 * persistent no-backup storage) so a cold start can show the folder with
 * NO scan at all:
 *
 *  - fresh (every recorded folder stamp unchanged) → the cached list is
 *    shown immediately and nothing else happens;
 *  - stale (a file was added/removed/renamed OUTSIDE the app since the
 *    last scan — a download, the camera, a file manager) → the cached list
 *    still appears immediately, then one silent rescan settles it — never
 *    a blank screen;
 *  - no cache (first open, a corrupt entry, different scan parameters) →
 *    the normal scan, exactly like every release before v1.5.2.
 *
 * Validation cost is ONE light readdir per recorded FOLDER, never per
 * file: the stamps are name fingerprints (sorted entry names, hashed —
 * [collectStamps]) of the scan root and of every folder that is the direct
 * parent of a listed file. A folder's entry set changes exactly when a
 * direct name is added, removed or renamed, so name-level changes anywhere
 * the stamps cover are always detected — the same primitive the app has
 * trusted for the ON_RESUME check since v1.3.1. Timestamps are NOT used:
 * directory mtime granularity is 1 ms on ext4 and a full 2 s on FAT32 SD
 * cards, so a stat-based stamp would silently miss changes made in the
 * same tick. File CONTENT changes are not tracked (a same-named file with
 * new bytes is fresh — the row streams live content anyway); deliberate
 * limit, identical to v1.3.1: a subfolder created outside the app inside
 * an unstamped (file-less) folder is found by the next explicit refresh,
 * not by validation.
 *
 * Persistence details:
 *  - one binary entry per scan root, named by a SHA-256 of the root path
 *    (hostile path characters can never touch the file system); the scan
 *    parameters (recursive flag + extension filter) are stored INSIDE and
 *    compared on load, so the entry always describes exactly what the user
 *    is looking at;
 *  - file paths are carried by `writeUTF`/`readUTF` (every character
 *    round-trips byte-exactly — tab/newline/unicode names); stamps are
 *    length-prefixed path + 8-byte name-hash pairs (no 64 KB writeUTF cap
 *    — a folder with tens of thousands of entries still fits);
 *  - writes go to a unique temp file and rename into place, so a killed
 *    process can never leave a half-written entry; a corrupt or truncated
 *    entry ALWAYS misses (and is deleted on sight) — the cache is a pure
 *    optimization and every failure mode falls back to the normal scan;
 *  - optional per-file metadata is captured only when a sorting/filtering
 *    feature requests it; version-1 listings still load with an empty metadata
 *    map, while version 2 persists canonical identity, size, and mtime;
 *  - at most [MAX_ENTRIES] roots are kept; saving a sixth evicts the
 *    least-recently-written entry (LRU by file mtime).
 *
 * Pure JVM: no Android imports — [ScanCacheTest] runs it against real
 * temporary directories.
 */
class ScanCache(private val dir: File) {

    /** One cached listing. [files] holds absolute paths in scan order. */
    data class CachedScan(
        val rootPath: String,
        val includeSubfolders: Boolean,
        val filterText: String,
        val files: List<String>,
        /** folder path → 64-bit hash of the folder's sorted entry names. */
        val stamps: Map<String, Long>,
        /** source listing path → lazily captured metadata; validate with [FileMeta.matchesOnDisk] before reuse. */
        val fileMetadata: Map<String, FileMeta> = emptyMap(),
    ) {
        /**
         * One readdir per recorded folder — never per file (the v1.5.2
         * contract). A folder that vanished, turned into a file, gained,
         * lost or renamed any direct entry makes the whole entry stale:
         * the cached list no longer matches disk at name level. Never
         * throws — a probe error is reported as stale, which is always
         * the safe direction (it costs one silent rescan, never a wrong
         * list).
         */
        fun isFresh(): Boolean {
            for ((path, stamp) in stamps) {
                if (ScanCache.namesFingerprint(File(path)) != stamp) return false
            }
            return true
        }
    }

    /**
     * Load the entry for [root] — or null when there is none, the saved
     * scan parameters differ from [includeSubfolders]/[filterText], or the
     * file is corrupt/truncated (a half-written or garbage entry always
     * misses; it is removed on sight so future loads fail fast).
     */
    fun load(root: File, includeSubfolders: Boolean, filterText: String): CachedScan? {
        val f = entryFile(dir, root)
        if (!f.isFile) return null
        try {
            DataInputStream(FileInputStream(f).buffered()).use { input ->
                if (input.readInt() != MAGIC) throw java.io.IOException("bad magic")
                val version = input.readUnsignedByte()
                if (version !in MIN_VERSION..VERSION) throw java.io.IOException("bad version")
                val rootPath = input.readUTF()
                val sub = input.readBoolean()
                val filter = input.readUTF()
                if (rootPath != root.path || sub != includeSubfolders || filter != filterText) {
                    return null
                }
                val nFiles = input.readInt()
                if (nFiles < 0 || nFiles > MAX_FILES) throw java.io.IOException("bad file count")
                val files = ArrayList<String>(nFiles.coerceAtMost(1_024))
                repeat(nFiles) { files.add(input.readUTF()) }
                val nStamps = input.readInt()
                if (nStamps < 0 || nStamps > MAX_FILES) throw java.io.IOException("bad stamp count")
                val stamps = HashMap<String, Long>(nStamps.coerceAtMost(1_024))
                repeat(nStamps) {
                    val p = input.readUTF()
                    val m = input.readLong()
                    stamps[p] = m
                }
                val fileMetadata = if (version >= FILE_METADATA_VERSION) {
                    val nMetadata = input.readInt()
                    if (nMetadata < 0 || nMetadata > nFiles || nMetadata > MAX_FILES) {
                        throw java.io.IOException("bad metadata count")
                    }
                    val listedPaths = files.toHashSet()
                    HashMap<String, FileMeta>(nMetadata.coerceAtMost(1_024)).apply {
                        repeat(nMetadata) {
                            val path = input.readUTF()
                            if (path !in listedPaths) throw java.io.IOException("metadata path not listed")
                            val canonicalPath = input.readUTF()
                            val sizeBytes = input.readLong()
                            val lastModifiedMillis = input.readLong()
                            if (put(path, FileMeta(canonicalPath, sizeBytes, lastModifiedMillis)) != null) {
                                throw java.io.IOException("duplicate metadata path")
                            }
                        }
                    }
                } else {
                    emptyMap()
                }
                return CachedScan(rootPath, sub, filter, files, stamps, fileMetadata)
            }
        } catch (_: Exception) {
            // Corrupt / truncated / garbage — drop the entry; the caller
            // falls back to a normal scan and the next save rewrites it.
            try {
                f.delete()
            } catch (_: Exception) {
            }
            return null
        }
    }

    /**
     * Persist one completed listing. [stamps] must come from
     * [collectStamps] (or an equivalent read of the CURRENT disk state —
     * the SortViewModel restamp path relies on that). Never throws: any
     * I/O failure silently skips the write and the next scan tries again.
     */
    fun save(
        root: File,
        includeSubfolders: Boolean,
        filterText: String,
        files: List<String>,
        stamps: Map<String, Long>,
        fileMetadata: Map<String, FileMeta> = emptyMap(),
    ) {
        try {
            val listedPaths = if (fileMetadata.isEmpty()) emptySet() else files.toHashSet()
            val metadataToSave = fileMetadata.filterKeys { it in listedPaths }
            if (metadataToSave.size > MAX_FILES) return
            dir.mkdirs()
            // Unique temp name: two concurrent writers (a finishing scan
            // and the 1.5 s restamp both live on Dispatchers.IO threads)
            // never share a half-written file; the last rename wins.
            val tmp = File(dir, entryName(root) + "." + System.nanoTime() + TMP_SUFFIX)
            DataOutputStream(FileOutputStream(tmp).buffered()).use { out ->
                out.writeInt(MAGIC)
                out.writeByte(VERSION)
                out.writeUTF(root.path)
                out.writeBoolean(includeSubfolders)
                out.writeUTF(filterText)
                out.writeInt(files.size)
                for (p in files) out.writeUTF(p)
                out.writeInt(stamps.size)
                for ((p, m) in stamps) {
                    out.writeUTF(p)
                    out.writeLong(m)
                }
                out.writeInt(metadataToSave.size)
                for ((path, meta) in metadataToSave.toSortedMap()) {
                    out.writeUTF(path)
                    out.writeUTF(meta.canonicalPath)
                    out.writeLong(meta.sizeBytes)
                    out.writeLong(meta.lastModifiedMillis)
                }
            }
            val target = entryFile(dir, root)
            if (target.exists() && !target.delete()) {
                tmp.delete()
                return
            }
            if (!tmp.renameTo(target)) {
                // Rare (same-dir rename only fails on a vanished dir) —
                // fall back to a stream copy so the entry still lands.
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            enforceCap()
        } catch (_: Exception) {
            // The cache is an optimization — never fatal.
        }
    }

    /** Drop the entry for [root] (best effort). */
    fun remove(root: File) {
        try {
            entryFile(dir, root).delete()
        } catch (_: Exception) {
        }
    }

    /**
     * Best-effort one-time migration of completed entries from an older
     * cache directory. Only recognized `.scan` entries are copied; writes
     * land through a temp file so an interrupted migration remains a miss,
     * never a half-readable listing. Existing destination entries win.
     */
    fun importEntriesFrom(sourceDir: File) {
        val source = try {
            sourceDir.canonicalFile
        } catch (_: Exception) {
            sourceDir.absoluteFile
        }
        val destination = try {
            dir.canonicalFile
        } catch (_: Exception) {
            dir.absoluteFile
        }
        if (source == destination || !source.isDirectory) return
        val entries = try {
            source.listFiles()?.filter { f ->
                f.isFile && f.name.startsWith("scan_") && f.name.endsWith(ENTRY_SUFFIX)
            } ?: return
        } catch (_: Exception) {
            return
        }
        if (entries.isEmpty()) return
        try {
            dir.mkdirs()
            for (entry in entries) {
                val target = File(dir, entry.name)
                if (target.exists()) continue
                val tmp = File(dir, entry.name + "." + System.nanoTime() + TMP_SUFFIX)
                try {
                    entry.copyTo(tmp, overwrite = false)
                    if (!tmp.renameTo(target) && !target.exists()) {
                        tmp.copyTo(target, overwrite = false)
                    }
                } catch (_: Exception) {
                    // Import is an optimization. A later ordinary scan
                    // recreates anything that could not be migrated.
                } finally {
                    try {
                        tmp.delete()
                    } catch (_: Exception) {
                    }
                }
            }
            enforceCap()
        } catch (_: Exception) {
        }
    }

    /**
     * LRU by file mtime: after writing, keep only the newest
     * [MAX_ENTRIES] entries; crash leftovers (.tmp older than a minute)
     * are swept too.
     */
    private fun enforceCap() {
        val now = System.currentTimeMillis()
        val all = dir.listFiles() ?: return
        for (f in all) {
            if (f.isFile && f.name.endsWith(TMP_SUFFIX) && now - f.lastModified() > TMP_SWEEP_MS) {
                try {
                    f.delete()
                } catch (_: Exception) {
                }
            }
        }
        val entries = all.filter { f -> f.isFile && f.name.endsWith(ENTRY_SUFFIX) }
        if (entries.size <= MAX_ENTRIES) return
        entries.sortedBy { it.lastModified() }
            .take(entries.size - MAX_ENTRIES)
            .forEach { f ->
                try {
                    f.delete()
                } catch (_: Exception) {
                }
            }
    }

    companion object {

        /** Maximum cached roots (LRU — [enforceCap]). */
        const val MAX_ENTRIES = 5

        /** The 1.5 s debounce of the post-transfer / post-undo restamp. */
        const val RESTAMP_DELAY_MS = 1_500L

        /** Sanity cap on stored list/stamp counts (corrupt-entry guard). */
        const val MAX_FILES = 1_000_000

        private const val MAGIC = 0x53565343 // "SVSC" — SortView ScanCache
        private const val MIN_VERSION = 1
        private const val FILE_METADATA_VERSION = 2
        private const val VERSION = FILE_METADATA_VERSION
        private const val ENTRY_SUFFIX = ".scan"
        private const val TMP_SUFFIX = ".tmp"
        private const val TMP_SWEEP_MS = 60_000L

        /** Stable, file-system-safe entry name for a scan root. */
        fun entryName(root: File): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(root.path.toByteArray(Charsets.UTF_8))
            val hex = digest.joinToString("") { "%02x".format(it) }
            return "scan_" + hex.take(24)
        }

        /** The entry file for [root] inside [dir] (public for the tests). */
        fun entryFile(dir: File, root: File): File = File(dir, entryName(root) + ENTRY_SUFFIX)

        /**
         * The folder stamps for a completed listing: the scan root plus
         * every folder that is the direct parent of a listed file, each
         * probed once ([namesFingerprint]). Folders that are missing or
         * unreadable are skipped — [CachedScan.isFresh] treats a
         * later-vanished folder as stale (the safe direction).
         */
        fun collectStamps(root: File, files: List<String>): Map<String, Long> {
            val out = HashMap<String, Long>()
            fun stamp(d: File?) {
                if (d == null) return
                val fp = namesFingerprint(d) ?: return
                out[d.path] = fp
            }
            stamp(root)
            for (p in files) stamp(File(p).parentFile)
            return out
        }

        /**
         * 64-bit fingerprint of a directory's sorted entry names — the
         * disk twin of the v1.3.1 RAM fingerprint (Paths.topLevelFingerprint):
         * one readdir, no stats, entries compared by name only. Null when
         * the path is not a readable directory (vanished, now a file, or
         * permission-denied) — callers treat null as "stale".
         */
        fun namesFingerprint(dir: File): Long? {
            val entries = try {
                dir.listFiles() ?: return null
            } catch (_: Exception) {
                return null
            }
            val names = arrayOfNulls<String>(entries.size)
            for (i in entries.indices) names[i] = entries[i].name
            names.sort()
            val sb = StringBuilder()
            for (n in names) sb.append(n).append('\n')
            val digest = MessageDigest.getInstance("SHA-256").digest(sb.toString().toByteArray(Charsets.UTF_8))
            var h = 0L
            for (i in 0 until 8) h = (h shl 8) or (digest[i].toInt() and 0xFF).toLong()
            return h
        }
    }
}
