package com.system.plantbuddy.data.repository

import com.system.plantbuddy.data.mock.DatabaseMock
import com.system.plantbuddy.data.model.PlantPhoto

interface PlantJournalRepository {
    suspend fun getPhotosForPlant(plantId: String): List<PlantPhoto>
    suspend fun getSharedPhotosForPlant(plantId: String): List<PlantPhoto> = getPhotosForPlant(plantId)
    suspend fun getAllPhotos(): List<PlantPhoto>
    suspend fun addPhoto(photo: PlantPhoto)
    suspend fun deletePhoto(photoId: String)
    suspend fun deletePhotosForPlant(plantId: String)
}

class MockPlantJournalRepository : PlantJournalRepository {
    override suspend fun getPhotosForPlant(plantId: String): List<PlantPhoto> =
        DatabaseMock.getPhotosForPlant(plantId)

    override suspend fun getSharedPhotosForPlant(plantId: String): List<PlantPhoto> =
        DatabaseMock.getPhotosForPlant(plantId)

    override suspend fun getAllPhotos(): List<PlantPhoto> =
        DatabaseMock.getAllPhotos()

    override suspend fun addPhoto(photo: PlantPhoto) {
        DatabaseMock.addPlantPhoto(photo)
    }

    override suspend fun deletePhoto(photoId: String) {
        DatabaseMock.deletePlantPhoto(photoId)
    }

    override suspend fun deletePhotosForPlant(plantId: String) {
        DatabaseMock.deletePhotosForPlant(plantId)
    }
}
