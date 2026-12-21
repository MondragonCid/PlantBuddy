package com.system.plantbuddy.feature.dashboard

import com.system.plantbuddy.data.model.Plant

data class PlantUiState(
    val statusText: String,
    val isWatered: Boolean,
    val canUndoWatering: Boolean,
)

interface DashboardContract {
    interface View {
        fun showPlants(plants: List<Plant>)
        fun showEmptyState(isSearchActive: Boolean)
        fun showError(message: String)
        fun navigateToLogin()
    }

    interface Presenter {
        fun loadPlants()
        fun verifySessionIfNeeded()
        fun isPlantActionInFlight(plantId: String): Boolean
        fun calculateTimeRemaining(nextWateringTimeMillis: Long): String
        fun getPlantUiState(plant: Plant): PlantUiState
        fun waterPlant(plant: Plant)
        fun redoWatering(plant: Plant)
        fun deletePlant(plant: Plant)
        fun searchPlants(query: String)
        fun logout()
    }
}
