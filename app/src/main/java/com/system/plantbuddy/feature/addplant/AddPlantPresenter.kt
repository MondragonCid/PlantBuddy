package com.system.plantbuddy.feature.addplant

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
import com.system.plantbuddy.notification.ScheduleResult
import com.system.plantbuddy.notification.WateringAlarmScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.UUID

class AddPlantPresenter(
    private val view: AddPlantContract.View,
    private val scheduler: WateringAlarmScheduler,
    private val scope: CoroutineScope,
    private val plantRepository: PlantRepository = MockPlantRepository(),
    private val photoStorage: PlantPhotoStorage = NoOpPlantPhotoStorage(),
    private val clock: () -> Long = { System.currentTimeMillis() },
) : AddPlantContract.Presenter {

    override fun savePlant(
        name: String,
        hours: String,
        minutes: String,
        imageUri: String,
        photoBytesProvider: suspend () -> ByteArray?,
    ) {
        val nameResult = PlantIntervalValidator.validateName(name)
        val sanitizedName = when (nameResult) {
            is NameValidationResult.Valid -> nameResult.sanitizedName
            is NameValidationResult.Invalid -> {
                val message = when (nameResult.error) {
                    NameValidationError.EMPTY ->
                        "Please fill in plant name and at least one interval field"
                    NameValidationError.TOO_LONG ->
                        "Plant name cannot exceed 80 characters"
                }
                view.showError(message)
                return
            }
        }

        val intervalResult = PlantIntervalValidator.validateInterval(hours, minutes)
        val totalMinutes = when (intervalResult) {
            is IntervalValidationResult.Valid -> intervalResult.totalMinutes
            is IntervalValidationResult.Invalid -> {
                val message = when (intervalResult.error) {
                    IntervalValidationError.EMPTY ->
                        "Please fill in plant name and at least one interval field"
                    IntervalValidationError.INVALID_VALUE ->
                        "Please enter a valid interval"
                    IntervalValidationError.EXCEEDS_MAX ->
                        "Interval cannot exceed 365 days"
                }
                view.showError(message)
                return
            }
        }

        scope.launch {
            view.setSaving(isSaving = true)
            try {
                val plantId = UUID.randomUUID().toString()
                val storedImageUri = if (imageUri.isNotBlank()) {
                    if (photoStorage.isCloudStorage) {
                        val bytes = photoBytesProvider()
                        if ((bytes == null) || bytes.isEmpty()) {
                            view.setSaving(isSaving = false)
                            view.showError("Unable to process selected photo. Please choose another image.")
                            return@launch
                        }
                        if (bytes.size > PlantPhotoStorage.MAX_PHOTO_UPLOAD_BYTES) {
                            view.setSaving(isSaving = false)
                            view.showError("Selected photo is too large (max 2 MB).")
                            return@launch
                        }
                        val uploadedRef = try {
                            photoStorage.uploadPlantPhoto(plantId, bytes)
                        } catch (e: SessionExpiredException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                        if (uploadedRef.isNullOrBlank()) {
                            view.setSaving(isSaving = false)
                            view.showError("Could not upload plant photo. Please check your connection and try again.")
                            return@launch
                        }
                        uploadedRef
                    } else {
                        val bytes = try {
                            photoBytesProvider()
                        } catch (_: Exception) {
                            null
                        }
                        if ((bytes != null) && bytes.isNotEmpty()) {
                            try {
                                photoStorage.uploadPlantPhoto(plantId, bytes) ?: imageUri
                            } catch (_: Exception) {
                                imageUri
                            }
                        } else {
                            imageUri
                        }
                    }
                } else {
                    ""
                }

                val nextWateringTime = clock() + (totalMinutes.toLong() * PlantIntervalValidator.MILLIS_PER_MINUTE)
                val newPlant = Plant(
                    id = plantId,
                    name = sanitizedName,
                    imageUri = storedImageUri,
                    nextWateringTimeMillis = nextWateringTime,
                    intervalMinutes = totalMinutes,
                )

                plantRepository.addPlant(newPlant)
                val scheduleResult = scheduler.schedule(newPlant)
                val successMessage = if (scheduleResult == ScheduleResult.INEXACT_FALLBACK) {
                    "Plant saved! Reminders may be slightly delayed."
                } else {
                    "Plant saved successfully!"
                }
                view.showSuccess(successMessage)
                view.closeScreen()
            } catch (e: Exception) {
                view.setSaving(isSaving = false)
                val message = e.message?.lineSequence()?.firstOrNull()?.take(ERROR_MESSAGE_MAX_LENGTH)
                    ?.takeIf { it.isNotBlank() }
                    ?: "Could not save plant. Please check your connection."
                view.showError(message)
            }
        }
    }

    companion object {
        private const val ERROR_MESSAGE_MAX_LENGTH = 120
        const val MAX_INTERVAL_HOURS = PlantIntervalValidator.MAX_INTERVAL_HOURS
        const val MAX_INTERVAL_MINUTES = PlantIntervalValidator.MAX_INTERVAL_MINUTES
    }
}
