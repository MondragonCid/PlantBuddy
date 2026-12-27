package com.system.plantbuddy.data.repository

interface PlantPhotoStorage {
    val isCloudStorage: Boolean
    suspend fun uploadPlantPhoto(plantId: String, jpegBytes: ByteArray): String?
    suspend fun uploadTimelinePhoto(plantId: String, photoId: String, jpegBytes: ByteArray): String? =
        uploadPlantPhoto(plantId, jpegBytes)
    suspend fun downloadPlantPhoto(storageRef: String): ByteArray?
    suspend fun deletePlantPhoto(storageRef: String)

    companion object {
        const val MAX_PHOTO_UPLOAD_BYTES = 2 * 1024 * 1024
    }
}

class NoOpPlantPhotoStorage : PlantPhotoStorage {
    override val isCloudStorage: Boolean = false
    override suspend fun uploadPlantPhoto(plantId: String, jpegBytes: ByteArray): String? = null
    override suspend fun uploadTimelinePhoto(plantId: String, photoId: String, jpegBytes: ByteArray): String? = null
    override suspend fun downloadPlantPhoto(storageRef: String): ByteArray? = null
    override suspend fun deletePlantPhoto(storageRef: String) = Unit
}
