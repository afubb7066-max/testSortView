package com.mohammadjafari.sortview.transfer

/**
 * Perform the timeout shutdown in the required order: ask the queue to stop at safe boundaries,
 * remove the foreground notification, then stop the timed-out start request. Cleanup failures are
 * contained so they cannot prevent Android from receiving the stop signal inside its grace window.
 */
internal fun stopTransferServiceOnTimeout(
    startId: Int,
    cancelTransfers: () -> Unit,
    removeForegroundNotification: () -> Unit,
    stopSelf: (Int) -> Unit,
) {
    try {
        cancelTransfers()
    } catch (_: Exception) {
        // The service must still stop inside Android's timeout grace window.
    } finally {
        try {
            removeForegroundNotification()
        } catch (_: Exception) {
            // Stopping the timed-out start is more important than notification cleanup.
        } finally {
            stopSelf(startId)
        }
    }
}
