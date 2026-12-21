package com.system.plantbuddy.data

interface PlantPhotoStorage {
    suspend fun uploadPlantPhoto(plantId: String, jpegBytes: ByteArray): String?
    suspend fun downloadPlantPhoto(storageRef: String): ByteArray?
    suspend fun deletePlantPhoto(storageRef: String)
}

class NoOpPlantPhotoStorage : PlantPhotoStorage {
    override suspend fun uploadPlantPhoto(plantId: String, jpegBytes: ByteArray): String? = null
    override suspend fun downloadPlantPhoto(storageRef: String): ByteArray? = null
    override suspend fun deletePlantPhoto(storageRef: String) = Unit
}
