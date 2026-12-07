package com.mohammadjafari.sortview.core.model

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest

/** Identity written beside a destination while a journaled transfer is in flight. */
data class TransferRecoveryMarker(
    val roundId: String,
    val entryId: String,
    /** Identity of the currently reserved/partial target, or the moved file for Undo markers. */
    val fileKey: String,
    /** Source identity expected at the destination after a successful rename. */
    val movedFileKey: String? = null,
)

/** Shared, versioned encoding for operation-owned partial-file markers. */
object TransferRecoveryMarkerCodec {
    private const val MAGIC = "SortView transfer recovery marker"
    private const val VERSION = 2
    private const val MAX_MARKER_BYTES = 16 * 1024

    /** Marker names are unique per journal entry and kept beside the destination. */
    fun markerFile(destination: File, entryId: String): File {
        require(entryId.isNotBlank()) { "entryId must not be blank" }
        val parent = requireNotNull(destination.absoluteFile.parentFile) { "destination must have a parent" }
        val digest = MessageDigest.getInstance("SHA-256").digest(entryId.toByteArray(Charsets.UTF_8))
        val token = digest.joinToString("") { byte ->
            (byte.toInt() and 0xff).toString(16).padStart(2, '0')
        }
        return File(parent, ".sortview-$token.recovery")
    }

    fun encode(marker: TransferRecoveryMarker): ByteArray {
        require(marker.roundId.isNotBlank()) { "roundId must not be blank" }
        require(marker.entryId.isNotBlank()) { "entryId must not be blank" }
        require(marker.fileKey.isNotBlank()) { "fileKey must not be blank" }
        require(marker.movedFileKey == null || marker.movedFileKey.isNotBlank()) {
            "movedFileKey must not be blank"
        }
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { output ->
            output.writeUTF(MAGIC)
            output.writeInt(VERSION)
            output.writeUTF(marker.roundId)
            output.writeUTF(marker.entryId)
            output.writeUTF(marker.fileKey)
            output.writeBoolean(marker.movedFileKey != null)
            marker.movedFileKey?.let { output.writeUTF(it) }
        }
        return bytes.toByteArray()
    }

    fun decode(bytes: ByteArray): TransferRecoveryMarker? {
        if (bytes.isEmpty() || bytes.size > MAX_MARKER_BYTES) return null
        return try {
            DataInputStream(ByteArrayInputStream(bytes)).use { input ->
                if (input.readUTF() != MAGIC) return null
                val version = input.readInt()
                if (version !in 1..VERSION) return null
                val roundId = input.readUTF()
                val entryId = input.readUTF()
                val fileKey = input.readUTF()
                val movedFileKey = if (version >= 2 && input.readBoolean()) input.readUTF() else null
                val marker = TransferRecoveryMarker(roundId, entryId, fileKey, movedFileKey)
                if (input.available() != 0 || marker.roundId.isBlank() || marker.entryId.isBlank() || marker.fileKey.isBlank() ||
                    marker.movedFileKey?.isBlank() == true
                ) {
                    null
                } else {
                    marker
                }
            }
        } catch (_: Exception) {
            null
        }
    }
}
