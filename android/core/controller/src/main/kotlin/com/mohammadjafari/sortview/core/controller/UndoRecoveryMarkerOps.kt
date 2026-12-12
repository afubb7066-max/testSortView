package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.TransferJournalTicket
import com.mohammadjafari.sortview.core.model.TransferRecoveryMarker
import com.mohammadjafari.sortview.core.model.TransferRecoveryMarkerCodec
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.BasicFileAttributes

/** Owns the identity-checked sidecars used while restoring a journaled transfer. */
internal object UndoRecoveryMarkerOps {
    fun isRegularFile(file: File): Boolean = try {
        Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS)
    } catch (_: Exception) {
        false
    }

    fun existsNoFollow(file: File): Boolean = try {
        Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS)
    } catch (_: Exception) {
        false
    }

    fun fileKey(file: File): String? = try {
        Files.readAttributes(file.toPath(), BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
            .fileKey()?.toString()?.takeIf(String::isNotBlank)
    } catch (_: Exception) {
        null
    }

    fun writeUndoMarker(target: File, ticket: TransferJournalTicket?, expectedFileKey: String) {
        if (ticket == null) return
        if (expectedFileKey.isBlank()) throw IOException("Could not verify undo destination identity")
        val marker = TransferRecoveryMarker(ticket.roundId, ticket.entryId, expectedFileKey)
        val markerFile = TransferRecoveryMarkerCodec.markerFile(target, ticket.entryId)
        try {
            FileChannel.open(markerFile.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE).use { channel ->
                val bytes = ByteBuffer.wrap(TransferRecoveryMarkerCodec.encode(marker))
                while (bytes.hasRemaining()) channel.write(bytes)
                channel.force(true)
            }
        } catch (error: Exception) {
            try {
                if (readUndoMarker(target, ticket) == marker) Files.deleteIfExists(markerFile.toPath())
            } catch (_: Exception) {
            }
            throw error
        }
    }

    fun isOwnedUndoTarget(target: File, ticket: TransferJournalTicket): Boolean {
        if (!isRegularFile(target)) return false
        val targetKey = fileKey(target) ?: return false
        return readUndoMarker(target, ticket)?.fileKey == targetKey
    }

    fun readUndoMarker(target: File, ticket: TransferJournalTicket): TransferRecoveryMarker? {
        val markerFile = TransferRecoveryMarkerCodec.markerFile(target, ticket.entryId)
        if (!isRegularFile(markerFile) || markerFile.length() > MAX_MARKER_BYTES) return null
        val marker = TransferRecoveryMarkerCodec.decode(markerFile.readBytes()) ?: return null
        return marker.takeIf { it.roundId == ticket.roundId && it.entryId == ticket.entryId }
    }

    fun cleanupUndoMarker(
        target: File,
        ticket: TransferJournalTicket?,
        expectedFileKey: String?,
    ): Boolean {
        if (ticket == null) return true
        val markerFile = TransferRecoveryMarkerCodec.markerFile(target, ticket.entryId)
        if (!existsNoFollow(markerFile)) return true
        return try {
            val marker = readUndoMarker(target, ticket) ?: return false
            if (expectedFileKey == null || marker.fileKey != expectedFileKey) return false
            Files.deleteIfExists(markerFile.toPath())
        } catch (_: Exception) {
            false
        }
    }

    private const val MAX_MARKER_BYTES = 16 * 1024L
}
