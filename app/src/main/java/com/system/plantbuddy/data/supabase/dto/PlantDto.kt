package com.system.plantbuddy.data.supabase.dto

import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.data.model.SoilPreference
import com.system.plantbuddy.domain.formatter.GrowthTimelineFormatter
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
    @SerialName("description")
    val description: String = "",
    @SerialName("photo_interval_days")
    val photoIntervalDays: Int = GrowthTimelineFormatter.DEFAULT_PHOTO_INTERVAL_DAYS,
    @SerialName("next_photo_time_millis")
    val nextPhotoTimeMillis: Long = 0L,
    @SerialName("soil_preference")
    val soilPreference: String? = null,
) {
    fun toDomain(): Plant = Plant(
        id = id,
        name = name,
        imageUri = imageUri,
        nextWateringTimeMillis = nextWateringTimeMillis,
        intervalMinutes = intervalMinutes,
        lastWateredTimeMillis = lastWateredTimeMillis,
        previousDeadlineMillis = previousDeadlineMillis,
        description = description,
        photoIntervalDays = photoIntervalDays,
        nextPhotoTimeMillis = nextPhotoTimeMillis,
        soilPreference = SoilPreference.fromStorageKey(soilPreference),
    )

    fun hasExplicitJournalFields(): Boolean =
        description.isNotBlank() ||
            (nextPhotoTimeMillis > 0L) ||
            (photoIntervalDays != GrowthTimelineFormatter.DEFAULT_PHOTO_INTERVAL_DAYS)

    fun hasExplicitSoilPreference(): Boolean = !soilPreference.isNullOrBlank()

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
            description = plant.description,
            photoIntervalDays = plant.photoIntervalDays,
            nextPhotoTimeMillis = plant.nextPhotoTimeMillis,
            soilPreference = plant.soilPreference.storageKey,
        )
    }
}

/**
 * Intermediate fallback DTO preserving Growth Timeline columns when Supabase has not yet
 * applied the Soil-First Care SQL migration (`soil_preference`).
 */
@Serializable
internal data class PreSoilPlantDto(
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
    @SerialName("description")
    val description: String = "",
    @SerialName("photo_interval_days")
    val photoIntervalDays: Int = GrowthTimelineFormatter.DEFAULT_PHOTO_INTERVAL_DAYS,
    @SerialName("next_photo_time_millis")
    val nextPhotoTimeMillis: Long = 0L,
) {
    companion object {
        fun fromDomain(plant: Plant, userId: String): PreSoilPlantDto = PreSoilPlantDto(
            id = plant.id,
            userId = userId,
            name = plant.name,
            imageUri = plant.imageUri,
            nextWateringTimeMillis = plant.nextWateringTimeMillis,
            intervalMinutes = plant.intervalMinutes,
            lastWateredTimeMillis = plant.lastWateredTimeMillis,
            previousDeadlineMillis = plant.previousDeadlineMillis,
            description = plant.description,
            photoIntervalDays = plant.photoIntervalDays,
            nextPhotoTimeMillis = plant.nextPhotoTimeMillis,
        )
    }
}

/**
 * Fallback DTO with original 8 columns so inserts/updates keep working if Supabase
 * has not yet applied the Growth Timeline SQL migration.
 */
@Serializable
internal data class LegacyPlantDto(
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
    companion object {
        fun fromDomain(plant: Plant, userId: String): LegacyPlantDto = LegacyPlantDto(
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
