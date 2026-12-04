package com.mohammadjafari.sortview.scan

import com.mohammadjafari.sortview.media.KNOWN_FILE_EXTS
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

enum class ScanError {
    /** "Folder does not exist or is not a directory" (desktop L1451). */
    NOT_A_DIRECTORY,
}

class ScanException(val kind: ScanError) : Exception()

/**
 * Folder scanner — behavioral port of the desktop ScannerThread
 * (main.py L1397-1459):
 *  - files only (directories are traversed, never listed);
 *  - unreadable child directories/entries are skipped; failure to open the
 *    selected root is reported to the caller;
 *  - recursive mode uses a stack so the walk stops cleanly when cancelled;
 *  - cooperative cancellation at every entry (desktop checks its stop event
 *    the same way);
 *  - the emission order does not matter: consumers sort when they need a
 *    stable list (the sort view does this after scanning, like the desktop);
 *  - NIO [Files.newDirectoryStream] yields entries incrementally without
 *    building and sorting a complete directory array before the first result.
 *
 * The [onFound] callback is suspending so a consumer can apply bounded
 * back-pressure (for example, enqueue each discovered path for probing)
 * instead of first materializing the entire tree in memory.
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
        onFound: suspend (File) -> Unit,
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
                    Files.newDirectoryStream(dir.toPath())
                } catch (e: Exception) {
                    if (dir == root) throw e
                    null
                } ?: continue
                try {
                    val iterator = entries.iterator()
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val path = try {
                            if (iterator.hasNext()) iterator.next() else null
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            if (dir == root) throw e else null
                        } ?: break
                        val entry = path.toFile()
                        // v1.3.1: exact-name skip — these directories are OS
                        // or app caches, never a user's photo source. The
                        // picked root itself is never skipped.
                        if (entry.name.lowercase() in HEAVY_DIRS) continue
                        if (looksLikeKnownFile(entry.name)) {
                            onFound(entry)
                            continue
                        }
                        val isFile = try {
                            entry.isFile
                        } catch (_: Exception) {
                            false
                        }
                        if (isFile) {
                            onFound(entry)
                            continue
                        }
                        val isDirectory = try {
                            entry.isDirectory
                        } catch (_: Exception) {
                            false
                        }
                        if (isDirectory) stack.addLast(entry)
                    }
                } finally {
                    runCatching { entries.close() }
                }
            }
        } else {
            val entries = Files.newDirectoryStream(root.toPath())
            try {
                val iterator = entries.iterator()
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val path = (if (iterator.hasNext()) iterator.next() else null) ?: break
                    val entry = path.toFile()
                    // v1.3.1: the picked folder is scanned entry by entry —
                    // keep the full isFile() check here so a directory named
                    // "holiday.jpg" cannot sneak into the shallow scan.
                    val isFile = try {
                        entry.isFile
                    } catch (_: Exception) {
                        false
                    }
                    if (isFile) onFound(entry)
                }
            } finally {
                runCatching { entries.close() }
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
