package com.mohammadjafari.sortview.data.undo

import com.mohammadjafari.sortview.core.model.TransferFileFingerprint
import com.mohammadjafari.sortview.core.model.TransferJournalMilestone
import com.mohammadjafari.sortview.core.model.TransferJournalPort
import com.mohammadjafari.sortview.core.model.TransferJournalTicket
import com.mohammadjafari.sortview.core.model.TransferJournalUpdate
import java.io.File
import java.util.UUID

/** Bridges transfer checkpoints to the append-only durable per-file journal. */
class UndoJournalCoordinator(
    private val store: UndoJournalStore,
) : TransferJournalPort {

    /** Allocate round/ticket identities without disk IO. */
    fun newRoundId(): String = UUID.randomUUID().toString()

    fun newTicket(roundId: String): TransferJournalTicket =
        TransferJournalTicket(roundId, UUID.randomUUID().toString())

    /** PREPARED records for one queue batch share a single durable append. */
    override fun recordBatch(updates: List<TransferJournalUpdate>) {
        require(updates.all { it.milestone == TransferJournalMilestone.PREPARED }) {
            "recordBatch accepts PREPARED entries only"
        }
        updates.groupBy { it.ticket.roundId }.forEach { (roundId, batch) ->
            store.recordPreparedBatch(roundId, batch.map(::preparedEntry))
        }
    }

    override fun record(update: TransferJournalUpdate) {
        when (update.milestone) {
            TransferJournalMilestone.PREPARED -> recordBatch(listOf(update))
            TransferJournalMilestone.DESTINATION_RESERVED -> recordDestination(update)
            TransferJournalMilestone.RENAME_PREPARED -> recordRenamePrepared(update)
            TransferJournalMilestone.COPYING -> recordCopyStarted(update)
            TransferJournalMilestone.VERIFIED -> store.transitionEntry(
                update.ticket.roundId,
                update.ticket.entryId,
                JournalEntryState.VERIFIED,
                destinationFingerprint = update.destinationFingerprint.toJournalFingerprint(),
            )
            TransferJournalMilestone.SOURCE_REMOVED -> store.transitionEntryInMemory(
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

    private fun preparedEntry(update: TransferJournalUpdate): JournalEntry {
        val destinationDir = requireNotNull(update.destinationDirectory) {
            "PREPARED requires destinationDirectory"
        }
        val source = File(update.sourcePath)
        return JournalEntry(
            entryId = update.ticket.entryId,
            sourcePath = update.sourcePath,
            destinationPath = File(destinationDir, source.name).absolutePath,
            transferMode = JournalTransferMode.UNDECIDED,
        )
    }

    private fun recordDestination(update: TransferJournalUpdate) {
        store.updatePreparedEntryInMemory(
            roundId = update.ticket.roundId,
            entryId = update.ticket.entryId,
            destinationPath = requireNotNull(update.destinationPath) { "destination reservation requires a path" },
            sourceFingerprint = update.sourceFingerprint.toJournalFingerprint(),
        )
    }

    /** Durable immediately before hardlink/rename can remove the source. */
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
        store.updatePreparedEntryInMemory(
            update.ticket.roundId,
            update.ticket.entryId,
            transferMode = JournalTransferMode.COPY,
        )
        store.transitionEntryInMemory(
            update.ticket.roundId,
            update.ticket.entryId,
            JournalEntryState.COPYING,
        )
    }

    private fun recordRenamed(update: TransferJournalUpdate) {
        store.updatePreparedEntryInMemory(
            roundId = update.ticket.roundId,
            entryId = update.ticket.entryId,
            transferMode = JournalTransferMode.RENAME,
            destinationPath = requireNotNull(update.destinationPath) { "RENAMED requires destinationPath" },
            destinationFingerprint = update.destinationFingerprint.toJournalFingerprint(),
        )
        store.transitionEntryInMemory(
            update.ticket.roundId,
            update.ticket.entryId,
            JournalEntryState.RENAMED,
        )
    }

    private fun recordFailed(update: TransferJournalUpdate) {
        val entry = store.findEntry(update.ticket.roundId, update.ticket.entryId) ?: return
        if (entry.canTransitionTo(JournalEntryState.FAILED)) {
            store.transitionEntryInMemory(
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
