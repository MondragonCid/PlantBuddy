package com.system.plantbuddy.feature.dashboard

import com.system.plantbuddy.data.AuthRepository
import com.system.plantbuddy.data.MockAuthRepository
import com.system.plantbuddy.data.MockPlantRepository
import com.system.plantbuddy.data.NoOpPlantPhotoStorage
import com.system.plantbuddy.data.PlantPhotoStorage
import com.system.plantbuddy.data.PlantRepository
import com.system.plantbuddy.data.SessionExpiredException
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.domain.CountdownDisplay
import com.system.plantbuddy.domain.PlantIntervalValidator
import com.system.plantbuddy.domain.WateringTimeFormatter
import com.system.plantbuddy.notification.WateringAlarmScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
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
    private var loadJob: Job? = null
    private val inFlightPlantIds = mutableSetOf<String>()

    override fun loadPlants() {
        loadJob?.cancel()
        loadJob = scope.launch {
            try {
                val plants = plantRepository.getPlants()
                cachedPlants = plants
                scheduler.syncAlarms(plants)
                applyFilterAndRender()
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionExpiredException) {
                handleSessionExpired()
            } catch (e: Exception) {
                view.showError(friendlyError(e, "Unable to load plants."))
            }
        }
    }

    override fun verifySessionIfNeeded() {
        scope.launch {
            if (!authRepository.hasActiveSession()) {
                loadJob?.cancel()
                scheduler.cancelAll()
                view.navigateToLogin()
            }
        }
    }

    override fun isPlantActionInFlight(plantId: String): Boolean = plantId in inFlightPlantIds

    override fun calculateTimeRemaining(nextWateringTimeMillis: Long): String =
        formatCountdown(nextWateringTimeMillis, clock())

    override fun getPlantUiState(plant: Plant): PlantUiState {
        val now = clock()
        return PlantUiState(
            statusText = formatCountdown(plant.nextWateringTimeMillis, now),
            isWatered = plant.isWateredAt(now),
            canUndoWatering = plant.canUndoWateringAt(now),
        )
    }

    override fun waterPlant(plant: Plant) {
        if (!inFlightPlantIds.add(plant.id)) return
        val target = cachedPlants.find { it.id == plant.id } ?: plant
        val now = clock()
        val updatedPlant = target.copy(
            previousDeadlineMillis = target.nextWateringTimeMillis,
            nextWateringTimeMillis = now + (target.intervalMinutes.toLong() * PlantIntervalValidator.MILLIS_PER_MINUTE),
            lastWateredTimeMillis = now,
        )

        scope.launch {
            try {
                plantRepository.updatePlant(updatedPlant)
                cachedPlants = cachedPlants.map { if (it.id == updatedPlant.id) updatedPlant else it }
                scheduler.schedule(updatedPlant)
                applyFilterAndRender()
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionExpiredException) {
                handleSessionExpired()
            } catch (e: Exception) {
                view.showError(friendlyError(e, "Unable to update watering status."))
            } finally {
                inFlightPlantIds.remove(target.id)
            }
        }
    }

    override fun redoWatering(plant: Plant) {
        val target = cachedPlants.find { it.id == plant.id } ?: plant
        val oldDeadline = target.previousDeadlineMillis ?: return
        if (!inFlightPlantIds.add(target.id)) return
        val updatedPlant = target.copy(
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
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionExpiredException) {
                handleSessionExpired()
            } catch (e: Exception) {
                view.showError(friendlyError(e, "Unable to undo watering."))
            } finally {
                inFlightPlantIds.remove(target.id)
            }
        }
    }

    override fun deletePlant(plant: Plant) {
        if (!inFlightPlantIds.add(plant.id)) return
        scope.launch {
            try {
                plantRepository.deletePlant(plant.id)
                scheduler.cancel(plant.id)
                if (plant.imageUri.isNotBlank()) {
                    photoStorage.deletePlantPhoto(plant.imageUri)
                }
                cachedPlants = cachedPlants.filter { item -> item.id != plant.id }
                applyFilterAndRender()
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionExpiredException) {
                handleSessionExpired()
            } catch (e: Exception) {
                view.showError(friendlyError(e, "Unable to delete plant."))
            } finally {
                inFlightPlantIds.remove(plant.id)
            }
        }
    }

    override fun searchPlants(query: String) {
        currentQuery = query.trim()
        applyFilterAndRender()
    }

    override fun logout() {
        loadJob?.cancel()
        inFlightPlantIds.clear()
        scope.launch {
            scheduler.cancelAll()
            authRepository.signOut()
            view.navigateToLogin()
        }
    }

    private fun handleSessionExpired() {
        cachedPlants = emptyList()
        inFlightPlantIds.clear()
        scheduler.cancelAll()
        view.navigateToLogin()
    }

    private fun applyFilterAndRender() {
        val filteredPlants = if (currentQuery.isEmpty()) {
            cachedPlants
        } else {
            cachedPlants.filter { item -> item.name.contains(currentQuery, ignoreCase = true) }
        }

        if (filteredPlants.isEmpty()) {
            view.showEmptyState(isSearchActive = currentQuery.isNotEmpty() && cachedPlants.isNotEmpty())
        } else {
            view.showPlants(filteredPlants)
        }
    }

    private fun formatCountdown(nextWateringTimeMillis: Long, nowMillis: Long): String =
        when (val display = WateringTimeFormatter.computeCountdown(nextWateringTimeMillis, nowMillis)) {
            CountdownDisplay.Overdue -> "Needs Water!"
            is CountdownDisplay.DaysHours -> "In ${display.days}d ${display.hours}h"
            is CountdownDisplay.HoursMinutes -> "In ${display.hours}h ${display.minutes}m"
            is CountdownDisplay.MinutesSeconds -> "In ${display.minutes}m ${display.seconds}s"
            is CountdownDisplay.SecondsOnly -> "In ${display.seconds}s"
        }

    private fun friendlyError(error: Exception, fallback: String): String =
        error.message?.lineSequence()?.firstOrNull()?.take(ERROR_MESSAGE_MAX_LENGTH)
            ?.takeIf { it.isNotBlank() } ?: fallback

    companion object {
        private const val ERROR_MESSAGE_MAX_LENGTH = 120
    }
}
