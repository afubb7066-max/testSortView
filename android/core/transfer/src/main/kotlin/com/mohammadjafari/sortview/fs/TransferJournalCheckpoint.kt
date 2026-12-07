package com.mohammadjafari.sortview.fs

import com.mohammadjafari.sortview.core.model.TransferFileFingerprint
import com.mohammadjafari.sortview.core.model.TransferJournalMilestone
import com.mohammadjafari.sortview.core.model.TransferJournalPort
import com.mohammadjafari.sortview.core.model.TransferJournalTicket
import com.mohammadjafari.sortview.core.model.TransferJournalUpdate
import java.io.File

/** Per-enqueued-file adapter that emits synchronous write-ahead checkpoints. */
internal class TransferJournalCheckpoint(
    private val port: TransferJournalPort,
    private val ticket: TransferJournalTicket,
    sourcePath: String,
    destinationDirectory: String,
) {
    private val sourcePath = File(sourcePath).absolutePath
    private val destinationDirectory = File(destinationDirectory).absolutePath

    fun record(
        milestone: TransferJournalMilestone,
        destination: File? = null,
        sourceFingerprint: TransferFileFingerprint? = null,
        destinationFingerprint: TransferFileFingerprint? = null,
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
            failureReason = failureReason,
        )
        return try {
            port.record(update)
            true
        } catch (error: Exception) {
            if (!bestEffort) throw error
            false
        }
    }
}

internal fun File.journalFingerprint() = TransferFileFingerprint(length(), lastModified())
