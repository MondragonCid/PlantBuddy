package com.system.plantbuddy.data

import com.system.plantbuddy.data.model.Plant

interface PlantRepository {
    fun getPlants(): List<Plant>
    fun addPlant(plant: Plant)
    fun updatePlant(plant: Plant)
    fun deletePlant(plantId: String)
}

class MockPlantRepository : PlantRepository {
    override fun getPlants(): List<Plant> = DatabaseMock.getPlants()

    override fun addPlant(plant: Plant) = DatabaseMock.addPlant(plant)

    override fun updatePlant(plant: Plant) = DatabaseMock.updatePlant(plant)

    override fun deletePlant(plantId: String) = DatabaseMock.deletePlant(plantId)
}
