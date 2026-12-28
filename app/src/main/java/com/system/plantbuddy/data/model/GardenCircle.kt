package com.system.plantbuddy.data.model

import com.system.plantbuddy.domain.formatter.PlantTimelineSummary

data class GardenCircle(
    val id: String,
    val name: String,
    val inviteCode: String,
    val ownerUserId: String,
    val isCurrentUserOwner: Boolean,
    val memberCount: Int = 1,
    val sharedPlantCount: Int = 0,
    val createdAtMillis: Long = 0L,
)

data class CircleMember(
    val circleId: String,
    val userId: String,
    val displayName: String,
    val isOwner: Boolean,
    val joinedAtMillis: Long = 0L,
)

data class SharedCirclePlant(
    val circleId: String,
    val plant: Plant,
    val ownerUserId: String,
    val ownerDisplayName: String,
    val isOwnedByCurrentUser: Boolean,
    val timelineSummary: PlantTimelineSummary,
)

data class CircleFeedData(
    val circle: GardenCircle,
    val members: List<CircleMember>,
    val sharedPlants: List<SharedCirclePlant>,
    val mySharedPlantIds: Set<String>,
)
