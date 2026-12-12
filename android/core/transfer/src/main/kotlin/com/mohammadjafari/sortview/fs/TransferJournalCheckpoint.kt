package com.mohammadjafari.sortview.fs

import com.mohammadjafari.sortview.core.model.TransferFileFingerprint
import com.mohammadjafari.sortview.core.model.TransferJournalMilestone
import com.mohammadjafari.sortview.core.model.TransferJournalPort
import com.mohammadjafari.sortview.core.model.TransferJournalTicket
import com.mohammadjafari.sortview.core.model.TransferJournalUpdate
import com.mohammadjafari.sortview.core.model.TransferRecoveryMarkerCodec
import java.io.File

/** Per-enqueued-file adapter for synchronous, safety-boundary checkpoints. */
internal class TransferJournalCheckpoint(
    private val port: TransferJournalPort,
    val ticket: TransferJournalTicket,
    sourcePath: String,
    destinationDirectory: String,
    private val writeFailureMessage: String,
) {
    private val sourcePath = File(sourcePath).absolutePath
    private val destinationDirectory = File(destinationDirectory).absolutePath

    fun preparedUpdate(): TransferJournalUpdate = TransferJournalUpdate(
        ticket = ticket,
        milestone = TransferJournalMilestone.PREPARED,
        sourcePath = sourcePath,
        destinationDirectory = destinationDirectory,
    )

    fun recoveryMarkerPath(destination: File): String =
        TransferRecoveryMarkerCodec.markerFile(destination, ticket.entryId).absolutePath

    fun deferRecoveryMarkerCleanupUntilCommitFlush(): Boolean =
        port.deferRecoveryMarkerCleanupUntilCommitFlush()

    fun recordCreatedDirectory(directory: File) {
        try {
            port.recordCreatedDirectory(ticket.roundId, directory.absolutePath)
        } catch (error: Exception) {
            throw error.asUndoJournalWriteFailure(writeFailureMessage)
        }
    }

    fun record(
        milestone: TransferJournalMilestone,
        destination: File? = null,
        sourceFingerprint: TransferFileFingerprint? = null,
        destinationFingerprint: TransferFileFingerprint? = null,
        recoveryMarkerPath: String? = null,
        failureReason: String? = null,
        bestEffort: Boolean = false,
    ): Boolean {
        val update = TransferJournalUpdate(
            ticket = ticket,
            milestone = milestone,
            sourcePath = sourcePath,
            destinationDirectory = destinationDirectory,
            destinationPath = destination?.absolutePath,
            sourceFingerprint = sourceFingerprint,
            destinationFingerprint = destinationFingerprint,
            recoveryMarkerPath = recoveryMarkerPath,
            failureReason = failureReason,
        )
        return try {
            port.record(update)
            true
        } catch (error: Exception) {
            if (!bestEffort) throw error.asUndoJournalWriteFailure(writeFailureMessage)
            false
        }
    }
}

internal fun File.journalFingerprint() = TransferFileFingerprint(length(), lastModified())
