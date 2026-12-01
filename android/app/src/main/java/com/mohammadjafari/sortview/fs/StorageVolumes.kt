package com.mohammadjafari.sortview.fs

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import java.io.File

/**
 * v1.5.0: storage-volume discovery for the graphical folder picker
 * (ui/StoragePickerScreen.kt — the v1.5.1 full-screen picker).
 *
 * The Android 11+ system picker (DocumentsUI) hard-blocks the storage
 * roots, Download and the first-level folders with its "for your privacy"
 * message — regardless of MANAGE_EXTERNAL_STORAGE. Because the app DOES
 * hold MANAGE_EXTERNAL_STORAGE, the in-app browser can simply work with
 * plain java.io.File on every real mount point. This helper produces that
 * mount-point list:
 *
 *  - API 30+: StorageManager.storageVolumes — volume.directory is the real
 *    mount point, volume.isPrimary / volume.isRemovable classify it;
 *  - API 26–29: Environment.getExternalStorageDirectory() + the roots
 *    derived from getExternalFilesDirs(null) (trimming the
 *    <root>/Android/data/<pkg>/files suffix — the same walk
 *    TreeUriResolver does) plus a direct probe of the /storage/
 *    directory for the mounted-but-not-listed cases;
 *  - dedupe by canonical path (the probe and the files-dir walk hit the
 *    same physical volume several times).
 *
 * Classification + dedupe are pure and JVM-testable: the device-side
 * discovery only feeds [File]s and removability flags into them. Space
 * numbers come from File.totalSpace/usableSpace (java.io, API 1+) — the
 * same statfs(2) the android.os.StatFs wrapper makes, but callable from
 * JVM unit tests.
 */
enum class VolumeKind { INTERNAL, SD_CARD, USB_OTG }

/** One browsable storage: root + classification + capacity snapshot. */
data class StorageVolumeInfo(
    val root: File,
    val kind: VolumeKind,
    /** File.totalSpace() when known, -1 when the volume refuses to report. */
    val totalBytes: Long,
    /** File.usableSpace() when known, -1 when the volume refuses to report. */
    val freeBytes: Long,
    /** v1.5.1: false for a mounted-but-read-only volume (locked SD adapter). */
    val canWrite: Boolean = true,
)

object StorageVolumes {

    /** First-level folders most users sort from (shown as one-tap chips). */
    private val SHORTCUT_NAMES = listOf(
        "Download", "DCIM", "Pictures", "Movies", "Music", "Documents",
    )

    /**
     * Android entry point: every mounted volume the app can browse with
     * plain File I/O — internal storage first, then SD cards / USB drives.
     * Never empty: the primary root always exists on a running device.
     */
    fun listVolumes(context: Context): List<StorageVolumeInfo> {
        return discoveredRoots(context).map { (root, removableFlag, description) ->
            val (total, free) = volumeSpace(root)
            StorageVolumeInfo(
                root = root,
                kind = classifyVolume(
                    root = root,
                    primaryRoot = Environment.getExternalStorageDirectory(),
                    removableFlag = removableFlag,
                    descriptionHint = description,
                ),
                totalBytes = total,
                freeBytes = free,
                canWrite = try {
                    root.canWrite()
                } catch (_: Exception) {
                    false
                },
            )
        }
    }

    /**
     * Pure dedupe (JVM-testable): keep the first occurrence of every
     * canonical path, preserving caller order; nulls, non-existing and
     * non-directory entries are dropped. Unresolvable paths (canonicalFile
     * throwing is practically impossible for existing files) fall back to
     * the absolute path.
     */
    fun dedupeRoots(roots: List<File?>): List<File> {
        val seen = HashSet<String>()
        val out = ArrayList<File>()
        for (raw in roots) {
            val f = raw ?: continue
            if (!f.isDirectory) continue
            val key = try {
                f.canonicalFile.absolutePath
            } catch (_: Exception) {
                f.absolutePath
            }
            if (seen.add(key)) out.add(f)
        }
        return out
    }

    /**
     * Pure classification (JVM-testable):
     *  - not removable (or the primary emulation root) → INTERNAL;
     *  - removable + a usb/otg hint in the path or description → USB_OTG;
     *  - every other removable volume → SD_CARD.
     * [removableFlag] null = unknown: inferred from the path shape —
     * /storage/emulated/... and anything matching the primary root are
     * internal; /storage/<UUID> roots are removable.
     */
    fun classifyVolume(
        root: File,
        primaryRoot: File?,
        removableFlag: Boolean?,
        descriptionHint: String? = null,
    ): VolumeKind {
        val path = try {
            root.canonicalFile.absolutePath.lowercase()
        } catch (_: Exception) {
            root.absolutePath.lowercase()
        }
        val primary = primaryRoot?.let {
            try {
                it.canonicalFile.absolutePath
            } catch (_: Exception) {
                it.absolutePath
            }
        }
        val removable = removableFlag ?: when {
            primary != null && path == primary.lowercase() -> false
            path.startsWith("/storage/emulated") -> false
            path.startsWith("/storage/") -> true
            else -> true
        }
        if (!removable) return VolumeKind.INTERNAL
        val hint = path + " " + (descriptionHint ?: "").lowercase()
        return if ("usb" in hint || "otg" in hint || "udisk" in hint) {
            VolumeKind.USB_OTG
        } else {
            VolumeKind.SD_CARD
        }
    }

    /**
     * Capacity snapshot of [root] via File.totalSpace/usableSpace.
     * (-1, -1) when the volume is gone or refuses to report.
     */
    fun volumeSpace(root: File): Pair<Long, Long> {
        return try {
            // totalSpace/usableSpace return 0 (no exception) for a missing
            // path — an unknown volume reports (-1, -1) as a whole.
            val total = root.totalSpace
            if (total <= 0) return -1L to -1L
            val free = root.usableSpace
            total to (if (free >= 0) free else -1L)
        } catch (_: Exception) {
            -1L to -1L
        }
    }

    /**
     * One-tap first-level shortcuts (JVM-testable): the SHORTCUT_NAMES
     * folders that exist under [volumeRoot], natural-sorted.
     */
    fun commonShortcuts(volumeRoot: File): List<File> {
        if (!volumeRoot.isDirectory) return emptyList()
        return SHORTCUT_NAMES
            .map { File(volumeRoot, it) }
            .filter { it.isDirectory }
            .sortedWith { a, b -> Paths.compareNatural(a.name, b.name) }
    }

    /**
     * v1.5.1 guard: the /storage probe must never promote the SYSTEM
     * wiring directories to user volumes. `/storage/emulated` is the
     * emulation PARENT (the real internal root is /storage/emulated/<n>,
     * which Environment.getExternalStorageDirectory() already provides)
     * and `/storage/self` is an OS symlink farm — both would otherwise
     * show up as phantom cards in the picker. Pure name check,
     * JVM-testable.
     */
    fun isFakeProbeVolume(dir: File): Boolean {
        val name = dir.name.lowercase()
        return name == "emulated" || name == "self"
    }

    /**
     * v1.5.0 guard: Android/data and Android/obb are closed at the kernel
     * level on Android 11+ for EVERY app (root/Shizuku only) — a
     * listFiles() there returns null even with MANAGE_EXTERNAL_STORAGE.
     * The browser shows the dedicated explanation instead of an empty
     * list. Pure path check, JVM-testable.
     */
    fun isOsLockedDir(dir: File): Boolean {
        val p = dir.absolutePath.trimEnd('/').lowercase()
        val parts = p.split('/')
        val idx = parts.indexOfLast { it == "android" }
        if (idx < 0 || idx + 1 >= parts.size) return false
        return parts[idx + 1] == "data" || parts[idx + 1] == "obb"
    }

    /**
     * Device-side discovery feeding [dedupeRoots]/[classifyVolume]:
     * ordered root candidates with a best-effort removability flag.
     * Internal (primary) first, then the removable volumes.
     */
    private fun discoveredRoots(context: Context): List<Triple<File, Boolean?, String?>> {
        val candidates = LinkedHashMap<File, Pair<Boolean?, String?>>()
        // 1. API 30+ StorageManager: the authoritative mount points.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
                if (sm != null) {
                    for (v in sm.storageVolumes) {
                        val dir = try {
                            v.directory
                        } catch (_: Exception) {
                            null
                        } ?: continue
                        if (dir.isDirectory) {
                            val description = try {
                                v.getDescription(context)
                            } catch (_: Exception) {
                                null
                            }
                            candidates[dir] = Pair(
                                try {
                                    v.isRemovable
                                } catch (_: Exception) {
                                    null
                                },
                                description,
                            )
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        // 2. The primary root (covers API 26–29 and devices whose
        //    storageVolumes entry hides the emulated volume).
        try {
            Environment.getExternalStorageDirectory()?.let {
                if (it.isDirectory) candidates[it] = Pair(false, null)
            }
        } catch (_: Exception) {
        }
        // 3. getExternalFilesDirs roots — the segment before /Android/data.
        try {
            for (filesDir in context.getExternalFilesDirs(null)) {
                if (filesDir == null) continue
                var candidate: File? = filesDir
                var found: File? = null
                while (candidate != null) {
                    val parent = candidate.parentFile ?: break
                    if (parent.name.equals("Android", ignoreCase = true) &&
                        candidate.name.equals("data", ignoreCase = true)
                    ) {
                        found = parent.parentFile
                        break
                    }
                    candidate = parent
                }
                if (found != null && found.isDirectory && !candidates.containsKey(found)) {
                    // null here: API 26–29 has no per-root removability API;
                    // classifyVolume infers it from the path shape.
                    candidates[found] = Pair(null, null)
                }
            }
        } catch (_: Exception) {
        }
        // 4. /storage/* probe — mounted volumes the lists above missed.
        // v1.5.1: skip the emulated/self system entries (isFakeProbeVolume)
        // AND every entry that refuses listFiles() (null = unreadable — a
        // half-mounted or permission-blocked candidate would browse to
        // nothing but error notes, so it must not become a card).
        try {
            File("/storage").listFiles()?.forEach { d ->
                if (isFakeProbeVolume(d)) return@forEach
                if (!d.isDirectory || candidates.containsKey(d)) return@forEach
                val readable = try {
                    d.listFiles() != null
                } catch (_: Exception) {
                    false
                }
                if (readable) candidates[d] = Pair(null, null)
            }
        } catch (_: Exception) {
        }
        // Dedupe (probe + files-dirs + storageVolumes hit the same volume)
        // and order: internal first, then removable by natural name.
        val deduped = dedupeRoots(candidates.keys.toList())
        val primary = deduped.firstOrNull { f ->
            classifyVolume(f, Environment.getExternalStorageDirectory(), null) == VolumeKind.INTERNAL
        }
        val removable = deduped.filter { it != primary }
            .sortedWith { a, b -> Paths.compareNatural(a.name, b.name) }
        val flags = HashMap<File, Pair<Boolean?, String?>>()
        candidates.forEach { (f, flag) -> flags[f] = flag }
        return buildList {
            if (primary != null) add(Triple(primary, flags[primary]?.first ?: false, flags[primary]?.second))
            removable.forEach { add(Triple(it, flags[it]?.first, flags[it]?.second)) }
        }
    }
}
