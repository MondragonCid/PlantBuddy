package com.system.plantbuddy.feature.dashboard

import com.system.plantbuddy.data.model.GardenCircle
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.domain.formatter.PhotoCheckInStatus
import com.system.plantbuddy.domain.formatter.PlantTimelineSummary

enum class PlantFilterMode {
    ALL,
    NEEDS_WATER,
    SNAPSHOT_DUE,
}

data class PlantUiState(
    val statusText: String,
    val isWatered: Boolean,
    val canUndoWatering: Boolean,
    val photoStatus: PhotoCheckInStatus = PhotoCheckInStatus.Disabled,
)

interface DashboardContract {
    interface View {
        fun showPlants(plants: List<Plant>)
        fun showEmptyState(isSearchActive: Boolean)
        fun showError(message: String)
        fun navigateToLogin()
        fun showTimelines(summaries: List<PlantTimelineSummary>, dueCount: Int) = Unit
        fun showHeaderStats(thirstyCount: Int, photoDueCount: Int, totalPlants: Int) = Unit
        fun onCheckInSaved(plantName: String) = Unit
        fun onBatchWatered(count: Int) = Unit
        fun showCircles(circles: List<GardenCircle>, suggestedDisplayName: String) = Unit
        fun onCircleCreatedOrJoined(circle: GardenCircle, wasCreated: Boolean) = Unit
    }

    interface Presenter {
        fun loadPlants()
        fun verifySessionIfNeeded()
        fun isPlantActionInFlight(plantId: String): Boolean
        fun calculateTimeRemaining(nextWateringTimeMillis: Long): String
        fun getPlantUiState(plant: Plant): PlantUiState
        fun waterPlant(plant: Plant)
        fun waterAllDuePlants() = Unit
        fun redoWatering(plant: Plant)
        fun deletePlant(plant: Plant)
        fun searchPlants(query: String)
        fun setFilterMode(mode: PlantFilterMode) = Unit
        fun logout()
        fun recordPhotoCheckIn(
            plantId: String,
            localUri: String,
            caption: String,
            photoBytesProvider: suspend (String) -> ByteArray?,
            onFinished: (Boolean) -> Unit = {},
        ) = Unit
        fun createCircle(name: String, displayName: String) = Unit
        fun joinCircle(inviteCode: String, displayName: String) = Unit
    }
}
