package com.mohammadjafari.sortview.fs

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import java.io.File

/**
 * v1.4.0: converts the tree Uri the SYSTEM folder picker
 * ([androidx.activity.result.contract.ActivityResultContracts.
 * OpenDocumentTree] — ACTION_OPEN_DOCUMENT_TREE) returns into a REAL
 * filesystem path the app's File-based engine can work with.
 *
 * The in-app FolderPickerScreen is gone; every folder pick now opens the
 * official Android documents UI where the user browses the internal
 * storage, the SD card or a USB-OTG drive graphically (and can even
 * create folders there) and confirms with "Use this folder".
 *
 * The picker answers with a tree Uri like
 *   content://com.android.externalstorage.documents/tree/primary%3ADCIM%2FCamera
 * whose document id — [DocumentsContract.getTreeDocumentId] — is
 * `primary:DCIM/Camera` (internal storage), `home:Notes` (the user's
 * Documents shortcut) or `9016-4EF8:Photos/2026` (an SD card / OTG volume
 * addressed by its FAT volume UUID).
 *
 * Volume mapping:
 *  - `primary` → [Environment.getExternalStorageDirectory]
 *  - `home`    → <primary>/Documents
 *  - UUID      → API 30+: StorageManager.storageVolumes (volume.directory
 *                carries the real mount point); API 26–29: the roots
 *                derived from getExternalFilesDirs(null) (the segment
 *                before /Android/data/) plus the /storage/<UUID> probe.
 *
 * Non-local providers (Google Drive & friends) and unresolvable volumes
 * yield null — the caller reports the clear "phone storage / SD card
 * only" error. The app's MANAGE_EXTERNAL_STORAGE grant then makes plain
 * File I/O valid on every one of those paths, including cross-volume
 * transfers between the internal storage and the SD card.
 */
object TreeUriResolver {

    /** The SAF authority of the on-device external-storage documents provider. */
    const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

    /** (volumeId, relativePath) split out of a tree document id. */
    data class TreeParts(val volumeId: String, val relativePath: String)

    /**
     * Pure splitter (JVM-testable): "primary:DCIM/Camera" →
     * (primary, DCIM/Camera); "9016-4EF8:" → (9016-4EF8, ""); null when
     * the id is not `<volumeId>:<relative path>` shaped.
     */
    fun splitTreeDocumentId(documentId: String): TreeParts? {
        val idx = documentId.indexOf(':')
        if (idx <= 0) return null
        val volumeId = documentId.substring(0, idx).trim()
        if (volumeId.isEmpty()) return null
        val relativePath = documentId.substring(idx + 1).trim().trim('/')
        return TreeParts(volumeId, relativePath)
    }

    /**
     * Pure volume mapping, injectable for JVM tests: resolve the split
     * parts against the known volume roots. Returns null when the volume
     * is unknown (a volume the OS never exposed to this app).
     */
    fun resolveWith(
        parts: TreeParts,
        primaryRoot: File,
        homeRoot: File,
        extraVolumes: Map<String, File>,
    ): File? {
        val root: File = when (parts.volumeId.lowercase()) {
            "primary" -> primaryRoot
            "home" -> homeRoot
            else -> extraVolumes[parts.volumeId]
                ?: extraVolumes.entries
                    .firstOrNull { it.key.equals(parts.volumeId, ignoreCase = true) }
                    ?.value
                ?: return null
        }
        val rel = parts.relativePath
        val dir = if (rel.isEmpty()) root else File(root, rel)
        return try {
            dir.canonicalFile
        } catch (_: Exception) {
            dir
        }
    }

    /**
     * Android entry point: resolve the tree Uri the system picker handed
     * over into a real directory, or null when the provider is not the
     * local external-storage one / the volume cannot be mapped / the
     * target is not an existing directory.
     */
    fun resolve(context: Context, treeUri: Uri): File? {
        if (treeUri.authority != EXTERNAL_STORAGE_AUTHORITY) return null
        if (!DocumentsContract.isTreeUri(treeUri)) return null
        val documentId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (_: Exception) {
            return null
        }
        val parts = splitTreeDocumentId(documentId) ?: return null

        val primaryRoot = Environment.getExternalStorageDirectory() ?: return null
        val homeRoot = File(primaryRoot, "Documents")
        val dir = resolveWith(parts, primaryRoot, homeRoot, extraVolumeRoots(context))
            ?: return null
        return if (dir.isDirectory) dir else null
    }

    /**
     * Removable volumes by volume UUID. API 30+ reads StorageManager's
     * real mount points (volume.directory); API 26–29 derives the roots
     * from getExternalFilesDirs — each files dir lives under
     * `<volume-root>/Android/data/<pkg>/files`, so trimming that suffix
     * yields the volume root — plus a direct /storage/<UUID> probe for
     * the mounted-but-not-listed cases.
     */
    private fun extraVolumeRoots(context: Context): Map<String, File> {
        val roots = LinkedHashMap<String, File>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
                if (sm != null) {
                    for (volume in sm.storageVolumes) {
                        val uuid = try {
                            volume.uuid
                        } catch (_: Exception) {
                            null
                        }
                        val dir = try {
                            volume.directory
                        } catch (_: Exception) {
                            null
                        }
                        if (!uuid.isNullOrBlank() && dir != null) {
                            roots[uuid] = dir
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        try {
            for (filesDir in context.getExternalFilesDirs(null)) {
                if (filesDir == null) continue
                // <root>/Android/data/<pkg>/files → walk up to <root>.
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
                if (found != null && found.isDirectory) {
                    roots[found.name] = found
                }
            }
        } catch (_: Exception) {
        }
        // /storage/<UUID> direct probe (readable once the volume is mounted).
        try {
            val dirs = File("/storage").listFiles()
            if (dirs != null) {
                for (d in dirs) {
                    if (d.isDirectory && !roots.containsKey(d.name)) {
                        roots[d.name] = d
                    }
                }
            }
        } catch (_: Exception) {
        }
        return roots
    }

    /**
     * Best-effort EXTRA_INITIAL_URI hint for the system picker, built
     * from a plain filesystem path (a "primary:DCIM" style document id).
     * Null when the path is not a directory under the primary storage —
     * the picker then simply starts at its default location.
     */
    fun initialUriHint(path: String): Uri? {
        val f = try {
            File(path).canonicalFile
        } catch (_: Exception) {
            return null
        }
        if (!f.isDirectory) return null
        val primaryRoot = Environment.getExternalStorageDirectory() ?: return null
        val primaryCanon = try {
            primaryRoot.canonicalFile.path
        } catch (_: Exception) {
            return null
        }
        val relative = when {
            f.path == primaryCanon -> ""
            f.path.startsWith("$primaryCanon/") -> f.path.substring(primaryCanon.length + 1)
            else -> return null
        }
        return try {
            val docId = if (relative.isEmpty()) "primary:" else "primary:$relative"
            DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, docId)
        } catch (_: Exception) {
            null
        }
    }
}
