package com.mohammadjafari.sortview.scan

import com.mohammadjafari.sortview.media.KNOWN_FILE_EXTS
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File

enum class ScanError {
    /** "Folder does not exist or is not a directory" (desktop L1451). */
    NOT_A_DIRECTORY,
}

class ScanException(val kind: ScanError) : Exception()

/**
 * Folder scanner — behavioral port of the desktop ScannerThread
 * (main.py L1397-1459):
 *  - files only (directories are traversed, never listed);
 *  - unreadable directories/entries are skipped silently;
 *  - recursive mode uses a stack so the walk stops cleanly when cancelled;
 *  - cooperative cancellation at every entry (desktop checks its stop event
 *    the same way);
 *  - the emission order does not matter: the caller re-sorts the final list
 *    (the desktop sorts after scanning too, main.py L2901-2902).
 *
 * v1.3.1 speed work (Android 11+ stats every entry over FUSE, which
 * dominates a big walk):
 *  - a name carrying a KNOWN extension is treated as a file WITHOUT a
 *    stat() call — [KNOWN_FILE_EXTS] covers every media/doc/code/archive
 *    type the app understands; a DIRECTORY named like a media file is
 *    vanishingly rare and fails gracefully downstream;
 *  - entries with an unknown/missing extension keep the exact old
 *    isFile()/isDirectory() probes;
 *  - recursive mode never walks a handful of system/cache directories
 *    (.thumbnails, cache, Android/data, ...) that can hold tens of
 *    thousands of entries the user will never sort.
 */
class FolderScanner {

    suspend fun scan(
        root: File,
        recursive: Boolean,
        onFound: (File) -> Unit,
    ) {
        if (!root.exists() || !root.isDirectory) {
            throw ScanException(ScanError.NOT_A_DIRECTORY)
        }
        if (recursive) {
            val stack = ArrayDeque<File>()
            stack.addLast(root)
            while (stack.isNotEmpty()) {
                currentCoroutineContext().ensureActive()
                val dir = stack.removeLast()
                val entries = try {
                    dir.listFiles()?.sortedByDescending { it.name.lowercase() }
                } catch (_: Exception) {
                    null
                } ?: continue
                // Pushed in descending order so the LIFO pop visits
                // subdirectories in ascending name order (desktop L1414-1431).
                for (entry in entries) {
                    currentCoroutineContext().ensureActive()
                    // v1.3.1: exact-name skip — these directories are OS or
                    // app caches, never a user's photo source. The root the
                    // user PICKED is never skipped (only entries below it).
                    if (entry.name.lowercase() in HEAVY_DIRS) continue
                    try {
                        if (looksLikeKnownFile(entry.name)) {
                            onFound(entry)
                        } else if (entry.isFile) {
                            onFound(entry)
                        } else if (entry.isDirectory) {
                            stack.addLast(entry)
                        }
                    } catch (_: Exception) {
                        continue
                    }
                }
            }
        } else {
            val entries = try {
                root.listFiles()?.sortedBy { it.name.lowercase() }
            } catch (_: Exception) {
                null
            } ?: return
            for (entry in entries) {
                currentCoroutineContext().ensureActive()
                try {
                    // v1.3.1: the picked folder is scanned entry by entry —
                    // keep the full isFile() check here so a directory named
                    // "holiday.jpg" the user deliberately opened cannot sneak
                    // into the list (same guarantee as v1.3.0 top level).
                    if (entry.isFile) onFound(entry)
                } catch (_: Exception) {
                    continue
                }
            }
        }
    }

    /** True when [name]'s extension is one the app understands — no stat. */
    private fun looksLikeKnownFile(name: String): Boolean {
        val idx = name.lastIndexOf('.')
        if (idx <= 0 || idx == name.length - 1) return false
        return name.substring(idx + 1).lowercase() in KNOWN_FILE_EXTS
    }

    companion object {
        /**
         * Exact lowercase directory names skipped in RECURSIVE mode only.
         * Chosen conservatively: OS thumbnail caches, recycle bins, sync
         * bookkeeping and the app-private Android/ tree.
         */
        private val HEAVY_DIRS = setOf(
            ".thumbnails",
            "thumbnails",
            ".cache",
            "cache",
            ".trash",
            ".trashed",
            "lost.dir",
            ".recycle",
            ".recycle.bin",
            "\$recycle.bin",
            "android",
            ".stfolder",
            ".stversions",
        )
    }
}
