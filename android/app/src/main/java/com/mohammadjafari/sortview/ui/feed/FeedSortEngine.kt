package com.mohammadjafari.sortview.ui.feed

import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.fs.Filters
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.scan.FileMeta
import java.nio.ByteBuffer
import java.security.MessageDigest

/** Sort modes stored per folder in [com.mohammadjafari.sortview.data.session.FolderSession]. */
internal enum class FeedSortMode {
    NAME,
    TYPE,
    NEWEST,
    OLDEST,
    LARGEST,
    SMALLEST,
    RANDOM;

    val storageKey: String get() = name.lowercase(java.util.Locale.ROOT)
    val needsMetadata: Boolean get() = when (this) {
        NEWEST, OLDEST, LARGEST, SMALLEST -> true
        else -> false
    }

    companion object {
        fun fromStorageKey(value: String?): FeedSortMode =
            values().firstOrNull { it.storageKey == value?.lowercase(java.util.Locale.ROOT) } ?: NAME
    }
}

/** Pure sorter: callers resolve file metadata on I/O and provide the cache. */
internal object FeedSortEngine {

    /**
     * Sorts without filesystem access. [fileMetadata] is keyed by each file's
     * source listing path; unknown metadata sorts after known values.
     * [canonicalPaths] is resolved on I/O only for RANDOM, so NAME/TYPE do no
     * stats and RANDOM does not read size/mtime. RANDOM hashes
     * `seed || NUL || canonicalPath`.
     */
    fun sort(
        files: List<SortFile>,
        mode: FeedSortMode,
        fileMetadata: Map<String, FileMeta> = emptyMap(),
        randomSeed: Long = 0L,
        canonicalPaths: Map<String, String> = emptyMap(),
    ): List<SortFile> {
        if (files.size < 2) return files.toList()

        val digest = if (mode == FeedSortMode.RANDOM) MessageDigest.getInstance("SHA-256") else null
        val seedBytes = if (digest != null) ByteBuffer.allocate(java.lang.Long.BYTES).putLong(randomSeed).array() else null
        val rows = files.map { file ->
            val meta = fileMetadata[file.path]
            val stableFileId = canonicalPaths[file.path] ?: meta?.canonicalPath ?: file.path
            val randomKey = if (digest != null) {
                digest.reset()
                digest.update(seedBytes!!)
                digest.update(0.toByte())
                digest.update(stableFileId.toByteArray(Charsets.UTF_8))
                digest.digest()
            } else {
                null
            }
            SortRow(file, meta, stableFileId, randomKey)
        }
        return rows.sortedWith { left, right ->
            val primary = comparePrimary(left, right, mode)
            if (primary != 0) primary else compareTies(left, right)
        }.map { it.file }
    }

    private fun comparePrimary(left: SortRow, right: SortRow, mode: FeedSortMode): Int = when (mode) {
        FeedSortMode.NAME -> Paths.compareNatural(left.file.name, right.file.name)
        FeedSortMode.TYPE -> Filters.compare(left.file.name, right.file.name, Filters.Mode.TYPE)
        FeedSortMode.NEWEST -> compareMetadata(left.meta, right.meta, descending = true) { it.lastModifiedMillis }
        FeedSortMode.OLDEST -> compareMetadata(left.meta, right.meta, descending = false) { it.lastModifiedMillis }
        FeedSortMode.LARGEST -> compareMetadata(left.meta, right.meta, descending = true) { it.sizeBytes }
        FeedSortMode.SMALLEST -> compareMetadata(left.meta, right.meta, descending = false) { it.sizeBytes }
        FeedSortMode.RANDOM -> compareUnsigned(left.randomKey!!, right.randomKey!!)
    }

    private inline fun compareMetadata(
        left: FileMeta?,
        right: FileMeta?,
        descending: Boolean,
        value: (FileMeta) -> Long,
    ): Int = when {
        left == null && right == null -> 0
        left == null -> 1
        right == null -> -1
        else -> {
            val comparison = value(left).compareTo(value(right))
            if (descending) -comparison else comparison
        }
    }

    private fun compareTies(left: SortRow, right: SortRow): Int {
        val byName = Paths.compareNatural(left.file.name, right.file.name)
        if (byName != 0) return byName
        val byStableId = left.stableFileId.compareTo(right.stableFileId)
        return if (byStableId != 0) byStableId else left.file.path.compareTo(right.file.path)
    }

    private fun compareUnsigned(left: ByteArray, right: ByteArray): Int {
        for (index in left.indices) {
            val comparison = (left[index].toInt() and 0xff).compareTo(right[index].toInt() and 0xff)
            if (comparison != 0) return comparison
        }
        return left.size.compareTo(right.size)
    }

    private data class SortRow(
        val file: SortFile,
        val meta: FileMeta?,
        val stableFileId: String,
        val randomKey: ByteArray?,
    )
}
