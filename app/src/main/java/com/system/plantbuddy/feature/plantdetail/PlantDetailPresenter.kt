package com.system.plantbuddy.feature.plantdetail

import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.data.model.PlantPhoto
import com.system.plantbuddy.data.model.SoilPreference
import com.system.plantbuddy.data.repository.MockPlantJournalRepository
import com.system.plantbuddy.data.repository.MockPlantRepository
import com.system.plantbuddy.data.repository.NoOpPlantPhotoStorage
import com.system.plantbuddy.data.repository.PlantJournalRepository
import com.system.plantbuddy.data.repository.PlantPhotoStorage
import com.system.plantbuddy.data.repository.PlantRepository
import com.system.plantbuddy.data.repository.SessionExpiredException
import com.system.plantbuddy.domain.formatter.GrowthTimelineFormatter
import com.system.plantbuddy.domain.formatter.PhotoIntervalValidationResult
import com.system.plantbuddy.domain.formatter.WateringTimeFormatter
import com.system.plantbuddy.domain.validator.IntervalValidationError
import com.system.plantbuddy.domain.validator.IntervalValidationResult
import com.system.plantbuddy.domain.validator.NameValidationError
import com.system.plantbuddy.domain.validator.NameValidationResult
import com.system.plantbuddy.domain.validator.PlantIntervalValidator
import com.system.plantbuddy.notification.NoOpPhotoReminderScheduler
import com.system.plantbuddy.notification.PhotoReminderAlarmScheduler
import com.system.plantbuddy.notification.ScheduleResult
import com.system.plantbuddy.notification.WateringAlarmScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Pure-Kotlin presenter coordinating view, in-place editing, Field Notes,
 * Check-In Rhythm reminders, continuous Growth Timeline snapshots, watering,
 * and deletion for a single plant.
 */
class PlantDetailPresenter(
    private val view: PlantDetailContract.View,
    private val scheduler: WateringAlarmScheduler,
    private val scope: CoroutineScope,
    private val plantRepository: PlantRepository = MockPlantRepository(),
    private val photoStorage: PlantPhotoStorage = NoOpPlantPhotoStorage,
    private val photoCacheEvictor: (String) -> Unit = {},
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val journalRepository: PlantJournalRepository = MockPlantJournalRepository(),
    private val photoReminderScheduler: PhotoReminderAlarmScheduler = NoOpPhotoReminderScheduler,
    private val isReadOnly: Boolean = false,
    private val ownerDisplayName: String = "",
) : PlantDetailContract.Presenter {

    private var currentPlant: Plant? = null
    private var storedPhotos: List<PlantPhoto> = emptyList()
    private var currentMode: PlantDetailMode = PlantDetailMode.VIEW
    private var isLoading: Boolean = true
    private var isMutating: Boolean = false
    private var editDraft: EditDraft = EditDraft()
    private var pendingRestoredDraft: EditDraft? = null
    private var loadJob: Job? = null

    override fun loadPlant(plantId: String) {
        if (!PlantIntervalValidator.isValidPlantId(plantId)) {
            view.showError(PlantDetailError.PLANT_NOT_FOUND)
            view.closeScreen()
            return
        }

        loadJob?.cancel()
        isLoading = true
        renderState()

        loadJob = scope.launch {
            try {
                val plant = if (isReadOnly) {
                    plantRepository.getSharedPlantById(plantId)
                } else {
                    plantRepository.getPlantById(plantId)
                }
                if (plant == null) {
                    isLoading = false
                    view.showError(PlantDetailError.PLANT_NOT_FOUND)
                    view.closeScreen()
                    return@launch
                }
                val photos = if (isReadOnly) {
                    journalRepository.getSharedPhotosForPlant(plantId)
                } else {
                    journalRepository.getPhotosForPlant(plantId)
                }
                currentPlant = plant
                storedPhotos = photos
                isLoading = false
                if (!isReadOnly) {
                    applyRestoredDraftIfPresent(plant)
                } else {
                    currentMode = PlantDetailMode.VIEW
                }
                renderState()
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionExpiredException) {
                handleSessionExpired()
            } catch (_: Exception) {
                isLoading = false
                view.showError(PlantDetailError.LOAD_FAILED)
                view.closeScreen()
            }
        }
    }

    override fun restoreEditDraft(
        name: String,
        hours: String,
        minutes: String,
        photoMode: DraftPhotoMode,
        replacedUri: String,
        description: String,
        photoIntervalDays: String,
        soilPreference: SoilPreference,
    ) {
        pendingRestoredDraft = EditDraft(
            name = name,
            hours = hours,
            minutes = minutes,
            photoMode = photoMode,
            replacedUri = replacedUri,
            description = description,
            photoIntervalDays = photoIntervalDays,
            soilPreference = soilPreference,
        )
    }

    override fun onTick() {
        if ((currentPlant != null) && !isLoading) {
            renderState()
        }
    }

    override fun onEditClicked() {
        val plant = currentPlant ?: return
        if (isReadOnly || isMutating || isLoading) return
        editDraft = createDraftFromPlant(plant)
        currentMode = PlantDetailMode.EDIT
        renderState()
    }

    override fun onCancelEditClicked() {
        val plant = currentPlant ?: return
        if (isMutating) return
        editDraft = createDraftFromPlant(plant)
        currentMode = PlantDetailMode.VIEW
        renderState()
    }

    override fun onEditDraftChanged(
        name: String,
        hours: String,
        minutes: String,
        description: String,
        photoIntervalDays: String,
        soilPreference: SoilPreference?,
    ) {
        if (currentMode != PlantDetailMode.EDIT) return
        editDraft = editDraft.copy(
            name = name,
            hours = hours,
            minutes = minutes,
            description = if (description.isNotEmpty() || editDraft.description.isEmpty()) description else editDraft.description,
            photoIntervalDays = if (photoIntervalDays.isNotEmpty()) photoIntervalDays else editDraft.photoIntervalDays,
            soilPreference = soilPreference ?: editDraft.soilPreference,
        )
    }

    override fun onEditSoilPreferenceSelected(soilPreference: SoilPreference) {
        if ((currentMode != PlantDetailMode.EDIT) || isMutating) return
        editDraft = editDraft.copy(soilPreference = soilPreference)
        renderState()
    }

    override fun onPhotoSelected(localUri: String) {
        if ((currentMode != PlantDetailMode.EDIT) || isMutating || localUri.isBlank()) return
        editDraft = editDraft.copy(
            photoMode = DraftPhotoMode.REPLACED,
            replacedUri = localUri,
        )
        renderState()
    }

    override fun onRemovePhotoClicked() {
        if ((currentMode != PlantDetailMode.EDIT) || isMutating) return
        editDraft = editDraft.copy(
            photoMode = DraftPhotoMode.REMOVED,
            replacedUri = "",
        )
        renderState()
    }

    override fun onSaveEditClicked(
        name: String,
        hours: String,
        minutes: String,
        description: String?,
        photoIntervalDays: String?,
        soilPreference: SoilPreference?,
        photoBytesProvider: suspend (String) -> ByteArray?,
    ) {
        val plant = currentPlant ?: return
        if (isReadOnly || isMutating || (currentMode != PlantDetailMode.EDIT)) return

        val effectiveDescription = description ?: editDraft.description
        val effectivePhotoIntervalRaw = photoIntervalDays ?: editDraft.photoIntervalDays
        val effectiveSoilPreference = soilPreference ?: editDraft.soilPreference
        editDraft = editDraft.copy(
            name = name,
            hours = hours,
            minutes = minutes,
            description = effectiveDescription,
            photoIntervalDays = effectivePhotoIntervalRaw,
            soilPreference = effectiveSoilPreference,
        )

        val sanitizedName = validateNameOrShowError(name) ?: return
        val newIntervalMinutes = validateIntervalOrShowError(hours, minutes) ?: return

        val sanitizedDescription = GrowthTimelineFormatter.sanitizeIfWithinLimit(
            raw = effectiveDescription,
            maxLength = GrowthTimelineFormatter.MAX_DESCRIPTION_LENGTH,
        ) ?: run {
            view.showError(PlantDetailError.DESCRIPTION_TOO_LONG)
            return
        }

        val parsedPhotoInterval = when (
            val result = GrowthTimelineFormatter.validatePhotoIntervalDays(
                rawInput = effectivePhotoIntervalRaw,
                blankDefaultsToDefault = true,
            )
        ) {
            is PhotoIntervalValidationResult.Valid -> result.days
            PhotoIntervalValidationResult.Invalid -> {
                view.showError(PlantDetailError.PHOTO_INTERVAL_INVALID)
                return
            }
        }

        val draftSnapshot = editDraft
        isMutating = true
        renderState()

        scope.launch {
            try {
                val resolvedImageUri = resolvePhotoForSave(
                    plant = plant,
                    draft = draftSnapshot,
                    photoBytesProvider = photoBytesProvider,
                ) ?: run {
                    isMutating = false
                    renderState()
                    return@launch
                }

                persistUpdatedPlant(
                    originalPlant = plant,
                    sanitizedName = sanitizedName,
                    newIntervalMinutes = newIntervalMinutes,
                    sanitizedDescription = sanitizedDescription,
                    newPhotoIntervalDays = parsedPhotoInterval,
                    newSoilPreference = draftSnapshot.soilPreference,
                    resolvedImageUri = resolvedImageUri,
                    photoMode = draftSnapshot.photoMode,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionExpiredException) {
                handleSessionExpired()
            } catch (_: Exception) {
                isMutating = false
                renderState()
                view.showError(PlantDetailError.SAVE_FAILED)
            }
        }
    }

    override fun onPhotoIntervalPresetSelected(days: Int) {
        val plant = currentPlant ?: return
        if (isReadOnly || isMutating || isLoading || (days !in 0..GrowthTimelineFormatter.MAX_PHOTO_INTERVAL_DAYS)) {
            return
        }
        val nowMillis = clock()
        val nextPhotoDeadline = GrowthTimelineFormatter.computeNextPhotoDeadline(nowMillis, days)
        val updatedPlant = plant.copy(
            photoIntervalDays = days,
            nextPhotoTimeMillis = nextPhotoDeadline,
        )
        isMutating = true
        renderState()
        scope.launch {
            try {
                plantRepository.updatePlant(updatedPlant)
                photoReminderScheduler.schedule(updatedPlant)
                currentPlant = updatedPlant
                editDraft = editDraft.copy(photoIntervalDays = days.toString())
                isMutating = false
                renderState()
                view.showNotice(PlantDetailNotice.RHYTHM_UPDATED)
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionExpiredException) {
                handleSessionExpired()
            } catch (_: Exception) {
                isMutating = false
                renderState()
                view.showError(PlantDetailError.SAVE_FAILED)
            }
        }
    }

    override fun onQuickSaveDescription(rawDescription: String) {
        val plant = currentPlant ?: return
        if (isReadOnly || isMutating || isLoading) return
        val sanitized = GrowthTimelineFormatter.sanitizeIfWithinLimit(
            raw = rawDescription,
            maxLength = GrowthTimelineFormatter.MAX_DESCRIPTION_LENGTH,
        ) ?: run {
            view.showError(PlantDetailError.DESCRIPTION_TOO_LONG)
            return
        }
        val updatedPlant = plant.copy(description = sanitized)
        isMutating = true
        renderState()
        scope.launch {
            try {
                plantRepository.updatePlant(updatedPlant)
                currentPlant = updatedPlant
                editDraft = editDraft.copy(description = sanitized)
                isMutating = false
                renderState()
                view.showNotice(PlantDetailNotice.DESCRIPTION_SAVED)
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionExpiredException) {
                handleSessionExpired()
            } catch (_: Exception) {
                isMutating = false
                renderState()
                view.showError(PlantDetailError.SAVE_FAILED)
            }
        }
    }

    override fun onLogCheckInPhoto(
        localUri: String,
        caption: String,
        photoBytesProvider: suspend (String) -> ByteArray?,
        onFinished: (Boolean) -> Unit,
    ) {
        val plant = currentPlant ?: run {
            onFinished(false)
            return
        }
        if (isReadOnly || isMutating || isLoading) {
            onFinished(false)
            return
        }
        if (localUri.isBlank()) {
            view.showError(PlantDetailError.PHOTO_PROCESS_FAILED)
            onFinished(false)
            return
        }
        val sanitizedCaption = GrowthTimelineFormatter.sanitizeIfWithinLimit(
            raw = caption,
            maxLength = GrowthTimelineFormatter.MAX_CAPTION_LENGTH,
        ) ?: run {
            view.showError(PlantDetailError.CAPTION_TOO_LONG)
            onFinished(false)
            return
        }

        isMutating = true
        renderState()

        scope.launch {
            try {
                val photoId = UUID.randomUUID().toString()
                val resolvedUri = uploadValidatedPhoto(
                    localUri = localUri,
                    photoBytesProvider = photoBytesProvider,
                ) { bytes -> photoStorage.uploadTimelinePhoto(plant.id, photoId, bytes) } ?: run {
                    isMutating = false
                    renderState()
                    onFinished(false)
                    return@launch
                }

                val nowMillis = clock()
                // Preserve any pre-existing thumbnail as Day 1 before appending the new snapshot.
                if (storedPhotos.isEmpty() && plant.imageUri.isNotBlank()) {
                    journalRepository.addPhoto(
                        PlantPhoto(
                            id = UUID.randomUUID().toString(),
                            plantId = plant.id,
                            imageUri = plant.imageUri,
                            caption = "",
                            takenAtMillis = plant.lastWateredTimeMillis
                                ?: (nowMillis - GrowthTimelineFormatter.MILLIS_PER_DAY),
                        ),
                    )
                }

                val newSnapshot = PlantPhoto(
                    id = photoId,
                    plantId = plant.id,
                    imageUri = resolvedUri,
                    caption = sanitizedCaption,
                    takenAtMillis = nowMillis,
                )
                journalRepository.addPhoto(newSnapshot)

                val nextPhotoTime = GrowthTimelineFormatter.computeNextPhotoDeadline(
                    nowMillis = nowMillis,
                    photoIntervalDays = plant.photoIntervalDays,
                )
                val updatedPlant = plant.copy(
                    imageUri = resolvedUri,
                    nextPhotoTimeMillis = nextPhotoTime,
                )
                plantRepository.updatePlant(updatedPlant)
                photoReminderScheduler.schedule(updatedPlant)

                // IMPORTANT: Do NOT delete the previous plant.imageUri — it lives on in the Growth Timeline.
                evictDistinctUris(localUri, resolvedUri)
                currentPlant = updatedPlant
                storedPhotos = journalRepository.getPhotosForPlant(plant.id)
                isMutating = false
                renderState()
                view.showNotice(PlantDetailNotice.CHECK_IN_SAVED)
                onFinished(true)
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionExpiredException) {
                onFinished(false)
                handleSessionExpired()
            } catch (_: Exception) {
                isMutating = false
                renderState()
                view.showError(PlantDetailError.SAVE_FAILED)
                onFinished(false)
            }
        }
    }

    override fun onDeleteSnapshotClicked(photoId: String) {
        val plant = currentPlant ?: return
        if (isReadOnly || isMutating || isLoading) return
        val annotated = GrowthTimelineFormatter.buildAnnotatedTimeline(
            plant = plant,
            storedPhotos = storedPhotos,
            fallbackOriginTimeMillis = clock(),
        ).firstOrNull { it.photo.id == photoId } ?: return
        view.showDeleteSnapshotConfirmation(photoId = photoId, dayNumber = annotated.dayNumber)
    }

    override fun onConfirmDeleteSnapshot(photoId: String) {
        val plant = currentPlant ?: return
        if (isReadOnly || isMutating || isLoading) return

        isMutating = true
        renderState()

        scope.launch {
            try {
                if (GrowthTimelineFormatter.isSyntheticOriginId(photoId)) {
                    val oldUri = plant.imageUri
                    val updatedPlant = plant.copy(imageUri = "")
                    plantRepository.updatePlant(updatedPlant)
                    if (oldUri.isNotBlank()) {
                        photoStorage.deletePlantPhoto(oldUri)
                        photoCacheEvictor(oldUri)
                    }
                    currentPlant = updatedPlant
                    storedPhotos = emptyList()
                } else {
                    val targetPhoto = storedPhotos.firstOrNull { it.id == photoId }
                        ?: run {
                            isMutating = false
                            renderState()
                            return@launch
                        }
                    journalRepository.deletePhoto(photoId)
                    val remaining = journalRepository.getPhotosForPlant(plant.id)
                    val uriStillReferenced = remaining.any { it.imageUri == targetPhoto.imageUri }
                    if (!uriStillReferenced && targetPhoto.imageUri.isNotBlank()) {
                        photoStorage.deletePlantPhoto(targetPhoto.imageUri)
                        photoCacheEvictor(targetPhoto.imageUri)
                    }
                    val updatedPlant = if (plant.imageUri == targetPhoto.imageUri) {
                        val newestRemainingUri = remaining.maxByOrNull { it.takenAtMillis }?.imageUri.orEmpty()
                        plant.copy(imageUri = newestRemainingUri).also { next ->
                            plantRepository.updatePlant(next)
                        }
                    } else {
                        plant
                    }
                    currentPlant = updatedPlant
                    storedPhotos = remaining
                }

                isMutating = false
                renderState()
                view.showNotice(PlantDetailNotice.SNAPSHOT_DELETED)
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionExpiredException) {
                handleSessionExpired()
            } catch (_: Exception) {
                isMutating = false
                renderState()
                view.showError(PlantDetailError.SNAPSHOT_DELETE_FAILED)
            }
        }
    }

    override fun onPrimaryWaterActionClicked() {
        val plant = currentPlant ?: return
        if (isReadOnly || isMutating || isLoading) return
        val nowMillis = clock()
        when {
            !plant.isWateredAt(nowMillis) -> waterPlant(plant, nowMillis)
            plant.canUndoWateringAt(nowMillis) -> undoWatering(plant, nowMillis)
        }
    }

    override fun onSnoozeSoilCheckClicked() {
        val plant = currentPlant ?: return
        if (isReadOnly || isMutating || isLoading) return
        val nowMillis = clock()
        if (plant.isWateredAt(nowMillis)) return

        val snoozeDays = WateringTimeFormatter.computeSnoozeDays(plant.intervalMinutes)
        // Advance only nextWateringTimeMillis; keep lastWateredTimeMillis unchanged.
        val updatedPlant = plant.copy(
            previousDeadlineMillis = plant.nextWateringTimeMillis,
            nextWateringTimeMillis = nowMillis + (snoozeDays.toLong() * WateringTimeFormatter.MILLIS_PER_DAY),
        )
        runWaterMutation(
            updatedPlant = updatedPlant,
            notice = PlantDetailNotice.SOIL_CHECK_SNOOZED,
            error = PlantDetailError.WATER_FAILED,
            updateAlarm = { scheduler.schedule(updatedPlant) },
            onAfterSuccess = {
                view.showSoilCheckSnoozedNotice(updatedPlant.name, snoozeDays)
            },
        )
    }

    override fun onApplySuggestedRhythm(newDays: Int) {
        val plant = currentPlant ?: return
        if (isReadOnly || isMutating || isLoading) return
        if (newDays !in 1..PlantIntervalValidator.MAX_INTERVAL_DAYS.toInt()) return

        val nowMillis = clock()
        val newIntervalMinutes = newDays * WateringTimeFormatter.MINUTES_PER_DAY
        val anchorMillis = plant.lastWateredTimeMillis ?: nowMillis
        val nextDeadline = anchorMillis + (newIntervalMinutes.toLong() * PlantIntervalValidator.MILLIS_PER_MINUTE)
        val updatedPlant = plant.copy(
            intervalMinutes = newIntervalMinutes,
            nextWateringTimeMillis = nextDeadline,
        )
        runWaterMutation(
            updatedPlant = updatedPlant,
            notice = PlantDetailNotice.WATERING_RHYTHM_UPDATED,
            error = PlantDetailError.SAVE_FAILED,
            updateAlarm = {
                if (nextDeadline > clock()) {
                    scheduler.schedule(updatedPlant)
                } else {
                    scheduler.cancel(updatedPlant.id)
                }
            },
        )
    }

    override fun onDeleteClicked() {
        val plant = currentPlant ?: return
        if (isReadOnly || isMutating || isLoading) return
        view.showDeleteConfirmation(plant.name)
    }

    override fun onConfirmDelete() {
        val plant = currentPlant ?: return
        if (isReadOnly || isMutating || isLoading) return

        isMutating = true
        renderState()

        scope.launch {
            try {
                plantRepository.deletePlant(plant.id)
                journalRepository.deletePhotosForPlant(plant.id)
                scheduler.cancel(plant.id)
                photoReminderScheduler.cancel(plant.id)

                val refsToDelete = buildSet {
                    if (plant.imageUri.isNotBlank()) add(plant.imageUri)
                    storedPhotos.forEach { photo ->
                        if (photo.imageUri.isNotBlank()) add(photo.imageUri)
                    }
                }
                refsToDelete.forEach { ref ->
                    photoStorage.deletePlantPhoto(ref)
                    photoCacheEvictor(ref)
                }

                isMutating = false
                currentPlant = null
                storedPhotos = emptyList()
                view.showNotice(PlantDetailNotice.DELETED)
                view.closeScreen()
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionExpiredException) {
                handleSessionExpired()
            } catch (_: Exception) {
                isMutating = false
                renderState()
                view.showError(PlantDetailError.DELETE_FAILED)
            }
        }
    }

    private fun validateNameOrShowError(rawName: String): String? =
        when (val result = PlantIntervalValidator.validateName(rawName)) {
            is NameValidationResult.Valid -> result.sanitizedName
            is NameValidationResult.Invalid -> {
                val error = when (result.error) {
                    NameValidationError.EMPTY -> PlantDetailError.NAME_EMPTY
                    NameValidationError.TOO_LONG -> PlantDetailError.NAME_TOO_LONG
                }
                view.showError(error)
                null
            }
        }

    private fun validateIntervalOrShowError(rawHours: String, rawMinutes: String): Int? =
        when (val result = PlantIntervalValidator.validateInterval(rawHours, rawMinutes)) {
            is IntervalValidationResult.Valid -> result.totalMinutes
            is IntervalValidationResult.Invalid -> {
                val error = when (result.error) {
                    IntervalValidationError.EMPTY -> PlantDetailError.INTERVAL_EMPTY
                    IntervalValidationError.INVALID_VALUE -> PlantDetailError.INTERVAL_INVALID
                    IntervalValidationError.EXCEEDS_MAX -> PlantDetailError.INTERVAL_EXCEEDS_MAX
                }
                view.showError(error)
                null
            }
        }

    private suspend fun resolvePhotoForSave(
        plant: Plant,
        draft: EditDraft,
        photoBytesProvider: suspend (String) -> ByteArray?,
    ): String? = when (draft.photoMode) {
        DraftPhotoMode.UNCHANGED -> plant.imageUri
        DraftPhotoMode.REMOVED -> ""
        DraftPhotoMode.REPLACED -> uploadValidatedPhoto(
            localUri = draft.replacedUri,
            photoBytesProvider = photoBytesProvider,
        ) { bytes -> photoStorage.uploadPlantPhoto(plant.id, bytes) }
    }

    private suspend fun uploadValidatedPhoto(
        localUri: String,
        photoBytesProvider: suspend (String) -> ByteArray?,
        uploader: suspend (ByteArray) -> String?,
    ): String? {
        if (localUri.isBlank()) {
            view.showError(PlantDetailError.PHOTO_PROCESS_FAILED)
            return null
        }

        if (photoStorage.isCloudStorage) {
            val bytes = photoBytesProvider(localUri)
            if ((bytes == null) || bytes.isEmpty()) {
                view.showError(PlantDetailError.PHOTO_PROCESS_FAILED)
                return null
            }
            if (bytes.size > PlantPhotoStorage.MAX_PHOTO_UPLOAD_BYTES) {
                view.showError(PlantDetailError.PHOTO_TOO_LARGE)
                return null
            }
            val uploadedRef = try {
                uploader(bytes)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SessionExpiredException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (uploadedRef.isNullOrBlank()) {
                view.showError(PlantDetailError.PHOTO_UPLOAD_FAILED)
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
            view.showError(PlantDetailError.PHOTO_TOO_LARGE)
            return null
        }
        return localUri
    }

    private suspend fun persistUpdatedPlant(
        originalPlant: Plant,
        sanitizedName: String,
        newIntervalMinutes: Int,
        sanitizedDescription: String,
        newPhotoIntervalDays: Int,
        newSoilPreference: SoilPreference,
        resolvedImageUri: String,
        photoMode: DraftPhotoMode,
    ) {
        val nowMillis = clock()
        val intervalChanged = newIntervalMinutes != originalPlant.intervalMinutes
        val nextWateringTimeMillis = if (intervalChanged) {
            val anchorMillis = originalPlant.lastWateredTimeMillis ?: nowMillis
            anchorMillis + (newIntervalMinutes.toLong() * PlantIntervalValidator.MILLIS_PER_MINUTE)
        } else {
            originalPlant.nextWateringTimeMillis
        }

        val photoIntervalChanged = newPhotoIntervalDays != originalPlant.photoIntervalDays
        val nextPhotoTimeMillis = if (photoIntervalChanged) {
            GrowthTimelineFormatter.computeNextPhotoDeadline(nowMillis, newPhotoIntervalDays)
        } else {
            originalPlant.nextPhotoTimeMillis
        }

        val updatedPlant = originalPlant.copy(
            name = sanitizedName,
            imageUri = resolvedImageUri,
            intervalMinutes = newIntervalMinutes,
            nextWateringTimeMillis = nextWateringTimeMillis,
            description = sanitizedDescription,
            photoIntervalDays = newPhotoIntervalDays,
            nextPhotoTimeMillis = nextPhotoTimeMillis,
            soilPreference = newSoilPreference,
        )

        plantRepository.updatePlant(updatedPlant)
        reconcilePhotoAfterSave(originalPlant.imageUri, updatedPlant.imageUri, photoMode)

        val notice = reconcileAlarmAfterSave(
            originalPlant = originalPlant,
            updatedPlant = updatedPlant,
            intervalChanged = intervalChanged,
            nowMillis = nowMillis,
        )
        if (photoIntervalChanged || (updatedPlant.name != originalPlant.name)) {
            photoReminderScheduler.schedule(updatedPlant)
        }

        currentPlant = updatedPlant
        editDraft = createDraftFromPlant(updatedPlant)
        currentMode = PlantDetailMode.VIEW
        isMutating = false
        renderState()
        view.showNotice(notice)
    }

    private suspend fun reconcilePhotoAfterSave(
        oldImageUri: String,
        newImageUri: String,
        photoMode: DraftPhotoMode,
    ) {
        val isUsedInTimeline = storedPhotos.any { it.imageUri == oldImageUri }
        when (photoMode) {
            DraftPhotoMode.UNCHANGED -> Unit
            DraftPhotoMode.REMOVED -> {
                if (oldImageUri.isNotBlank() && !isUsedInTimeline) {
                    photoStorage.deletePlantPhoto(oldImageUri)
                    photoCacheEvictor(oldImageUri)
                }
            }
            DraftPhotoMode.REPLACED -> {
                if (oldImageUri.isNotBlank() && (oldImageUri != newImageUri) && !isUsedInTimeline) {
                    photoStorage.deletePlantPhoto(oldImageUri)
                }
                evictDistinctUris(oldImageUri, newImageUri, editDraft.replacedUri)
            }
        }
    }

    private fun reconcileAlarmAfterSave(
        originalPlant: Plant,
        updatedPlant: Plant,
        intervalChanged: Boolean,
        nowMillis: Long,
    ): PlantDetailNotice {
        val nameChanged = updatedPlant.name != originalPlant.name
        if (intervalChanged) {
            return if (updatedPlant.nextWateringTimeMillis > nowMillis) {
                val result = scheduler.schedule(updatedPlant)
                if (result == ScheduleResult.INEXACT_FALLBACK) {
                    PlantDetailNotice.SAVED_INEXACT_REMINDER
                } else {
                    PlantDetailNotice.SAVED
                }
            } else {
                scheduler.cancel(updatedPlant.id)
                PlantDetailNotice.SAVED
            }
        }

        if (nameChanged && (updatedPlant.nextWateringTimeMillis > nowMillis)) {
            scheduler.schedule(updatedPlant)
        }
        return PlantDetailNotice.SAVED
    }

    private fun waterPlant(plant: Plant, nowMillis: Long) {
        val suggestedDays = WateringTimeFormatter.suggestAdaptiveRhythmDays(
            currentIntervalMinutes = plant.intervalMinutes,
            lastWateredTimeMillis = plant.lastWateredTimeMillis,
            nowMillis = nowMillis,
        )
        val currentDays = WateringTimeFormatter.approxIntervalDays(plant.intervalMinutes)
        val updatedPlant = plant.copy(
            previousDeadlineMillis = plant.nextWateringTimeMillis,
            nextWateringTimeMillis =
                nowMillis + (plant.intervalMinutes.toLong() * PlantIntervalValidator.MILLIS_PER_MINUTE),
            lastWateredTimeMillis = nowMillis,
        )
        runWaterMutation(
            updatedPlant = updatedPlant,
            notice = PlantDetailNotice.WATERED,
            error = PlantDetailError.WATER_FAILED,
            updateAlarm = { scheduler.schedule(updatedPlant) },
            onAfterSuccess = {
                if (suggestedDays != null) {
                    view.showAdaptiveRhythmSuggestion(
                        plantName = updatedPlant.name,
                        currentDays = currentDays,
                        suggestedDays = suggestedDays,
                    )
                }
            },
        )
    }

    private fun undoWatering(plant: Plant, nowMillis: Long) {
        val oldDeadline = plant.previousDeadlineMillis ?: return
        val updatedPlant = plant.copy(
            nextWateringTimeMillis = oldDeadline,
            previousDeadlineMillis = null,
        )
        runWaterMutation(
            updatedPlant = updatedPlant,
            notice = PlantDetailNotice.WATERING_UNDONE,
            error = PlantDetailError.UNDO_FAILED,
            updateAlarm = {
                if (oldDeadline > nowMillis) {
                    scheduler.schedule(updatedPlant)
                } else {
                    scheduler.cancel(updatedPlant.id)
                }
            },
        )
    }

    private fun runWaterMutation(
        updatedPlant: Plant,
        notice: PlantDetailNotice,
        error: PlantDetailError,
        updateAlarm: () -> Unit,
        onAfterSuccess: () -> Unit = {},
    ) {
        isMutating = true
        renderState()

        scope.launch {
            try {
                plantRepository.updatePlant(updatedPlant)
                updateAlarm()
                currentPlant = updatedPlant
                isMutating = false
                renderState()
                view.showNotice(notice)
                onAfterSuccess()
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionExpiredException) {
                handleSessionExpired()
            } catch (_: Exception) {
                isMutating = false
                renderState()
                view.showError(error)
            }
        }
    }

    private fun evictDistinctUris(vararg uris: String) {
        uris.asSequence()
            .filter { uri -> uri.isNotBlank() }
            .distinct()
            .forEach { uri -> photoCacheEvictor(uri) }
    }

    private fun applyRestoredDraftIfPresent(plant: Plant) {
        val restored = pendingRestoredDraft
        pendingRestoredDraft = null
        if (restored != null) {
            editDraft = restored
            currentMode = PlantDetailMode.EDIT
        } else {
            editDraft = createDraftFromPlant(plant)
            currentMode = PlantDetailMode.VIEW
        }
    }

    private fun createDraftFromPlant(plant: Plant): EditDraft {
        val parts = WateringTimeFormatter.splitIntervalMinutes(plant.intervalMinutes)
        return EditDraft(
            name = plant.name,
            hours = if (parts.hours > 0) parts.hours.toString() else "",
            minutes = if (parts.minutes > 0) parts.minutes.toString() else "",
            photoMode = DraftPhotoMode.UNCHANGED,
            replacedUri = "",
            description = plant.description,
            photoIntervalDays = plant.photoIntervalDays.toString(),
            soilPreference = plant.soilPreference,
        )
    }

    private fun handleSessionExpired() {
        loadJob?.cancel()
        currentPlant = null
        storedPhotos = emptyList()
        isLoading = false
        isMutating = false
        scheduler.cancelAll()
        photoReminderScheduler.cancelAll()
        view.navigateToLogin()
    }

    private fun renderState() {
        val plant = currentPlant
        if (plant == null) {
            view.render(PlantDetailUiState(isLoading = isLoading, isMutating = isMutating))
            return
        }

        val nowMillis = clock()
        val isWatered = plant.isWateredAt(nowMillis)
        val primaryAction = when {
            !isWatered -> PrimaryWaterAction.WATER_NOW
            plant.canUndoWateringAt(nowMillis) -> PrimaryWaterAction.UNDO_WATERING
            else -> PrimaryWaterAction.WAITING_LOCKED
        }
        val editPreviewUri = when (editDraft.photoMode) {
            DraftPhotoMode.UNCHANGED -> plant.imageUri
            DraftPhotoMode.REPLACED -> editDraft.replacedUri
            DraftPhotoMode.REMOVED -> ""
        }
        val timelineBundle = GrowthTimelineFormatter.buildTimelineBundle(
            plant = plant,
            storedPhotos = storedPhotos,
            nowMillis = nowMillis,
        )

        view.render(
            PlantDetailUiState(
                isLoading = isLoading,
                isMutating = isMutating,
                mode = currentMode,
                plantName = plant.name,
                imageUri = plant.imageUri,
                countdown = WateringTimeFormatter.computeCountdown(
                    nextWateringTimeMillis = plant.nextWateringTimeMillis,
                    nowMillis = nowMillis,
                ),
                isWatered = isWatered,
                intervalParts = WateringTimeFormatter.splitIntervalMinutes(plant.intervalMinutes),
                lastWateredTimeMillis = plant.lastWateredTimeMillis,
                primaryAction = primaryAction,
                editNameInput = editDraft.name,
                editHoursInput = editDraft.hours,
                editMinutesInput = editDraft.minutes,
                draftPhotoMode = editDraft.photoMode,
                draftReplacedUri = editDraft.replacedUri,
                editPreviewImageUri = editPreviewUri,
                canRemovePhotoInEdit = editPreviewUri.isNotBlank() && !isMutating,
                description = plant.description,
                photoIntervalDays = plant.photoIntervalDays,
                photoCheckInStatus = timelineBundle.summary.checkInStatus,
                timelineEntries = timelineBundle.entriesNewestFirst,
                currentDayNumber = timelineBundle.summary.currentDayNumber,
                editDescriptionInput = editDraft.description,
                editPhotoIntervalDaysInput = editDraft.photoIntervalDays,
                isReadOnly = isReadOnly,
                ownerDisplayName = ownerDisplayName,
                soilPreference = plant.soilPreference,
                editSoilPreference = editDraft.soilPreference,
                snoozeDays = WateringTimeFormatter.computeSnoozeDays(plant.intervalMinutes),
            ),
        )
    }

    private data class EditDraft(
        val name: String = "",
        val hours: String = "",
        val minutes: String = "",
        val photoMode: DraftPhotoMode = DraftPhotoMode.UNCHANGED,
        val replacedUri: String = "",
        val description: String = "",
        val photoIntervalDays: String = GrowthTimelineFormatter.DEFAULT_PHOTO_INTERVAL_DAYS.toString(),
        val soilPreference: SoilPreference = SoilPreference.DEFAULT,
    )
}
