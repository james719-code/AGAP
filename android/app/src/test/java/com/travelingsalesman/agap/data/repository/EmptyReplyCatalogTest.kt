package com.travelingsalesman.agap.data.repository

import com.travelingsalesman.agap.data.local.dao.PredefinedMessageDao
import com.travelingsalesman.agap.data.local.entity.PredefinedMessageEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class EmptyReplyCatalogTest {

    @Test
    fun emptyServerCatalogKeepsTheBuiltInReplies() = runBlocking {
        val dao = FakeMessageDao(listOf(reply(1), reply(2)))

        dao.replaceMessages(emptyList())

        assertEquals(listOf(1, 2), dao.rows.map { it.id })
    }

    @Test
    fun serverCatalogReplacesRepliesAnAdminRemoved() = runBlocking {
        val dao = FakeMessageDao(listOf(reply(1), reply(2)))

        dao.replaceMessages(listOf(reply(2), reply(3)))

        assertEquals(listOf(2, 3), dao.rows.map { it.id })
    }

    private fun reply(id: Int) = PredefinedMessageEntity(
        id = id, code = "REPLY_$id", protocolCode = id, messageText = "Reply $id", messageType = "ACK", isActive = true
    )

    private class FakeMessageDao(var rows: List<PredefinedMessageEntity>) : PredefinedMessageDao {
        override suspend fun insertMessages(messages: List<PredefinedMessageEntity>) { rows = rows + messages }
        override suspend fun deleteAll() { rows = emptyList() }
        override suspend fun getAllMessages() = rows
        override fun getAllMessagesFlow(): Flow<List<PredefinedMessageEntity>> = flowOf(rows)
        override fun getActiveReplyMessagesFlow(): Flow<List<PredefinedMessageEntity>> = flowOf(rows)
        override suspend fun getMessageByCode(code: String) = rows.firstOrNull { it.code == code }
        override suspend fun getMessageByProtocolCode(protocolCode: Int) = rows.firstOrNull { it.protocolCode == protocolCode }
    }
}
