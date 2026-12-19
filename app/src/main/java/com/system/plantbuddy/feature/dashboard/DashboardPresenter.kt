package com.system.plantbuddy.feature.dashboard

import com.system.plantbuddy.data.MockPlantRepository
import com.system.plantbuddy.data.PlantRepository
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.notification.WateringAlarmScheduler

class DashboardPresenter(
    private val view: DashboardContract.View,
    private val scheduler: WateringAlarmScheduler,
    private val plantRepository: PlantRepository = MockPlantRepository(),
    private val clock: () -> Long = { System.currentTimeMillis() },
) : DashboardContract.Presenter {

    private var currentQuery: String = ""

    override fun loadPlants() {
        applyFilterAndRender()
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

        plantRepository.updatePlant(updatedPlant)
        scheduler.schedule(updatedPlant)
        applyFilterAndRender()
    }

    override fun redoWatering(plant: Plant) {
        val oldDeadline = plant.previousDeadlineMillis ?: return
        val updatedPlant = plant.copy(
            nextWateringTimeMillis = oldDeadline,
            previousDeadlineMillis = null,
        )

        plantRepository.updatePlant(updatedPlant)
        if (oldDeadline > clock()) {
            scheduler.schedule(updatedPlant)
        } else {
            scheduler.cancel(updatedPlant.id)
        }
        applyFilterAndRender()
    }

    override fun deletePlant(plant: Plant) {
        scheduler.cancel(plant.id)
        plantRepository.deletePlant(plant.id)
        applyFilterAndRender()
    }

    override fun searchPlants(query: String) {
        currentQuery = query.trim()
        applyFilterAndRender()
    }

    private fun applyFilterAndRender() {
        val allPlants = plantRepository.getPlants()
        val filteredPlants = if (currentQuery.isEmpty()) {
            allPlants
        } else {
            allPlants.filter { (_, name) -> name.contains(currentQuery, ignoreCase = true) }
        }

        if (filteredPlants.isEmpty()) {
            view.showEmptyState(isSearchActive = currentQuery.isNotEmpty() && allPlants.isNotEmpty())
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

    companion object {
        private const val MILLIS_PER_MINUTE = 60_000L
        private const val SECONDS_PER_MINUTE = 60L
        private const val SECONDS_PER_HOUR = 3600L
        private const val SECONDS_PER_DAY = 86_400L
    }
}
