package com.system.plantbuddy.data.supabase.dto

import com.system.plantbuddy.data.model.CircleMessage
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class CircleMessageDto(
    val id: String,
    @SerialName("circle_id")
    val circleId: String,
    @SerialName("sender_user_id")
    val senderUserId: String,
    @SerialName("sender_display_name")
    val senderDisplayName: String,
    val body: String,
    @SerialName("plant_id")
    val plantId: String? = null,
    @SerialName("plant_name")
    val plantName: String = "",
    @SerialName("created_at_millis")
    val createdAtMillis: Long = 0L,
) {
    fun toDomain(currentUserId: String): CircleMessage = CircleMessage(
        id = id,
        circleId = circleId,
        senderUserId = senderUserId,
        senderDisplayName = senderDisplayName,
        body = body,
        plantId = plantId,
        plantName = plantName,
        createdAtMillis = createdAtMillis,
        isMine = senderUserId == currentUserId,
    )
}
