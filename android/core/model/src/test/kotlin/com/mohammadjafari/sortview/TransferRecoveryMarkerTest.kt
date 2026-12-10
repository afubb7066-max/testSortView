package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.core.model.TransferRecoveryMarker
import com.mohammadjafari.sortview.core.model.TransferRecoveryMarkerCodec
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TransferRecoveryMarkerTest {

    @Test
    fun `version two marker round trips moved file identity`() {
        val marker = TransferRecoveryMarker("round", "entry", "reserved-inode", "moved-inode")

        assertEquals(marker, TransferRecoveryMarkerCodec.decode(TransferRecoveryMarkerCodec.encode(marker)))
    }

    @Test
    fun `version one marker remains readable`() {
        val bytes = ByteArrayOutputStream().also { buffer ->
            DataOutputStream(buffer).use { output ->
                output.writeUTF("SortView transfer recovery marker")
                output.writeInt(1)
                output.writeUTF("round-v1")
                output.writeUTF("entry-v1")
                output.writeUTF("inode-v1")
            }
        }.toByteArray()

        assertEquals(
            TransferRecoveryMarker("round-v1", "entry-v1", "inode-v1"),
            TransferRecoveryMarkerCodec.decode(bytes),
        )
    }

    @Test
    fun `marker rejects trailing bytes`() {
        val bytes = TransferRecoveryMarkerCodec.encode(TransferRecoveryMarker("round", "entry", "inode")) + byteArrayOf(0)

        assertNull(TransferRecoveryMarkerCodec.decode(bytes))
    }
}
