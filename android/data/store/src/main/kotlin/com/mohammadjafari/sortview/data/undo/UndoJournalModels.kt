package com.mohammadjafari.sortview.data.undo

import kotlinx.serialization.Serializable

/** Physical transfer strategy determines which journal state path is legal. */
@Serializable
enum class JournalTransferMode {
    /** The worker has not yet selected the physical path (only valid at PREPARED). */
    UNDECIDED,
    COPY,
    RENAME,
}

/** Per-file write-ahead state; one entry never advances another entry in the same round. */
@Serializable
enum class JournalEntryState {
    PREPARED,
    COPYING,
    VERIFIED,
    SOURCE_REMOVED,
    RENAMED,
    COMMITTED,
    UNDOING,
    UNDONE,
    FAILED,
}

/** Small persisted fingerprint used to detect user edits before crash-recovered Undo. */
@Serializable
data class JournalFileFingerprint(
    val size: Long,
    val mtime: Long,
) {
    init {
        require(size >= 0L) { "fingerprint size must be non-negative" }
        require(mtime >= 0L) { "fingerprint mtime must be non-negative" }
    }
}

/** The durable state for one source/destination pair in a transfer round. */
@Serializable
data class JournalEntry(
    val entryId: String,
    val sourcePath: String,
    val destinationPath: String,
    val transferMode: JournalTransferMode,
    val state: JournalEntryState = JournalEntryState.PREPARED,
    val sourceFingerprint: JournalFileFingerprint? = null,
    val destinationFingerprint: JournalFileFingerprint? = null,
    val recoveryMarkerPath: String? = null,
    val undoDestinationPath: String? = null,
    val failureReason: String? = null,
) {
    init {
        require(entryId.isNotBlank()) { "entryId must not be blank" }
        require(sourcePath.isNotBlank()) { "sourcePath must not be blank" }
        require(destinationPath.isNotBlank()) { "destinationPath must not be blank" }
        require(state.isValidFor(transferMode)) { "$state is not valid for $transferMode" }
        require(recoveryMarkerPath == null || recoveryMarkerPath.isNotBlank()) {
            "recoveryMarkerPath must not be blank"
        }
        require(undoDestinationPath == null || undoDestinationPath.isNotBlank()) {
            "undoDestinationPath must not be blank"
        }
        require(state != JournalEntryState.UNDOING || undoDestinationPath != null) {
            "UNDOING entries require an undo destination"
        }
        require(failureReason == null || state == JournalEntryState.FAILED) {
            "failureReason is only valid for FAILED entries"
        }
    }

    /** Return a new entry if [nextState] is legal for this strategy and current state. */
    fun transitionTo(
        nextState: JournalEntryState,
        destinationFingerprint: JournalFileFingerprint? = null,
        failureReason: String? = null,
        undoDestinationPath: String? = null,
    ): JournalEntry {
        require(canTransitionTo(nextState)) {
            "illegal $transferMode journal transition: $state -> $nextState"
        }
        require(nextState == JournalEntryState.FAILED || failureReason == null) {
            "failureReason is only valid for FAILED entries"
        }
        require(
            destinationFingerprint == null || nextState in setOf(
                JournalEntryState.VERIFIED,
                JournalEntryState.RENAMED,
                JournalEntryState.COMMITTED,
            ),
        ) { "destination fingerprint is only recorded after a destination exists" }
        require(undoDestinationPath == null || nextState == JournalEntryState.UNDOING) {
            "undoDestinationPath is only set while an Undo is in progress"
        }
        return copy(
            state = nextState,
            destinationFingerprint = destinationFingerprint ?: this.destinationFingerprint,
            undoDestinationPath = undoDestinationPath ?: this.undoDestinationPath,
            failureReason = if (nextState == JournalEntryState.FAILED) failureReason else null,
        )
    }

    fun canTransitionTo(nextState: JournalEntryState): Boolean = when (transferMode) {
        JournalTransferMode.UNDECIDED ->
            state == JournalEntryState.PREPARED && nextState == JournalEntryState.FAILED
        JournalTransferMode.COPY -> when (state) {
            JournalEntryState.PREPARED -> nextState == JournalEntryState.COPYING || nextState == JournalEntryState.FAILED
            JournalEntryState.COPYING -> nextState == JournalEntryState.VERIFIED || nextState == JournalEntryState.FAILED
            JournalEntryState.VERIFIED -> nextState == JournalEntryState.SOURCE_REMOVED || nextState == JournalEntryState.FAILED
            // Once the source is removed, recovery must finalize rather than lose the undo record.
            JournalEntryState.SOURCE_REMOVED -> nextState == JournalEntryState.COMMITTED
            JournalEntryState.COMMITTED -> nextState == JournalEntryState.UNDOING || nextState == JournalEntryState.UNDONE
            JournalEntryState.UNDOING -> nextState == JournalEntryState.COMMITTED || nextState == JournalEntryState.UNDONE
            JournalEntryState.RENAMED,
            JournalEntryState.UNDONE,
            JournalEntryState.FAILED -> false
        }
        JournalTransferMode.RENAME -> when (state) {
            JournalEntryState.PREPARED -> nextState == JournalEntryState.RENAMED || nextState == JournalEntryState.FAILED
            // A successful rename is already an irreversible move; recovery finalizes it.
            JournalEntryState.RENAMED -> nextState == JournalEntryState.COMMITTED
            JournalEntryState.COMMITTED -> nextState == JournalEntryState.UNDOING || nextState == JournalEntryState.UNDONE
            JournalEntryState.UNDOING -> nextState == JournalEntryState.COMMITTED || nextState == JournalEntryState.UNDONE
            JournalEntryState.COPYING,
            JournalEntryState.VERIFIED,
            JournalEntryState.SOURCE_REMOVED,
            JournalEntryState.UNDONE,
            JournalEntryState.FAILED -> false
        }
    }

    private fun JournalEntryState.isValidFor(mode: JournalTransferMode): Boolean = when (mode) {
        JournalTransferMode.UNDECIDED -> this in setOf(JournalEntryState.PREPARED, JournalEntryState.FAILED)
        JournalTransferMode.COPY -> this != JournalEntryState.RENAMED
        JournalTransferMode.RENAME -> this !in setOf(
            JournalEntryState.COPYING,
            JournalEntryState.VERIFIED,
            JournalEntryState.SOURCE_REMOVED,
        )
    }
}

/** A durable group of file operations, each with its own state machine. */
@Serializable
data class JournalRound(
    val roundId: String,
    val createdAt: Long,
    val createdDirs: List<String> = emptyList(),
    val entries: List<JournalEntry> = emptyList(),
) {
    init {
        require(roundId.isNotBlank()) { "roundId must not be blank" }
        require(createdAt >= 0L) { "createdAt must be non-negative" }
        require(createdDirs.none(String::isBlank)) { "createdDirs must not contain blank paths" }
        require(createdDirs.distinct().size == createdDirs.size) { "createdDirs must be unique" }
        require(entries.map { it.entryId }.distinct().size == entries.size) { "entryId values must be unique per round" }
    }
}
