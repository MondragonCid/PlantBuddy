package com.system.plantbuddy.feature.dashboard

import com.system.plantbuddy.data.model.GardenCircle
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.data.model.PlantPhoto
import com.system.plantbuddy.data.repository.AuthRepository
import com.system.plantbuddy.data.repository.GardenCircleRepository
import com.system.plantbuddy.data.repository.MockAuthRepository
import com.system.plantbuddy.data.repository.MockGardenCircleRepository
import com.system.plantbuddy.data.repository.MockPlantJournalRepository
import com.system.plantbuddy.data.repository.MockPlantRepository
import com.system.plantbuddy.data.repository.NoOpPlantPhotoStorage
import com.system.plantbuddy.data.repository.PlantJournalRepository
import com.system.plantbuddy.data.repository.PlantPhotoStorage
import com.system.plantbuddy.data.repository.PlantRepository
import com.system.plantbuddy.data.repository.SessionExpiredException
import com.system.plantbuddy.domain.formatter.CountdownDisplay
import com.system.plantbuddy.domain.formatter.ErrorMessageFormatter
import com.system.plantbuddy.domain.formatter.GrowthTimelineFormatter
import com.system.plantbuddy.domain.formatter.PhotoCheckInStatus
import com.system.plantbuddy.domain.formatter.PlantTimelineSummary
import com.system.plantbuddy.domain.formatter.WateringTimeFormatter
import com.system.plantbuddy.domain.validator.CircleNameValidationResult
import com.system.plantbuddy.domain.validator.GardenCircleValidator
import com.system.plantbuddy.domain.validator.PlantIntervalValidator
import com.system.plantbuddy.notification.NoOpPhotoReminderScheduler
import com.system.plantbuddy.notification.PhotoReminderAlarmScheduler
import com.system.plantbuddy.notification.WateringAlarmScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.UUID

class DashboardPresenter(
    private val view: DashboardContract.View,
    private val scheduler: WateringAlarmScheduler,
    private val scope: CoroutineScope,
    private val plantRepository: PlantRepository = MockPlantRepository(),
    private val authRepository: AuthRepository = MockAuthRepository(),
    private val photoStorage: PlantPhotoStorage = NoOpPlantPhotoStorage,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val journalRepository: PlantJournalRepository = MockPlantJournalRepository(),
    private val photoReminderScheduler: PhotoReminderAlarmScheduler = NoOpPhotoReminderScheduler,
    private val circleRepository: GardenCircleRepository = MockGardenCircleRepository(),
) : DashboardContract.Presenter {

    private var cachedPlants: List<Plant> = emptyList()
    private var cachedPhotosByPlant: Map<String, List<PlantPhoto>> = emptyMap()
    private var cachedSummarySnapshot: SummarySnapshot? = null
    private var cachedCircles: List<GardenCircle> = emptyList()
    private var suggestedDisplayName: String = GardenCircleValidator.DEFAULT_DISPLAY_NAME
    private var currentQuery: String = ""
    private var currentFilterMode: PlantFilterMode = PlantFilterMode.ALL
    private var loadJob: Job? = null
    private val inFlightPlantIds = mutableSetOf<String>()

    override fun loadPlants() {
        loadJob?.cancel()
        loadJob = scope.launch {
            try {
                val plants = plantRepository.getPlants()
                val allPhotos = journalRepository.getAllPhotos()
                val circles = try {
                    circleRepository.getMyCircles()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SessionExpiredException) {
                    throw e
                } catch (_: Exception) {
                    cachedCircles
                }
                val displayName = try {
                    authRepository.getSuggestedDisplayName()
                } catch (_: Exception) {
                    GardenCircleValidator.DEFAULT_DISPLAY_NAME
                }
                cachedPlants = plants
                cachedPhotosByPlant = allPhotos.groupBy { it.plantId }
                cachedCircles = circles
                suggestedDisplayName = displayName
                scheduler.syncAlarms(plants)
                photoReminderScheduler.syncAlarms(plants)
                applyFilterAndRender()
                view.showCircles(cachedCircles, suggestedDisplayName)
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionExpiredException) {
                handleSessionExpired()
            } catch (e: Exception) {
                view.showError(ErrorMessageFormatter.friendlyMessage(e, "Unable to load plants."))
            }
        }
    }

    override fun createCircle(name: String, displayName: String) {
        val validName = when (val result = GardenCircleValidator.validateCircleName(name)) {
            is CircleNameValidationResult.Valid -> result.sanitizedName
            CircleNameValidationResult.Invalid -> {
                view.showError("Please enter a circle name (1–50 characters).")
                return
            }
        }
        val effectiveDisplay = GardenCircleValidator.sanitizeDisplayName(
            raw = displayName,
            fallback = suggestedDisplayName,
        )
        scope.launch {
            try {
                val created = circleRepository.createCircle(
                    name = validName,
                    displayName = effectiveDisplay,
                    nowMillis = clock(),
                )
                cachedCircles = listOf(created) + cachedCircles.filterNot { it.id == created.id }
                view.showCircles(cachedCircles, effectiveDisplay)
                view.onCircleCreatedOrJoined(created, wasCreated = true)
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionExpiredException) {
                handleSessionExpired()
            } catch (e: Exception) {
                view.showError(ErrorMessageFormatter.friendlyMessage(e, "Unable to create Garden Circle."))
            }
        }
    }

    override fun joinCircle(inviteCode: String, displayName: String) {
        val normalized = GardenCircleValidator.normalizeInviteCode(inviteCode)
        if (!GardenCircleValidator.isValidInviteCode(normalized)) {
            view.showError("Please enter a valid 6-character invite code.")
            return
        }
        val effectiveDisplay = GardenCircleValidator.sanitizeDisplayName(
            raw = displayName,
            fallback = suggestedDisplayName,
        )
        scope.launch {
            try {
                val joined = circleRepository.joinCircleByCode(
                    inviteCode = normalized,
                    displayName = effectiveDisplay,
                    nowMillis = clock(),
                )
                cachedCircles = listOf(joined) + cachedCircles.filterNot { it.id == joined.id }
                view.showCircles(cachedCircles, effectiveDisplay)
                view.onCircleCreatedOrJoined(joined, wasCreated = false)
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionExpiredException) {
                handleSessionExpired()
            } catch (e: Exception) {
                view.showError(ErrorMessageFormatter.friendlyMessage(e, "Unable to join Garden Circle."))
            }
        }
    }

    override fun verifySessionIfNeeded() {
        scope.launch {
            if (!authRepository.hasActiveSession()) {
                loadJob?.cancel()
                scheduler.cancelAll()
                photoReminderScheduler.cancelAll()
                view.navigateToLogin()
            }
        }
    }

    override fun isPlantActionInFlight(plantId: String): Boolean = plantId in inFlightPlantIds

    override fun calculateTimeRemaining(nextWateringTimeMillis: Long): String =
        formatCountdown(nextWateringTimeMillis, clock())

    override fun getPlantUiState(plant: Plant): PlantUiState {
        val now = clock()
        val hasTimelinePhotos = cachedPhotosByPlant[plant.id].orEmpty().isNotEmpty()
        val photoStatus = GrowthTimelineFormatter.computePhotoCheckInStatus(
            plant = plant,
            hasTimelinePhotos = hasTimelinePhotos,
            nowMillis = now,
        )
        return PlantUiState(
            statusText = formatCountdown(plant.nextWateringTimeMillis, now),
            isWatered = plant.isWateredAt(now),
            canUndoWatering = plant.canUndoWateringAt(now),
            photoStatus = photoStatus,
            snoozeDays = WateringTimeFormatter.computeSnoozeDays(plant.intervalMinutes),
        )
    }

    override fun waterPlant(plant: Plant) {
        if (!inFlightPlantIds.add(plant.id)) return
        val target = cachedPlants.find { it.id == plant.id } ?: plant
        val now = clock()
        val suggestedDays = WateringTimeFormatter.suggestAdaptiveRhythmDays(
            currentIntervalMinutes = target.intervalMinutes,
            lastWateredTimeMillis = target.lastWateredTimeMillis,
            nowMillis = now,
        )
        val currentDays = WateringTimeFormatter.approxIntervalDays(target.intervalMinutes)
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
                if (suggestedDays != null) {
                    view.onAdaptiveRhythmSuggested(
                        plantId = updatedPlant.id,
                        plantName = updatedPlant.name,
                        currentDays = currentDays,
                        suggestedDays = suggestedDays,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionExpiredException) {
                handleSessionExpired()
            } catch (e: Exception) {
                view.showError(ErrorMessageFormatter.friendlyMessage(e, "Unable to update watering status."))
            } finally {
                inFlightPlantIds.remove(target.id)
            }
        }
    }

    override fun snoozeSoilCheck(plant: Plant) {
        if (!inFlightPlantIds.add(plant.id)) return
        val target = cachedPlants.find { it.id == plant.id } ?: plant
        val now = clock()
        val snoozeDays = WateringTimeFormatter.computeSnoozeDays(target.intervalMinutes)
        // Only advance nextWateringTimeMillis; leave lastWateredTimeMillis untouched
        // so real drying duration stays accurate for adaptive rhythm suggestions.
        val updatedPlant = target.copy(
            previousDeadlineMillis = target.nextWateringTimeMillis,
            nextWateringTimeMillis = now + (snoozeDays.toLong() * WateringTimeFormatter.MILLIS_PER_DAY),
        )

        scope.launch {
            try {
                plantRepository.updatePlant(updatedPlant)
                cachedPlants = cachedPlants.map { if (it.id == updatedPlant.id) updatedPlant else it }
                scheduler.schedule(updatedPlant)
                applyFilterAndRender()
                view.onSoilCheckSnoozed(updatedPlant.name, snoozeDays)
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionExpiredException) {
                handleSessionExpired()
            } catch (e: Exception) {
                view.showError(ErrorMessageFormatter.friendlyMessage(e, "Unable to snooze soil check."))
            } finally {
                inFlightPlantIds.remove(target.id)
            }
        }
    }

    override fun applySuggestedRhythm(plantId: String, newDays: Int) {
        if (newDays !in 1..PlantIntervalValidator.MAX_INTERVAL_DAYS.toInt()) return
        if (!inFlightPlantIds.add(plantId)) return
        val target = cachedPlants.find { it.id == plantId } ?: run {
            inFlightPlantIds.remove(plantId)
            return
        }
        val now = clock()
        val newIntervalMinutes = newDays * WateringTimeFormatter.MINUTES_PER_DAY
        val anchorMillis = target.lastWateredTimeMillis ?: now
        val nextDeadline = anchorMillis + (newIntervalMinutes.toLong() * PlantIntervalValidator.MILLIS_PER_MINUTE)
        val updatedPlant = target.copy(
            intervalMinutes = newIntervalMinutes,
            nextWateringTimeMillis = nextDeadline,
        )

        scope.launch {
            try {
                plantRepository.updatePlant(updatedPlant)
                cachedPlants = cachedPlants.map { if (it.id == updatedPlant.id) updatedPlant else it }
                if (nextDeadline > clock()) {
                    scheduler.schedule(updatedPlant)
                } else {
                    scheduler.cancel(updatedPlant.id)
                }
                applyFilterAndRender()
                view.onRhythmUpdated(updatedPlant.name, newDays)
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionExpiredException) {
                handleSessionExpired()
            } catch (e: Exception) {
                view.showError(ErrorMessageFormatter.friendlyMessage(e, "Unable to update check rhythm."))
            } finally {
                inFlightPlantIds.remove(plantId)
            }
        }
    }

    override fun waterAllDuePlants() {
        val now = clock()
        val duePlants = cachedPlants.filter { plant ->
            !plant.isWateredAt(now) && (plant.id !in inFlightPlantIds)
        }
        if (duePlants.isEmpty()) return

        val batchIds = duePlants.map { it.id }
        inFlightPlantIds.addAll(batchIds)

        scope.launch {
            var wateredCount = 0
            var firstError: Exception? = null
            try {
                val updatedById = LinkedHashMap<String, Plant>(duePlants.size)
                for (target in duePlants) {
                    val updatedPlant = target.copy(
                        previousDeadlineMillis = target.nextWateringTimeMillis,
                        nextWateringTimeMillis = now + (target.intervalMinutes.toLong() * PlantIntervalValidator.MILLIS_PER_MINUTE),
                        lastWateredTimeMillis = now,
                    )
                    try {
                        plantRepository.updatePlant(updatedPlant)
                        scheduler.schedule(updatedPlant)
                        updatedById[updatedPlant.id] = updatedPlant
                        wateredCount++
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: SessionExpiredException) {
                        throw e
                    } catch (e: Exception) {
                        if (firstError == null) firstError = e
                    }
                }
                if (updatedById.isNotEmpty()) {
                    cachedPlants = cachedPlants.map { existing -> updatedById[existing.id] ?: existing }
                }
                applyFilterAndRender()
                if (wateredCount > 0) {
                    view.onBatchWatered(wateredCount)
                } else if (firstError != null) {
                    view.showError(ErrorMessageFormatter.friendlyMessage(firstError, "Unable to update watering status."))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionExpiredException) {
                handleSessionExpired()
            } finally {
                inFlightPlantIds.removeAll(batchIds.toSet())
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
                view.showError(ErrorMessageFormatter.friendlyMessage(e, "Unable to undo watering."))
            } finally {
                inFlightPlantIds.remove(target.id)
            }
        }
    }

    override fun deletePlant(plant: Plant) {
        if (!inFlightPlantIds.add(plant.id)) return
        scope.launch {
            try {
                val plantPhotos = cachedPhotosByPlant[plant.id].orEmpty()
                plantRepository.deletePlant(plant.id)
                journalRepository.deletePhotosForPlant(plant.id)
                scheduler.cancel(plant.id)
                photoReminderScheduler.cancel(plant.id)

                val refsToDelete = buildSet {
                    if (plant.imageUri.isNotBlank()) add(plant.imageUri)
                    plantPhotos.forEach { photo ->
                        if (photo.imageUri.isNotBlank()) add(photo.imageUri)
                    }
                }
                refsToDelete.forEach { ref ->
                    photoStorage.deletePlantPhoto(ref)
                }

                cachedPlants = cachedPlants.filter { item -> item.id != plant.id }
                cachedPhotosByPlant = cachedPhotosByPlant - plant.id
                applyFilterAndRender()
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionExpiredException) {
                handleSessionExpired()
            } catch (e: Exception) {
                view.showError(ErrorMessageFormatter.friendlyMessage(e, "Unable to delete plant."))
            } finally {
                inFlightPlantIds.remove(plant.id)
            }
        }
    }

    override fun recordPhotoCheckIn(
        plantId: String,
        localUri: String,
        caption: String,
        photoBytesProvider: suspend (String) -> ByteArray?,
        onFinished: (Boolean) -> Unit,
    ) {
        val target = cachedPlants.find { it.id == plantId } ?: run {
            onFinished(false)
            return
        }
        if (localUri.isBlank()) {
            view.showError("Please take or select a photo first.")
            onFinished(false)
            return
        }
        val sanitizedCaption = GrowthTimelineFormatter.sanitizeIfWithinLimit(
            raw = caption,
            maxLength = GrowthTimelineFormatter.MAX_CAPTION_LENGTH,
        ) ?: run {
            view.showError("Note cannot exceed ${GrowthTimelineFormatter.MAX_CAPTION_LENGTH} characters.")
            onFinished(false)
            return
        }
        if (!inFlightPlantIds.add(plantId)) {
            onFinished(false)
            return
        }

        scope.launch {
            try {
                val photoId = UUID.randomUUID().toString()
                val resolvedUri = resolveCheckInPhotoUri(
                    plantId = plantId,
                    photoId = photoId,
                    localUri = localUri,
                    photoBytesProvider = photoBytesProvider,
                ) ?: run {
                    onFinished(false)
                    return@launch
                }

                val nowMillis = clock()
                val existingPhotos = cachedPhotosByPlant[plantId].orEmpty()
                // Backfill the pre-existing thumbnail as Day 1 so history is never lost.
                if (existingPhotos.isEmpty() && target.imageUri.isNotBlank()) {
                    val originPhoto = PlantPhoto(
                        id = UUID.randomUUID().toString(),
                        plantId = plantId,
                        imageUri = target.imageUri,
                        caption = "",
                        takenAtMillis = target.lastWateredTimeMillis ?: (nowMillis - GrowthTimelineFormatter.MILLIS_PER_DAY),
                    )
                    journalRepository.addPhoto(originPhoto)
                }

                val snapshot = PlantPhoto(
                    id = photoId,
                    plantId = plantId,
                    imageUri = resolvedUri,
                    caption = sanitizedCaption,
                    takenAtMillis = nowMillis,
                )
                journalRepository.addPhoto(snapshot)

                val nextDeadline = GrowthTimelineFormatter.computeNextPhotoDeadline(
                    nowMillis = nowMillis,
                    photoIntervalDays = target.photoIntervalDays,
                )
                val updatedPlant = target.copy(
                    imageUri = resolvedUri,
                    nextPhotoTimeMillis = nextDeadline,
                )
                plantRepository.updatePlant(updatedPlant)
                photoReminderScheduler.schedule(updatedPlant)

                cachedPlants = cachedPlants.map { if (it.id == updatedPlant.id) updatedPlant else it }
                val refreshedPhotos = journalRepository.getPhotosForPlant(plantId)
                cachedPhotosByPlant = cachedPhotosByPlant + (plantId to refreshedPhotos)
                applyFilterAndRender()
                view.onCheckInSaved(updatedPlant.name)
                onFinished(true)
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionExpiredException) {
                onFinished(false)
                handleSessionExpired()
            } catch (e: Exception) {
                view.showError(ErrorMessageFormatter.friendlyMessage(e, "Unable to save growth snapshot."))
                onFinished(false)
            } finally {
                inFlightPlantIds.remove(plantId)
            }
        }
    }

    override fun searchPlants(query: String) {
        currentQuery = query.trim()
        applyFilterAndRender()
    }

    override fun setFilterMode(mode: PlantFilterMode) {
        if (currentFilterMode == mode) return
        currentFilterMode = mode
        applyFilterAndRender()
    }

    override fun logout() {
        loadJob?.cancel()
        inFlightPlantIds.clear()
        scope.launch {
            scheduler.cancelAll()
            photoReminderScheduler.cancelAll()
            authRepository.signOut()
            view.navigateToLogin()
        }
    }

    private suspend fun resolveCheckInPhotoUri(
        plantId: String,
        photoId: String,
        localUri: String,
        photoBytesProvider: suspend (String) -> ByteArray?,
    ): String? {
        if (photoStorage.isCloudStorage) {
            val bytes = photoBytesProvider(localUri)
            if ((bytes == null) || bytes.isEmpty()) {
                view.showError("Unable to process selected photo. Please choose another image.")
                return null
            }
            if (bytes.size > PlantPhotoStorage.MAX_PHOTO_UPLOAD_BYTES) {
                view.showError("Selected photo exceeds the 2 MB upload limit.")
                return null
            }
            val uploadedRef = try {
                photoStorage.uploadTimelinePhoto(plantId, photoId, bytes)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SessionExpiredException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (uploadedRef.isNullOrBlank()) {
                view.showError("Could not upload plant photo. Please check your connection and try again.")
                return null
            }
            return uploadedRef
        }

        val bytes = try {
            photoBytesProvider(localUri)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if ((bytes != null) && (bytes.size > PlantPhotoStorage.MAX_PHOTO_UPLOAD_BYTES)) {
            view.showError("Selected photo exceeds the 2 MB upload limit.")
            return null
        }
        return localUri
    }

    private fun handleSessionExpired() {
        cachedPlants = emptyList()
        cachedPhotosByPlant = emptyMap()
        cachedSummarySnapshot = null
        inFlightPlantIds.clear()
        scheduler.cancelAll()
        photoReminderScheduler.cancelAll()
        view.navigateToLogin()
    }

    private fun applyFilterAndRender() {
        val now = clock()
        val existing = cachedSummarySnapshot
        val snapshot = if ((existing != null) &&
            (existing.plants === cachedPlants) &&
            (existing.photosByPlant === cachedPhotosByPlant) &&
            (existing.nowMillis == now)
        ) {
            existing
        } else {
            buildSummarySnapshot(
                plants = cachedPlants,
                photosByPlant = cachedPhotosByPlant,
                nowMillis = now,
            ).also { cachedSummarySnapshot = it }
        }

        view.showHeaderStats(
            thirstyCount = snapshot.thirstyCount,
            photoDueCount = snapshot.photoDueCount,
            totalPlants = cachedPlants.size,
        )

        val queryMatchedPlants: List<Plant>
        val sortedSummaries: List<PlantTimelineSummary>
        if (currentQuery.isEmpty()) {
            queryMatchedPlants = cachedPlants
            sortedSummaries = snapshot.sortedSummaries
        } else {
            val matchedPlants = ArrayList<Plant>()
            val matchingIds = HashSet<String>()
            for (plant in cachedPlants) {
                if (plant.name.contains(currentQuery, ignoreCase = true)) {
                    matchedPlants.add(plant)
                    matchingIds.add(plant.id)
                }
            }
            queryMatchedPlants = matchedPlants
            sortedSummaries = if (matchingIds.isEmpty()) {
                emptyList()
            } else {
                snapshot.sortedSummaries.filter { summary -> summary.plant.id in matchingIds }
            }
        }

        val filteredPlants = when (currentFilterMode) {
            PlantFilterMode.ALL -> queryMatchedPlants
            PlantFilterMode.NEEDS_WATER -> queryMatchedPlants.filter { plant -> !plant.isWateredAt(now) }
            PlantFilterMode.SNAPSHOT_DUE -> queryMatchedPlants.filter { plant -> plant.id in snapshot.photoDueIds }
        }

        val hasActiveFilter = currentQuery.isNotEmpty() || (currentFilterMode != PlantFilterMode.ALL)
        if (filteredPlants.isEmpty()) {
            view.showEmptyState(isSearchActive = hasActiveFilter && cachedPlants.isNotEmpty())
            view.showTimelines(sortedSummaries, snapshot.photoDueCount)
        } else {
            view.showPlants(filteredPlants)
            view.showTimelines(sortedSummaries, snapshot.photoDueCount)
        }
    }

    private fun buildSummarySnapshot(
        plants: List<Plant>,
        photosByPlant: Map<String, List<PlantPhoto>>,
        nowMillis: Long,
    ): SummarySnapshot {
        var thirstyCount = 0
        var photoDueCount = 0
        val photoDueIds = HashSet<String>()
        val summaries = ArrayList<PlantTimelineSummary>(plants.size)
        for (plant in plants) {
            if (!plant.isWateredAt(nowMillis)) {
                thirstyCount++
            }
            val summary = GrowthTimelineFormatter.buildTimelineSummary(
                plant = plant,
                storedPhotos = photosByPlant[plant.id].orEmpty(),
                nowMillis = nowMillis,
            )
            if ((summary.checkInStatus == PhotoCheckInStatus.DueNow) ||
                (summary.checkInStatus == PhotoCheckInStatus.NeedsFirstPhoto)
            ) {
                photoDueCount++
                photoDueIds.add(plant.id)
            }
            summaries.add(summary)
        }
        val sortedSummaries = if (summaries.size <= 1) {
            summaries
        } else {
            summaries.sortedWith(TIMELINE_SUMMARY_COMPARATOR)
        }
        return SummarySnapshot(
            plants = plants,
            photosByPlant = photosByPlant,
            nowMillis = nowMillis,
            sortedSummaries = sortedSummaries,
            thirstyCount = thirstyCount,
            photoDueCount = photoDueCount,
            photoDueIds = photoDueIds,
        )
    }

    private fun formatCountdown(nextWateringTimeMillis: Long, nowMillis: Long): String =
        when (val display = WateringTimeFormatter.computeCountdown(nextWateringTimeMillis, nowMillis)) {
            CountdownDisplay.Overdue -> "Check Soil"
            is CountdownDisplay.DaysHours -> "In ${display.days}d ${display.hours}h"
            is CountdownDisplay.HoursMinutes -> "In ${display.hours}h ${display.minutes}m"
            is CountdownDisplay.MinutesSeconds -> "In ${display.minutes}m ${display.seconds}s"
            is CountdownDisplay.SecondsOnly -> "In ${display.seconds}s"
        }

    private data class SummarySnapshot(
        val plants: List<Plant>,
        val photosByPlant: Map<String, List<PlantPhoto>>,
        val nowMillis: Long,
        val sortedSummaries: List<PlantTimelineSummary>,
        val thirstyCount: Int,
        val photoDueCount: Int,
        val photoDueIds: Set<String>,
    )

    companion object {
        private val TIMELINE_SUMMARY_COMPARATOR: Comparator<PlantTimelineSummary> =
            compareBy<PlantTimelineSummary> { summary ->
                when (summary.checkInStatus) {
                    PhotoCheckInStatus.DueNow -> 0
                    PhotoCheckInStatus.NeedsFirstPhoto -> 1
                    is PhotoCheckInStatus.Upcoming -> 2
                    PhotoCheckInStatus.Disabled -> 3
                }
            }.thenBy { summary -> summary.plant.name.lowercase() }
    }
}
