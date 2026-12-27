package com.system.plantbuddy.data.supabase.dto

import com.system.plantbuddy.data.model.PlantPhoto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class PlantPhotoDto(
    val id: String,
    @SerialName("plant_id")
    val plantId: String,
    @SerialName("user_id")
    val userId: String,
    @SerialName("image_uri")
    val imageUri: String,
    val caption: String = "",
    @SerialName("taken_at_millis")
    val takenAtMillis: Long,
) {
    fun toDomain(): PlantPhoto = PlantPhoto(
        id = id,
        plantId = plantId,
        imageUri = imageUri,
        caption = caption,
        takenAtMillis = takenAtMillis,
    )

    companion object {
        fun fromDomain(photo: PlantPhoto, userId: String): PlantPhotoDto = PlantPhotoDto(
            id = photo.id,
            plantId = photo.plantId,
            userId = userId,
            imageUri = photo.imageUri,
            caption = photo.caption,
            takenAtMillis = photo.takenAtMillis,
        )
    }
}
