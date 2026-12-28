package com.system.plantbuddy.testutil

import com.system.plantbuddy.data.repository.PlantPhotoStorage

class FakePlantPhotoStorage(
    override val isCloudStorage: Boolean = true,
    private val uploadedRef: String? = "supabase-storage://plant-photos/user-1/plant.jpg",
    private val throwOnUpload: Boolean = false,
    private val uploadException: Exception? = null,
    private val downloadedBytes: ByteArray? = null,
) : PlantPhotoStorage {
    var uploadCount = 0
    val deletedRefs = mutableListOf<String>()

    override suspend fun uploadPlantPhoto(plantId: String, jpegBytes: ByteArray): String? {
        uploadCount++
        uploadException?.let { throw it }
        if (throwOnUpload) {
            throw RuntimeException("Storage upload failed")
        }
        return uploadedRef
    }

    override suspend fun downloadPlantPhoto(storageRef: String): ByteArray? = downloadedBytes

    override suspend fun deletePlantPhoto(storageRef: String) {
        deletedRefs.add(storageRef)
    }
}
