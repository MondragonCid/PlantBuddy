package com.system.plantbuddy.data.repository

import com.system.plantbuddy.data.mock.DatabaseMock
import com.system.plantbuddy.data.model.Plant

interface PlantRepository {
    suspend fun getPlants(): List<Plant>
    suspend fun getPlantById(plantId: String): Plant?
    suspend fun getSharedPlantById(plantId: String): Plant? = getPlantById(plantId)
    suspend fun addPlant(plant: Plant)
    suspend fun updatePlant(plant: Plant)
    suspend fun deletePlant(plantId: String)
}

class MockPlantRepository : PlantRepository {
    override suspend fun getPlants(): List<Plant> = DatabaseMock.getPlants()

    override suspend fun getPlantById(plantId: String): Plant? = DatabaseMock.getPlantById(plantId)

    override suspend fun getSharedPlantById(plantId: String): Plant? = DatabaseMock.getPlantById(plantId)

    override suspend fun addPlant(plant: Plant) = DatabaseMock.addPlant(plant)

    override suspend fun updatePlant(plant: Plant) = DatabaseMock.updatePlant(plant)

    override suspend fun deletePlant(plantId: String) = DatabaseMock.deletePlant(plantId)
}
