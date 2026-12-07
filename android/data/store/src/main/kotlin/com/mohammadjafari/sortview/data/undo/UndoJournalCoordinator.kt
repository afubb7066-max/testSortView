package com.mohammadjafari.sortview.data.undo

import com.mohammadjafari.sortview.core.model.TransferFileFingerprint
import com.mohammadjafari.sortview.core.model.TransferJournalMilestone
import com.mohammadjafari.sortview.core.model.TransferJournalPort
import com.mohammadjafari.sortview.core.model.TransferJournalTicket
import com.mohammadjafari.sortview.core.model.TransferJournalUpdate
import java.io.File
import java.util.UUID

/** Bridges lossless worker checkpoints to the durable per-file journal. */
class UndoJournalCoordinator(
    private val store: UndoJournalStore,
) : TransferJournalPort {

    /** Allocate round/ticket identities without disk IO; the worker persists PREPARED on IO. */
    fun newRoundId(): String = UUID.randomUUID().toString()

    fun newTicket(roundId: String): TransferJournalTicket =
        TransferJournalTicket(roundId, UUID.randomUUID().toString())

    override fun record(update: TransferJournalUpdate) {
        when (update.milestone) {
            TransferJournalMilestone.PREPARED -> recordPrepared(update)
            TransferJournalMilestone.DESTINATION_RESERVED -> recordDestination(update)
            TransferJournalMilestone.RENAME_PREPARED -> recordRenamePrepared(update)
            TransferJournalMilestone.COPYING -> recordCopyStarted(update)
            TransferJournalMilestone.VERIFIED -> store.transitionEntry(
                update.ticket.roundId,
                update.ticket.entryId,
                JournalEntryState.VERIFIED,
                destinationFingerprint = update.destinationFingerprint.toJournalFingerprint(),
            )
            TransferJournalMilestone.SOURCE_REMOVED -> store.transitionEntry(
                update.ticket.roundId,
                update.ticket.entryId,
                JournalEntryState.SOURCE_REMOVED,
            )
            TransferJournalMilestone.RENAMED -> recordRenamed(update)
            TransferJournalMilestone.COMMITTED -> store.transitionEntry(
                update.ticket.roundId,
                update.ticket.entryId,
                JournalEntryState.COMMITTED,
            )
            TransferJournalMilestone.FAILED -> recordFailed(update)
        }
    }

    private fun recordPrepared(update: TransferJournalUpdate) {
        val destinationDir = requireNotNull(update.destinationDirectory) { "PREPARED requires destinationDirectory" }
        val source = File(update.sourcePath)
        store.recordPrepared(
            update.ticket.roundId,
            JournalEntry(
                entryId = update.ticket.entryId,
                sourcePath = update.sourcePath,
                destinationPath = File(destinationDir, source.name).absolutePath,
                transferMode = JournalTransferMode.UNDECIDED,
            ),
        )
    }

    private fun recordDestination(update: TransferJournalUpdate) {
        store.updatePreparedEntry(
            roundId = update.ticket.roundId,
            entryId = update.ticket.entryId,
            destinationPath = requireNotNull(update.destinationPath) { "destination reservation requires a path" },
            sourceFingerprint = update.sourceFingerprint.toJournalFingerprint(),
        )
    }

    private fun recordRenamePrepared(update: TransferJournalUpdate) {
        val sourceFingerprint = requireNotNull(update.sourceFingerprint) {
            "RENAME_PREPARED requires a source fingerprint"
        }
        store.updatePreparedEntry(
            roundId = update.ticket.roundId,
            entryId = update.ticket.entryId,
            transferMode = JournalTransferMode.RENAME,
            destinationPath = requireNotNull(update.destinationPath) { "RENAME_PREPARED requires destinationPath" },
            sourceFingerprint = sourceFingerprint.toJournalFingerprint(),
        )
    }

    private fun recordCopyStarted(update: TransferJournalUpdate) {
        store.updatePreparedEntry(
            update.ticket.roundId,
            update.ticket.entryId,
            transferMode = JournalTransferMode.COPY,
        )
        store.transitionEntry(
            update.ticket.roundId,
            update.ticket.entryId,
            JournalEntryState.COPYING,
        )
    }

    private fun recordRenamed(update: TransferJournalUpdate) {
        store.updatePreparedEntry(
            roundId = update.ticket.roundId,
            entryId = update.ticket.entryId,
            transferMode = JournalTransferMode.RENAME,
            destinationPath = requireNotNull(update.destinationPath) { "RENAMED requires destinationPath" },
            destinationFingerprint = update.destinationFingerprint.toJournalFingerprint(),
        )
        store.transitionEntry(
            update.ticket.roundId,
            update.ticket.entryId,
            JournalEntryState.RENAMED,
        )
    }

    private fun recordFailed(update: TransferJournalUpdate) {
        val entry = store.findRound(update.ticket.roundId)
            ?.entries
            ?.firstOrNull { it.entryId == update.ticket.entryId }
            ?: return
        if (entry.canTransitionTo(JournalEntryState.FAILED)) {
            store.transitionEntry(
                update.ticket.roundId,
                update.ticket.entryId,
                JournalEntryState.FAILED,
                failureReason = update.failureReason ?: "Transfer failed",
            )
        }
    }

    private fun TransferFileFingerprint?.toJournalFingerprint(): JournalFileFingerprint? =
        this?.let { JournalFileFingerprint(size = it.size, mtime = it.mtime) }
}
