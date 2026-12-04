package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.core.model.MsgKey
import com.mohammadjafari.sortview.core.model.statusOf
import com.mohammadjafari.sortview.core.model.plus
import org.junit.Assert.assertEquals
import org.junit.Test

class StatusMessageTest {

    @Test
    fun domainMessagesStoreMsgKeysAndKeepPlaceholderArguments() {
        val message = statusOf(MsgKey.STATUS_FOUND_N, "n" to 7)
        val part = message.parts.single()

        assertEquals(MsgKey.STATUS_FOUND_N, part.msgKey)
        assertEquals(listOf("n" to 7), part.args)
        assertEquals(0, part.res)
    }

    @Test
    fun concatenationPreservesDomainAndAndroidMessageKeysInOrder() {
        val first = statusOf(MsgKey.MSG_QUEUED_N, "n" to 2)
        val second = statusOf(41)
        val joined = first + second

        assertEquals(2, joined.parts.size)
        assertEquals(MsgKey.MSG_QUEUED_N, joined.parts[0].msgKey)
        assertEquals(null, joined.parts[1].msgKey)
        assertEquals(41, joined.parts[1].res)
    }

    @Test
    fun messageKeyResourceNamesAreUnique() {
        val names = MsgKey.entries.map { it.resourceName }
        assertEquals(MsgKey.entries.size, names.toSet().size)
    }
}
