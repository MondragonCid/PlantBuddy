package com.system.plantbuddy.feature.plantdetail

import com.system.plantbuddy.data.MockPlantRepository
import com.system.plantbuddy.data.NoOpPlantPhotoStorage
import com.system.plantbuddy.data.PlantPhotoStorage
import com.system.plantbuddy.data.PlantRepository
import com.system.plantbuddy.data.SessionExpiredException
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.domain.IntervalValidationError
import com.system.plantbuddy.domain.IntervalValidationResult
import com.system.plantbuddy.domain.NameValidationError
import com.system.plantbuddy.domain.NameValidationResult
import com.system.plantbuddy.domain.PlantIntervalValidator
import com.system.plantbuddy.domain.WateringTimeFormatter
import com.system.plantbuddy.notification.ScheduleResult
import com.system.plantbuddy.notification.WateringAlarmScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Pure-Kotlin presenter coordinating view, in-place editing, watering actions,
 * and deletion for a single plant with strict validation and tenant isolation.
 */
class PlantDetailPresenter(
    private val view: PlantDetailContract.View,
    private val scheduler: WateringAlarmScheduler,
    private val scope: CoroutineScope,
    private val plantRepository: PlantRepository = MockPlantRepository(),
    private val photoStorage: PlantPhotoStorage = NoOpPlantPhotoStorage(),
    private val photoCacheEvictor: (String) -> Unit = {},
    private val clock: () -> Long = { System.currentTimeMillis() },
) : PlantDetailContract.Presenter {

    private var currentPlant: Plant? = null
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
                val plant = plantRepository.getPlantById(plantId)
                if (plant == null) {
                    isLoading = false
                    view.showError(PlantDetailError.PLANT_NOT_FOUND)
                    view.closeScreen()
                    return@launch
                }
                currentPlant = plant
                isLoading = false
                applyRestoredDraftIfPresent(plant)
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
    ) {
        pendingRestoredDraft = EditDraft(
            name = name,
            hours = hours,
            minutes = minutes,
            photoMode = photoMode,
            replacedUri = replacedUri,
        )
    }

    override fun onTick() {
        if ((currentPlant != null) && !isLoading) {
            renderState()
        }
    }

    override fun onEditClicked() {
        val plant = currentPlant ?: return
        if (isMutating || isLoading) return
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

    override fun onEditDraftChanged(name: String, hours: String, minutes: String) {
        if (currentMode != PlantDetailMode.EDIT) return
        editDraft = editDraft.copy(name = name, hours = hours, minutes = minutes)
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
        photoBytesProvider: suspend (String) -> ByteArray?,
    ) {
        val plant = currentPlant ?: return
        if (isMutating || (currentMode != PlantDetailMode.EDIT)) return

        editDraft = editDraft.copy(name = name, hours = hours, minutes = minutes)
        val sanitizedName = validateNameOrShowError(name) ?: return
        val newIntervalMinutes = validateIntervalOrShowError(hours, minutes) ?: return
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

    override fun onPrimaryWaterActionClicked() {
        val plant = currentPlant ?: return
        if (isMutating || isLoading) return
        val nowMillis = clock()
        when {
            !plant.isWateredAt(nowMillis) -> waterPlant(plant, nowMillis)
            plant.canUndoWateringAt(nowMillis) -> undoWatering(plant, nowMillis)
        }
    }

    override fun onDeleteClicked() {
        val plant = currentPlant ?: return
        if (isMutating || isLoading) return
        view.showDeleteConfirmation(plant.name)
    }

    override fun onConfirmDelete() {
        val plant = currentPlant ?: return
        if (isMutating || isLoading) return

        isMutating = true
        renderState()

        scope.launch {
            try {
                plantRepository.deletePlant(plant.id)
                scheduler.cancel(plant.id)
                if (plant.imageUri.isNotBlank()) {
                    photoStorage.deletePlantPhoto(plant.imageUri)
                    photoCacheEvictor(plant.imageUri)
                }
                isMutating = false
                currentPlant = null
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
        DraftPhotoMode.REPLACED -> handlePhotoReplacement(
            plantId = plant.id,
            localUri = draft.replacedUri,
            photoBytesProvider = photoBytesProvider,
        )
    }

    private suspend fun handlePhotoReplacement(
        plantId: String,
        localUri: String,
        photoBytesProvider: suspend (String) -> ByteArray?,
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
                photoStorage.uploadPlantPhoto(plantId, bytes)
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

        val updatedPlant = originalPlant.copy(
            name = sanitizedName,
            imageUri = resolvedImageUri,
            intervalMinutes = newIntervalMinutes,
            nextWateringTimeMillis = nextWateringTimeMillis,
        )

        plantRepository.updatePlant(updatedPlant)
        reconcilePhotoAfterSave(originalPlant.imageUri, updatedPlant.imageUri, photoMode)

        val notice = reconcileAlarmAfterSave(
            originalPlant = originalPlant,
            updatedPlant = updatedPlant,
            intervalChanged = intervalChanged,
            nowMillis = nowMillis,
        )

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
        when (photoMode) {
            DraftPhotoMode.UNCHANGED -> Unit
            DraftPhotoMode.REMOVED -> {
                if (oldImageUri.isNotBlank()) {
                    photoStorage.deletePlantPhoto(oldImageUri)
                    photoCacheEvictor(oldImageUri)
                }
            }
            DraftPhotoMode.REPLACED -> {
                if (oldImageUri.isNotBlank() && (oldImageUri != newImageUri)) {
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
        ) {
            scheduler.schedule(updatedPlant)
        }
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
        ) {
            if (oldDeadline > nowMillis) {
                scheduler.schedule(updatedPlant)
            } else {
                scheduler.cancel(updatedPlant.id)
            }
        }
    }

    private fun runWaterMutation(
        updatedPlant: Plant,
        notice: PlantDetailNotice,
        error: PlantDetailError,
        updateAlarm: () -> Unit,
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
        )
    }

    private fun handleSessionExpired() {
        loadJob?.cancel()
        currentPlant = null
        isLoading = false
        isMutating = false
        scheduler.cancelAll()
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
            ),
        )
    }

    private data class EditDraft(
        val name: String = "",
        val hours: String = "",
        val minutes: String = "",
        val photoMode: DraftPhotoMode = DraftPhotoMode.UNCHANGED,
        val replacedUri: String = "",
    )
}
