package com.system.plantbuddy.data.repository

import com.system.plantbuddy.data.mock.DatabaseMock
import com.system.plantbuddy.data.model.CircleChatRealtimeEvent
import com.system.plantbuddy.data.model.CircleMessage
import kotlinx.coroutines.flow.Flow

interface CircleChatRepository {
    suspend fun getMessages(circleId: String, limit: Int = 100): List<CircleMessage>

    suspend fun sendMessage(
        circleId: String,
        body: String,
        plantId: String? = null,
        plantName: String = "",
        nowMillis: Long = System.currentTimeMillis(),
    ): CircleMessage

    suspend fun deleteMessage(circleId: String, messageId: String)

    fun observeCircleMessages(circleId: String): Flow<CircleChatRealtimeEvent>
}

class MockCircleChatRepository : CircleChatRepository {
    override suspend fun getMessages(circleId: String, limit: Int): List<CircleMessage> =
        DatabaseMock.getCircleMessages(circleId = circleId, limit = limit)

    override suspend fun sendMessage(
        circleId: String,
        body: String,
        plantId: String?,
        plantName: String,
        nowMillis: Long,
    ): CircleMessage = DatabaseMock.sendCircleMessage(
        circleId = circleId,
        body = body,
        plantId = plantId,
        plantName = plantName,
        nowMillis = nowMillis,
    )

    override suspend fun deleteMessage(circleId: String, messageId: String) {
        DatabaseMock.deleteCircleMessage(circleId = circleId, messageId = messageId)
    }

    override fun observeCircleMessages(circleId: String): Flow<CircleChatRealtimeEvent> =
        DatabaseMock.observeCircleMessages(circleId)
}
