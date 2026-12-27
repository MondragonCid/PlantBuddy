package com.system.plantbuddy.data.supabase.dto

import com.system.plantbuddy.data.model.CircleMember
import com.system.plantbuddy.data.model.GardenCircle
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class GardenCircleDto(
    val id: String,
    val name: String,
    @SerialName("invite_code")
    val inviteCode: String,
    @SerialName("owner_user_id")
    val ownerUserId: String,
    @SerialName("created_at_millis")
    val createdAtMillis: Long = 0L,
) {
    fun toDomain(
        currentUserId: String,
        memberCount: Int = 1,
        sharedPlantCount: Int = 0,
    ): GardenCircle = GardenCircle(
        id = id,
        name = name,
        inviteCode = inviteCode,
        ownerUserId = ownerUserId,
        isCurrentUserOwner = ownerUserId == currentUserId,
        memberCount = memberCount,
        sharedPlantCount = sharedPlantCount,
        createdAtMillis = createdAtMillis,
    )
}

@Serializable
data class CircleMemberDto(
    @SerialName("circle_id")
    val circleId: String,
    @SerialName("user_id")
    val userId: String,
    @SerialName("display_name")
    val displayName: String,
    val role: String = "member",
    @SerialName("joined_at_millis")
    val joinedAtMillis: Long = 0L,
) {
    fun toDomain(): CircleMember = CircleMember(
        circleId = circleId,
        userId = userId,
        displayName = displayName,
        isOwner = role.equals("owner", ignoreCase = true),
        joinedAtMillis = joinedAtMillis,
    )
}

@Serializable
data class CirclePlantLinkDto(
    @SerialName("circle_id")
    val circleId: String,
    @SerialName("plant_id")
    val plantId: String,
    @SerialName("owner_user_id")
    val ownerUserId: String,
    @SerialName("shared_at_millis")
    val sharedAtMillis: Long = 0L,
)

@Serializable
data class CreateCircleRpcParams(
    @SerialName("p_circle_id")
    val circleId: String,
    @SerialName("p_name")
    val name: String,
    @SerialName("p_invite_code")
    val inviteCode: String,
    @SerialName("p_display_name")
    val displayName: String,
    @SerialName("p_now_millis")
    val nowMillis: Long,
)

@Serializable
data class JoinCircleRpcParams(
    @SerialName("p_invite_code")
    val inviteCode: String,
    @SerialName("p_display_name")
    val displayName: String,
    @SerialName("p_now_millis")
    val nowMillis: Long,
)

@Serializable
data class LeaveCircleRpcParams(
    @SerialName("p_circle_id")
    val circleId: String,
)

@Serializable
data class RenameCircleUpdateDto(
    val name: String,
)
