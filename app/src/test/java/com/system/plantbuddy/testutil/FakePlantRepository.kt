package com.system.plantbuddy.testutil

import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.data.repository.PlantRepository

class FakePlantRepository(
    initialPlants: List<Plant> = emptyList(),
    private val onGetPlants: suspend (List<Plant>) -> List<Plant> = { it },
    private val onGetPlantById: suspend (String, List<Plant>) -> Plant? = { id, items ->
        items.firstOrNull { it.id == id }
    },
    private val onAddPlant: suspend (Plant) -> Unit = {},
    private val onUpdatePlant: suspend (Plant) -> Unit = {},
    private val onDeletePlant: suspend (String) -> Unit = {},
) : PlantRepository {
    private val plants = initialPlants.toMutableList()
    var addCalls = 0
    var updateCalls = 0
    var deleteCalls = 0

    override suspend fun getPlants(): List<Plant> = onGetPlants(plants.toList())

    override suspend fun getPlantById(plantId: String): Plant? =
        onGetPlantById(plantId, plants.toList())

    override suspend fun getSharedPlantById(plantId: String): Plant? =
        getPlantById(plantId)

    override suspend fun addPlant(plant: Plant) {
        addCalls++
        onAddPlant(plant)
        plants.removeAll { it.id == plant.id }
        plants.add(plant)
    }

    override suspend fun updatePlant(plant: Plant) {
        updateCalls++
        onUpdatePlant(plant)
        plants.removeAll { it.id == plant.id }
        plants.add(plant)
    }

    override suspend fun deletePlant(plantId: String) {
        deleteCalls++
        onDeletePlant(plantId)
        plants.removeAll { it.id == plantId }
    }
}
