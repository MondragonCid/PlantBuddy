package com.system.plantbuddy.data.supabase

import com.system.plantbuddy.data.model.Plant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class PlantDto(
    val id: String,
    @SerialName("user_id")
    val userId: String,
    val name: String,
    @SerialName("image_uri")
    val imageUri: String = "",
    @SerialName("next_watering_time_millis")
    val nextWateringTimeMillis: Long,
    @SerialName("interval_minutes")
    val intervalMinutes: Int,
    @SerialName("last_watered_time_millis")
    val lastWateredTimeMillis: Long? = null,
    @SerialName("previous_deadline_millis")
    val previousDeadlineMillis: Long? = null,
) {
    fun toDomain(): Plant = Plant(
        id = id,
        name = name,
        imageUri = imageUri,
        nextWateringTimeMillis = nextWateringTimeMillis,
        intervalMinutes = intervalMinutes,
        lastWateredTimeMillis = lastWateredTimeMillis,
        previousDeadlineMillis = previousDeadlineMillis,
    )

    companion object {
        fun fromDomain(plant: Plant, userId: String): PlantDto = PlantDto(
            id = plant.id,
            userId = userId,
            name = plant.name,
            imageUri = plant.imageUri,
            nextWateringTimeMillis = plant.nextWateringTimeMillis,
            intervalMinutes = plant.intervalMinutes,
            lastWateredTimeMillis = plant.lastWateredTimeMillis,
            previousDeadlineMillis = plant.previousDeadlineMillis,
        )
    }
}
