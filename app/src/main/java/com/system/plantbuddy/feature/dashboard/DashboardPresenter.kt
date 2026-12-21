package com.system.plantbuddy.feature.dashboard

import com.system.plantbuddy.data.AuthRepository
import com.system.plantbuddy.data.MockAuthRepository
import com.system.plantbuddy.data.MockPlantRepository
import com.system.plantbuddy.data.NoOpPlantPhotoStorage
import com.system.plantbuddy.data.PlantPhotoStorage
import com.system.plantbuddy.data.PlantRepository
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.notification.WateringAlarmScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class DashboardPresenter(
    private val view: DashboardContract.View,
    private val scheduler: WateringAlarmScheduler,
    private val scope: CoroutineScope,
    private val plantRepository: PlantRepository = MockPlantRepository(),
    private val authRepository: AuthRepository = MockAuthRepository(),
    private val photoStorage: PlantPhotoStorage = NoOpPlantPhotoStorage(),
    private val clock: () -> Long = { System.currentTimeMillis() },
) : DashboardContract.Presenter {

    private var cachedPlants: List<Plant> = emptyList()
    private var currentQuery: String = ""

    override fun loadPlants() {
        scope.launch {
            try {
                cachedPlants = plantRepository.getPlants()
                applyFilterAndRender()
            } catch (e: Exception) {
                view.showError(friendlyError(e, "Unable to load plants."))
            }
        }
    }

    override fun calculateTimeRemaining(nextWateringTimeMillis: Long): String =
        formatTime(nextWateringTimeMillis - clock())

    override fun getPlantUiState(plant: Plant): PlantUiState {
        val now = clock()
        return PlantUiState(
            statusText = formatTime(plant.nextWateringTimeMillis - now),
            isWatered = plant.isWateredAt(now),
            canUndoWatering = plant.canUndoWateringAt(now),
        )
    }

    override fun waterPlant(plant: Plant) {
        val now = clock()
        val updatedPlant = plant.copy(
            previousDeadlineMillis = plant.nextWateringTimeMillis,
            nextWateringTimeMillis = now + (plant.intervalMinutes * MILLIS_PER_MINUTE),
            lastWateredTimeMillis = now,
        )

        scope.launch {
            try {
                plantRepository.updatePlant(updatedPlant)
                cachedPlants = cachedPlants.map { if (it.id == updatedPlant.id) updatedPlant else it }
                scheduler.schedule(updatedPlant)
                applyFilterAndRender()
            } catch (e: Exception) {
                view.showError(friendlyError(e, "Unable to update watering status."))
            }
        }
    }

    override fun redoWatering(plant: Plant) {
        val oldDeadline = plant.previousDeadlineMillis ?: return
        val updatedPlant = plant.copy(
            nextWateringTimeMillis = oldDeadline,
            previousDeadlineMillis = null,
        )

        scope.launch {
            try {
                plantRepository.updatePlant(updatedPlant)
                cachedPlants = cachedPlants.map { if (it.id == updatedPlant.id) updatedPlant else it }
                if (oldDeadline > clock()) {
                    scheduler.schedule(updatedPlant)
                } else {
                    scheduler.cancel(updatedPlant.id)
                }
                applyFilterAndRender()
            } catch (e: Exception) {
                view.showError(friendlyError(e, "Unable to undo watering."))
            }
        }
    }

    override fun deletePlant(plant: Plant) {
        scope.launch {
            try {
                scheduler.cancel(plant.id)
                plantRepository.deletePlant(plant.id)
                if (plant.imageUri.isNotBlank()) {
                    photoStorage.deletePlantPhoto(plant.imageUri)
                }
                cachedPlants = cachedPlants.filterNot { it.id == plant.id }
                applyFilterAndRender()
            } catch (e: Exception) {
                view.showError(friendlyError(e, "Unable to delete plant."))
            }
        }
    }

    override fun searchPlants(query: String) {
        currentQuery = query.trim()
        applyFilterAndRender()
    }

    override fun logout() {
        scope.launch {
            authRepository.signOut()
            view.navigateToLogin()
        }
    }

    private fun applyFilterAndRender() {
        val filteredPlants = if (currentQuery.isEmpty()) {
            cachedPlants
        } else {
            cachedPlants.filter { (_, name) -> name.contains(currentQuery, ignoreCase = true) }
        }

        if (filteredPlants.isEmpty()) {
            view.showEmptyState(isSearchActive = currentQuery.isNotEmpty() && cachedPlants.isNotEmpty())
        } else {
            view.showPlants(filteredPlants)
        }
    }

    private fun formatTime(timeDifference: Long): String {
        if (timeDifference <= 0L) return "Needs Water!"

        val totalSeconds = (timeDifference + 999L) / 1000L
        val days = totalSeconds / SECONDS_PER_DAY
        val remainingAfterDays = totalSeconds % SECONDS_PER_DAY
        val hours = remainingAfterDays / SECONDS_PER_HOUR
        val remainingAfterHours = remainingAfterDays % SECONDS_PER_HOUR
        val minutes = remainingAfterHours / SECONDS_PER_MINUTE
        val seconds = remainingAfterHours % SECONDS_PER_MINUTE

        return when {
            days > 0L -> "In ${days}d ${hours}h"
            hours > 0L -> "In ${hours}h ${minutes}m"
            minutes > 0L -> "In ${minutes}m ${seconds}s"
            else -> "In ${seconds}s"
        }
    }

    private fun friendlyError(error: Exception, fallback: String): String =
        error.message?.lineSequence()?.firstOrNull()?.take(120)?.takeIf { it.isNotBlank() } ?: fallback

    companion object {
        private const val MILLIS_PER_MINUTE = 60_000L
        private const val SECONDS_PER_MINUTE = 60L
        private const val SECONDS_PER_HOUR = 3600L
        private const val SECONDS_PER_DAY = 86_400L
    }
}
