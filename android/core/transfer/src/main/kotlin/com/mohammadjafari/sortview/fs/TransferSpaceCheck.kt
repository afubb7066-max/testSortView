package com.mohammadjafari.sortview.fs

import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Preflight result for a group of moves; same-volume renames do not consume copy space. */
enum class TransferSpaceDecision {
    READY,
    INSUFFICIENT_SPACE,
    UNKNOWN_SPACE,
    INVALID_DESTINATION,
    NO_VALID_SOURCES,
}

data class TransferSpaceCheckResult(
    val decision: TransferSpaceDecision,
    val sourcePaths: List<String>,
    val sameVolumePaths: List<String>,
    val copyPaths: List<String>,
    val missingPaths: List<String>,
    val sameFolderPaths: List<String> = emptyList(),
    val requiredBytes: Long = 0L,
    val availableBytes: Long? = null,
    val safetyMarginBytes: Long = 0L,
) {
    /** Paths safe to queue; a low/unknown free-space reading blocks only copy moves. */
    val transferablePaths: List<String>
        get() = sourcePaths.filter { path ->
            path !in sameFolderPaths &&
                (path in sameVolumePaths || (decision == TransferSpaceDecision.READY && path in copyPaths))
        }

    val blockedBySpacePaths: List<String>
        get() = if (decision == TransferSpaceDecision.INSUFFICIENT_SPACE ||
            decision == TransferSpaceDecision.UNKNOWN_SPACE
        ) copyPaths else emptyList()

    val destinationUsable: Boolean get() = decision != TransferSpaceDecision.INVALID_DESTINATION
}

/**
 * Estimates only cross-volume copy bytes. All filesystem stats and canonical-volume checks run
 * on [ioDispatcher]; free space is advisory, and the transfer worker still reports later ENOSPC.
 */
class TransferSpaceCheck(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val sameVolume: (File, File) -> Boolean = { source, destination ->
        Paths.sameStorageVolume(source, destination)
    },
    private val destinationWritable: (File) -> Boolean = { it.isDirectory && it.canWrite() },
    private val sourceReadable: (File) -> Boolean = { it.isFile && it.canRead() },
    private val sourceLength: (File) -> Long = { it.length() },
    private val totalSpace: (File) -> Long = { it.totalSpace },
    private val usableSpace: (File) -> Long = { it.usableSpace },
) {
    suspend fun check(
        sourcePaths: List<String>,
        destination: File,
        destinationBySource: Map<String, File> = emptyMap(),
    ): TransferSpaceCheckResult = withContext(ioDispatcher) {
        checkOnIo(sourcePaths, destination, destinationBySource)
    }

    private fun capacityDirectory(destination: File): File? {
        if (!destination.isAbsolute) return null
        var candidate = destination
        if (candidate.exists() && !candidate.isDirectory) return null
        while (!candidate.exists()) candidate = candidate.parentFile ?: return null
        return candidate.takeIf { it.isDirectory }
    }

    private fun checkOnIo(
        sourcePaths: List<String>,
        destination: File,
        destinationBySource: Map<String, File>,
    ): TransferSpaceCheckResult {
        val uniquePaths = sourcePaths.filter(String::isNotBlank).distinct()
        if (uniquePaths.isEmpty()) {
            return TransferSpaceCheckResult(
                decision = TransferSpaceDecision.NO_VALID_SOURCES,
                sourcePaths = emptyList(),
                sameVolumePaths = emptyList(),
                copyPaths = emptyList(),
                missingPaths = emptyList(),
            )
        }
        val capacityDirectory = capacityDirectory(destination)
        val writable = try {
            capacityDirectory != null && destinationWritable(capacityDirectory)
        } catch (_: Exception) {
            false
        }
        if (!writable) {
            return TransferSpaceCheckResult(
                decision = TransferSpaceDecision.INVALID_DESTINATION,
                sourcePaths = uniquePaths,
                sameVolumePaths = emptyList(),
                copyPaths = emptyList(),
                missingPaths = emptyList(),
            )
        }

        val samePaths = mutableListOf<String>()
        val copyPaths = mutableListOf<String>()
        val missingPaths = mutableListOf<String>()
        val sameFolderPaths = mutableListOf<String>()
        var requiredBytes = 0L
        var sizeOverflow = false
        for (path in uniquePaths) {
            val file = File(path)
            val readable = try {
                sourceReadable(file)
            } catch (_: Exception) {
                false
            }
            if (!readable) {
                missingPaths += path
                continue
            }
            val fileDestination = destinationBySource[path] ?: destination
            if (Paths.samePath(file.parentFile, fileDestination)) {
                sameFolderPaths += path
                continue
            }
            val same = try {
                sameVolume(file, fileDestination)
            } catch (_: Exception) {
                false // conservative: require copy space when the volume identity is uncertain
            }
            if (same) {
                samePaths += path
                continue
            }
            val length = try {
                sourceLength(file)
            } catch (_: Exception) {
                -1L
            }
            if (length < 0L) {
                missingPaths += path
                continue
            }
            copyPaths += path
            if (Long.MAX_VALUE - requiredBytes < length) {
                requiredBytes = Long.MAX_VALUE
                sizeOverflow = true
            } else {
                requiredBytes += length
            }
        }

        if (samePaths.isEmpty() && copyPaths.isEmpty()) {
            return TransferSpaceCheckResult(
                decision = TransferSpaceDecision.NO_VALID_SOURCES,
                sourcePaths = uniquePaths,
                sameVolumePaths = emptyList(),
                copyPaths = emptyList(),
                missingPaths = missingPaths,
                sameFolderPaths = sameFolderPaths,
            )
        }
        if (copyPaths.isEmpty()) {
            return TransferSpaceCheckResult(
                decision = TransferSpaceDecision.READY,
                sourcePaths = uniquePaths,
                sameVolumePaths = samePaths,
                copyPaths = emptyList(),
                missingPaths = missingPaths,
                sameFolderPaths = sameFolderPaths,
            )
        }

        val spaceProbe = capacityDirectory ?: return TransferSpaceCheckResult(
            decision = TransferSpaceDecision.UNKNOWN_SPACE,
            sourcePaths = uniquePaths,
            sameVolumePaths = samePaths,
            copyPaths = copyPaths,
            missingPaths = missingPaths,
            sameFolderPaths = sameFolderPaths,
            requiredBytes = requiredBytes,
            safetyMarginBytes = safetyMargin(requiredBytes),
        )
        val total = try {
            totalSpace(spaceProbe)
        } catch (_: Exception) {
            -1L
        }
        val available = try {
            usableSpace(spaceProbe)
        } catch (_: Exception) {
            -1L
        }
        if (total <= 0L || available < 0L) {
            return TransferSpaceCheckResult(
                decision = TransferSpaceDecision.UNKNOWN_SPACE,
                sourcePaths = uniquePaths,
                sameVolumePaths = samePaths,
                copyPaths = copyPaths,
                missingPaths = missingPaths,
                sameFolderPaths = sameFolderPaths,
                requiredBytes = requiredBytes,
                availableBytes = available.takeIf { it >= 0L },
                safetyMarginBytes = safetyMargin(requiredBytes),
            )
        }

        val margin = safetyMargin(requiredBytes)
        val marginOverflow = Long.MAX_VALUE - requiredBytes < margin
        val requiredWithMargin = if (marginOverflow) Long.MAX_VALUE else requiredBytes + margin
        val decision = if (sizeOverflow || marginOverflow || available < requiredWithMargin) {
            TransferSpaceDecision.INSUFFICIENT_SPACE
        } else {
            TransferSpaceDecision.READY
        }
        return TransferSpaceCheckResult(
            decision = decision,
            sourcePaths = uniquePaths,
            sameVolumePaths = samePaths,
            copyPaths = copyPaths,
            missingPaths = missingPaths,
            sameFolderPaths = sameFolderPaths,
            requiredBytes = requiredBytes,
            availableBytes = available,
            safetyMarginBytes = margin,
        )
    }

    private fun safetyMargin(requiredBytes: Long): Long =
        maxOf(MINIMUM_SAFETY_MARGIN_BYTES, requiredBytes / SAFETY_MARGIN_DIVISOR)

    companion object {
        /** Leave at least 8 MiB for filesystem metadata and concurrent writers. */
        const val MINIMUM_SAFETY_MARGIN_BYTES = 8L * 1024L * 1024L
        private const val SAFETY_MARGIN_DIVISOR = 20L
    }
}
