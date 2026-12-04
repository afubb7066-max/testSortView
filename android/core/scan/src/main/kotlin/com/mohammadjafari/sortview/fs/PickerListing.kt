package com.mohammadjafari.sortview.fs

import com.mohammadjafari.sortview.media.ANIM_EXTS
import com.mohammadjafari.sortview.media.IMAGE_EXTS
import com.mohammadjafari.sortview.media.KNOWN_FILE_EXTS
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.media.VIDEO_EXTS
import com.mohammadjafari.sortview.media.groupForExtension
import java.io.File

/**
 * v1.5.1: the pure listing core of the full-screen storage picker
 * (ui/StoragePickerScreen.kt). No Android imports — everything here is
 * JVM-testable.
 *
 * The v1.5.0 sheet listed a folder by calling `listFiles()` ONCE PER
 * SUBFOLDER just to render an item count — a crowded folder hit the FUSE
 * layer 50 times before the first row could render. The new contract:
 *
 *  - exactly ONE `dir.listFiles()` per listing;
 *  - files are recognised by their KNOWN extension (the v1.3.1 scanner
 *    trick — no stat); only unknown-extension entries pay one
 *    `isDirectory` stat to be classified;
 *  - no per-subfolder recursion, ever — a folder row shows no child
 *    count, it is just a row;
 *  - `length()` is read for file entries (the rows display it) and
 *    `lastModified()` ONLY when the user sorts by newest — never both.
 */

/** Sort modes of the browse page (the overflow menu). */
enum class PickerSort { NAME, NEWEST, LARGEST }

/** One row of the picker list — a folder or a file. */
data class PickerEntry(
    val file: File,
    val isDir: Boolean,
    /** MediaGroup of a file entry (null for folders) — drives the badge. */
    val group: MediaGroup?,
    /**
     * True when the entry is an image/animation/video and the caller's
     * thumbnail pipeline can render a real preview for it.
     */
    val previewable: Boolean,
    /** File length for files (-1 for folders / when unreadable). */
    val sizeBytes: Long,
    /** Epoch-millis mtime; only populated when the sort needs it. */
    val lastModified: Long,
)

/** One clickable breadcrumb segment (label + the folder it jumps to). */
data class PickerCrumb(val label: String, val target: File)

/** The result of one listing: folders first-class, files second. */
data class PickerDirListing(
    val folders: List<PickerEntry>,
    val files: List<PickerEntry>,
    /** Android/data / Android/obb — kernel-locked on Android 11+. */
    val locked: Boolean,
    /** Every other listFiles() failure (missing dir, half-mounted volume). */
    val unreadable: Boolean,
) {
    val folderCount: Int get() = folders.size
    val fileCount: Int get() = files.size
}

object PickerListing {

    /**
     * ONE listFiles() listing of [dir]. Hidden entries (leading dot) are
     * skipped unless [showHidden]. The sort comparator applies to both
     * lists; NEWEST/LARGEST fall back to the natural-name order on ties.
     */
    fun list(
        dir: File,
        showHidden: Boolean,
        sort: PickerSort,
    ): PickerDirListing {
        val locked = StorageVolumes.isOsLockedDir(dir)
        val kids = try {
            dir.listFiles()
        } catch (_: Exception) {
            null
        }
        if (kids == null) {
            // Empty array = readable-and-empty; null = unreadable. The
            // kernel-locked roots report their dedicated state instead.
            return PickerDirListing(
                folders = emptyList(),
                files = emptyList(),
                locked = locked,
                unreadable = !locked,
            )
        }
        val wantMtime = sort == PickerSort.NEWEST
        val wantSize = sort == PickerSort.LARGEST
        val folders = ArrayList<PickerEntry>()
        val files = ArrayList<PickerEntry>()
        for (raw in kids) {
            val name = raw.name
            if (!showHidden && name.startsWith(".")) continue
            val ext = extOf(name)
            if (ext != null) {
                // v1.3.1 scanner trick: a KNOWN extension is a file without
                // any stat. A directory named like a media file is
                // vanishingly rare and only mislabels one row.
                files.add(
                    PickerEntry(
                        file = raw,
                        isDir = false,
                        group = groupForExtension(ext),
                        previewable = ext in IMAGE_EXTS || ext in ANIM_EXTS || ext in VIDEO_EXTS,
                        sizeBytes = safeStat { raw.length() },
                        lastModified = if (wantMtime) safeStat { raw.lastModified() } else 0L,
                    ),
                )
            } else {
                val isDir = try {
                    raw.isDirectory
                } catch (_: Exception) {
                    false
                }
                if (isDir) {
                    folders.add(
                        PickerEntry(
                            file = raw,
                            isDir = true,
                            group = null,
                            previewable = false,
                            sizeBytes = -1L,
                            lastModified = if (wantMtime) safeStat { raw.lastModified() } else 0L,
                        ),
                    )
                } else {
                    // Unknown-extension file: one isDirectory stat was
                    // already paid; length follows the same laziness.
                    files.add(
                        PickerEntry(
                            file = raw,
                            isDir = false,
                            group = groupForExtension(ext ?: ""),
                            previewable = false,
                            sizeBytes = if (wantSize) safeStat { raw.length() } else -1L,
                            lastModified = if (wantMtime) safeStat { raw.lastModified() } else 0L,
                        ),
                    )
                }
            }
        }
        val cmp = comparatorFor(sort)
        folders.sortWith(cmp)
        files.sortWith(cmp)
        return PickerDirListing(
            folders = folders,
            files = files,
            locked = false,
            unreadable = false,
        )
    }

    /**
     * Breadcrumb of [dir] inside [root] — the localized [rootLabel] first
     * (jump back to the volume root), then every intermediate folder.
     * Computed ONCE per directory change on IO, never per rendered row.
     * A [dir] outside [root] degrades to the volume root segment only.
     */
    fun breadcrumb(root: File, dir: File, rootLabel: String): List<PickerCrumb> {
        val crumbs = ArrayList<PickerCrumb>()
        crumbs.add(PickerCrumb(rootLabel, root))
        val rootPath = canonical(root).trimEnd('/')
        val fullPath = canonical(dir).trimEnd('/')
        if (fullPath.length > rootPath.length && fullPath.startsWith("$rootPath/")) {
            var acc = root
            for (part in fullPath.substring(rootPath.length + 1)
                .split('/')
                .filter { it.isNotEmpty() }) {
                acc = File(acc, part)
                crumbs.add(PickerCrumb(part, acc))
            }
        }
        return crumbs
    }

    /**
     * Quick-search match: case-insensitive substring on the entry name;
     * a blank query matches everything.
     */
    fun nameMatches(name: String, query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        return name.contains(q, ignoreCase = true)
    }

    /**
     * The «پوشه‌های اخیر» ring: newest first, deduped by canonical path,
     * capped at [max] (default 5). Pure — the caller persists the result.
     */
    fun mergeRecent(
        existing: List<String>,
        path: String,
        max: Int = 5,
    ): List<String> {
        if (path.isBlank()) return existing
        val key = canonical(File(path))
        val rest = existing.filter { it.isNotBlank() && canonical(File(it)) != key }
        return (listOf(path) + rest).take(max)
    }

    // -----------------------------------------------------------------

    /** "name.ext" -> "ext" (lowercase); null for dotfiles/stem-less names. */
    private fun extOf(name: String): String? {
        val idx = name.lastIndexOf('.')
        if (idx <= 0 || idx == name.length - 1) return null
        val ext = name.substring(idx + 1).lowercase()
        return if (ext in KNOWN_FILE_EXTS) ext else null
    }

    private fun safeStat(read: () -> Long): Long = try {
        read()
    } catch (_: Exception) {
        0L
    }

    private fun canonical(f: File): String = try {
        f.canonicalFile.absolutePath
    } catch (_: Exception) {
        f.absolutePath
    }

    private fun comparatorFor(sort: PickerSort): Comparator<PickerEntry> {
        val byName = Comparator<PickerEntry> { a, b ->
            Paths.compareNatural(a.file.name, b.file.name)
        }
        return when (sort) {
            PickerSort.NAME -> byName
            PickerSort.NEWEST -> Comparator { a, b ->
                val c = b.lastModified.compareTo(a.lastModified)
                if (c != 0) c else Paths.compareNatural(a.file.name, b.file.name)
            }
            PickerSort.LARGEST -> Comparator { a, b ->
                val c = b.sizeBytes.compareTo(a.sizeBytes)
                if (c != 0) c else Paths.compareNatural(a.file.name, b.file.name)
            }
        }
    }
}
