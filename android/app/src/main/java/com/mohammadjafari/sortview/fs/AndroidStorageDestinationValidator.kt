package com.mohammadjafari.sortview.fs

import android.content.Context
import com.mohammadjafari.sortview.core.model.matchVolumeRoot
import java.io.File

/** Android implementation of the pure destination-validation port. */
internal class AndroidStorageDestinationValidator(
    private val loadVolumes: () -> List<StorageVolumeInfo>,
    private val isWritableDirectory: (File) -> Boolean = { it.isDirectory && it.canWrite() },
) : DestinationPathValidator {

    constructor(context: Context) : this({ StorageVolumes.listVolumes(context) })

    private data class VolumeSnapshot(val loadedAtMs: Long, val volumes: List<StorageVolumeInfo>)

    @Volatile
    private var snapshot: VolumeSnapshot? = null

    private fun volumes(): List<StorageVolumeInfo> {
        val now = System.currentTimeMillis()
        snapshot?.takeIf { now - it.loadedAtMs < CACHE_MS }?.let { return it.volumes }
        return synchronized(this) {
            val current = snapshot
            if (current != null && now - current.loadedAtMs < CACHE_MS) {
                current.volumes
            } else {
                val loaded = try {
                    loadVolumes()
                } catch (_: Exception) {
                    emptyList()
                }
                snapshot = VolumeSnapshot(now, loaded)
                loaded
            }
        }
    }

    override fun volumeRootFor(path: File): File? {
        val target = canonical(path) ?: return null
        return matchVolumeRoot(volumes(), target) { it.root }?.root
    }

    override fun isValidDestination(destination: File): Boolean {
        if (!destination.isAbsolute) return false
        val target = canonical(destination) ?: return false
        if (Paths.isOsLockedDir(target)) return false
        if (target.exists() && !target.isDirectory) return false

        val volume = matchVolumeRoot(volumes(), target) { it.root } ?: return false
        if (Paths.samePath(target, volume.root)) return false

        // On Android, File.canWrite() on a mount root is not a reliable proxy
        // for a selected child. Validate the actual target/nearest existing
        // directory below instead; read-only volumes still fail that check.

        // A target may not exist yet (the transfer creates it), but its
        // nearest existing ancestor must be a writable directory on-volume.
        var ancestor: File? = target
        while (ancestor != null && !ancestor.exists()) ancestor = ancestor.parentFile
        val writableAncestor = ancestor ?: return false
        return try {
            isWritableDirectory(writableAncestor)
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Repairs only the old quick-create signature: a category-named folder
     * directly under the emulated-storage container, beside the real user
     * volume (for example /storage/emulated/Clips -> /storage/emulated/0/Clips).
     * Other invalid saved paths stay visible for manual correction.
     */
    override fun repairMalformedDestination(path: File, categoryName: String): File? {
        val internal = volumes().firstOrNull { it.kind == VolumeKind.INTERNAL && it.canWrite } ?: return null
        val legacy = canonical(path) ?: return null
        val internalRoot = canonical(internal.root) ?: return null
        val container = internalRoot.parentFile ?: return null
        val expectedName = Paths.safeFilenameStem(categoryName.trim())
        if (!Paths.samePath(legacy.parentFile, container)) return null
        if (legacy.name.isBlank() || legacy.name.all(Char::isDigit)) return null
        if (!legacy.name.equals(expectedName, ignoreCase = true)) return null
        if (isValidDestination(legacy)) return null

        return File(internal.root, legacy.name).takeIf(::isValidDestination)
    }

    private fun canonical(file: File): File? = try {
        file.canonicalFile
    } catch (_: Exception) {
        null
    }

    companion object {
        private const val CACHE_MS = 2_000L
    }
}
