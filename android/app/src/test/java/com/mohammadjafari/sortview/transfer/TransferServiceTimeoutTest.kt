package com.mohammadjafari.sortview.transfer

import org.junit.Assert.assertEquals
import org.junit.Test

class TransferServiceTimeoutTest {

    @Test
    fun `timeout cancels queue then removes notification and stops the timed out start`() {
        val calls = mutableListOf<String>()

        stopTransferServiceOnTimeout(
            startId = 42,
            cancelTransfers = { calls += "cancel" },
            removeForegroundNotification = { calls += "remove-notification" },
            stopSelf = { calls += "stop:$it" },
        )

        assertEquals(listOf("cancel", "remove-notification", "stop:42"), calls)
    }

    @Test
    fun `timeout still removes notification and stops service if queue cancellation fails`() {
        val calls = mutableListOf<String>()

        stopTransferServiceOnTimeout(
            startId = 7,
            cancelTransfers = {
                calls += "cancel"
                error("simulated queue cancellation failure")
            },
            removeForegroundNotification = { calls += "remove-notification" },
            stopSelf = { calls += "stop:$it" },
        )

        assertEquals(listOf("cancel", "remove-notification", "stop:7"), calls)
    }

    @Test
    fun `timeout stops the timed out start even if notification removal fails`() {
        val calls = mutableListOf<String>()

        stopTransferServiceOnTimeout(
            startId = 19,
            cancelTransfers = { calls += "cancel" },
            removeForegroundNotification = {
                calls += "remove-notification"
                error("simulated notification cleanup failure")
            },
            stopSelf = { calls += "stop:$it" },
        )

        assertEquals(listOf("cancel", "remove-notification", "stop:19"), calls)
    }
}
