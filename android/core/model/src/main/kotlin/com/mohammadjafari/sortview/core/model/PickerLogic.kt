package com.mohammadjafari.sortview.core.model

import com.mohammadjafari.sortview.fs.Paths
import java.io.File

/**
 * Pure-JVM storage-picker path, volume-matching, usage-math, and folder-naming
 * helpers extracted out of `StoragePickerScreen` (Phase 4B).
 */

/**
 * Returns the volume in [volumes] whose root contains [dir], preferring the
 * deepest (longest canonical path) matching root when volumes nest.
 */
fun <T> matchVolumeRoot(
    volumes: List<T>,
    dir: File,
    rootOf: (T) -> File,
): T? {
    val path = canonicalTrailingSlash(dir)
    var best: T? = null
    var bestLen = -1
    for (v in volumes) {
        val rootPath = canonicalTrailingSlash(rootOf(v))
        if (path.startsWith(rootPath) && rootPath.length > bestLen) {
            best = v
            bestLen = rootPath.length
        }
    }
    return best
}

private fun canonicalTrailingSlash(dir: File): String = try {
    dir.canonicalFile.absolutePath.trimEnd('/') + "/"
} catch (_: Exception) {
    dir.absolutePath.trimEnd('/') + "/"
}

/**
 * Nearest `/storage/<vol>` anchor for [file] when no discovered volume matches:
 * walks up at most [maxDepth] levels to the direct child of `/storage`, falling
 * back to [file] itself.
 */
fun anchorStorageRoot(file: File, maxDepth: Int = 8): File {
    var cur = file
    for (i in 0 until maxDepth) {
        val parent = cur.parentFile ?: break
        val parentPath = parent.absolutePath.trimEnd('/')
        if (parentPath == "/storage") return cur
        if (parentPath == "/" || parentPath.isEmpty()) break
        cur = parent
    }
    return file
}

/**
 * Whether the picker may select its current directory. Source picks may use a
 * whole volume root; category destinations must be a child folder.
 */
fun canPickCurrentFolder(current: File?, browseRoot: File?, allowRootPick: Boolean): Boolean {
    val dir = current ?: return false
    if (allowRootPick) return true
    val root = browseRoot ?: return false
    return !Paths.samePath(dir, root)
}

/**
 * Computes the next directory when navigating Up from [current] within [root].
 * Returns `null` when already at [root] (caller should exit browse mode back to
 * the storages dashboard).
 */
fun resolveParentOrExit(current: File?, root: File?): File? {
    if (current == null || root == null || Paths.samePath(current, root)) return null
    return current.parentFile?.takeIf { it.isDirectory } ?: root
}

/**
 * True when picking [target] should raise the whole-storage scan warning:
 * source picks only, target equals [browseRoot], and subfolder recursion is on.
 */
fun shouldWarnOnRootPick(
    warnsOnRootPick: Boolean,
    target: File,
    browseRoot: File?,
    includeSubfolders: Boolean,
): Boolean = warnsOnRootPick &&
    browseRoot != null &&
    includeSubfolders &&
    Paths.samePath(target, browseRoot)

/** Used-space progress fraction in `0f..1f` for a storage volume card. */
fun volumeUsedFraction(totalBytes: Long, freeBytes: Long): Float {
    if (totalBytes <= 0L) return 0f
    return ((totalBytes - freeBytes).toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
}

/** Integer free-space percentage in `0..100` for a storage volume card. */
fun volumeFreePercent(totalBytes: Long, freeBytes: Long): Int {
    if (totalBytes <= 0L) return 0
    return ((freeBytes.coerceIn(0L, totalBytes) * 100L) / totalBytes).toInt().coerceIn(0, 100)
}

/**
 * Filters persisted recent picker paths into existing, deduplicated canonical
 * directories accepted by [isAllowed], capped at [maxCount].
 */
fun sanitizeRecentDirs(
    rawPaths: List<String>,
    maxCount: Int = 5,
    isAllowed: (File) -> Boolean,
): List<File> = rawPaths
    .asSequence()
    .mapNotNull { p -> runCatching { File(p).canonicalFile }.getOrNull() }
    .filter { it.isDirectory }
    .filter(isAllowed)
    .distinctBy { it.absolutePath }
    .take(maxCount)
    .toList()

/**
 * Resolves the collision-free target directory for "New folder" inside
 * [parentDir] using desktop-parity [Paths.safeFilenameStem] and
 * [Paths.uniqueDestination].
 */
fun resolveNewFolderTarget(parentDir: File, rawName: String): File =
    Paths.uniqueDestination(File(parentDir, Paths.safeFilenameStem(rawName)))
