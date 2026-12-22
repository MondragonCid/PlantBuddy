package com.system.plantbuddy.data.model

/**
 * Single dated snapshot stored in a plant's Growth Timeline.
 */
data class PlantPhoto(
    val id: String,
    val plantId: String,
    val imageUri: String,
    val caption: String = "",
    val takenAtMillis: Long,
)
