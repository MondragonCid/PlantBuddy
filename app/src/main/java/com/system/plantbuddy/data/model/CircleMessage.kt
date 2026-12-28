package com.system.plantbuddy.data.model

data class CircleMessage(
    val id: String,
    val circleId: String,
    val senderUserId: String,
    val senderDisplayName: String,
    val body: String,
    val plantId: String? = null,
    val plantName: String = "",
    val createdAtMillis: Long,
    val isMine: Boolean,
) {
    val hasTaggedPlant: Boolean
        get() = !plantId.isNullOrBlank() || plantName.isNotBlank()
}

sealed interface CircleChatRealtimeEvent {
    data class MessageInserted(val message: CircleMessage) : CircleChatRealtimeEvent
    data class MessageDeleted(val messageId: String) : CircleChatRealtimeEvent
}
