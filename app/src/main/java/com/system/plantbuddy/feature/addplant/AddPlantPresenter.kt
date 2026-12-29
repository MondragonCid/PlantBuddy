package com.system.plantbuddy.feature.addplant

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
import com.system.plantbuddy.domain.formatter.ErrorMessageFormatter
import com.system.plantbuddy.domain.formatter.GrowthTimelineFormatter
import com.system.plantbuddy.domain.validator.IntervalValidationError
import com.system.plantbuddy.domain.validator.IntervalValidationResult
import com.system.plantbuddy.domain.validator.NameValidationError
import com.system.plantbuddy.domain.validator.NameValidationResult
import com.system.plantbuddy.domain.validator.PlantIntervalValidator
import com.system.plantbuddy.notification.NoOpPhotoReminderScheduler
import com.system.plantbuddy.notification.PhotoReminderAlarmScheduler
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
    private val photoStorage: PlantPhotoStorage = NoOpPlantPhotoStorage,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val journalRepository: PlantJournalRepository = MockPlantJournalRepository(),
    private val photoReminderScheduler: PhotoReminderAlarmScheduler = NoOpPhotoReminderScheduler,
) : AddPlantContract.Presenter {

    override fun savePlant(
        name: String,
        hours: String,
        minutes: String,
        imageUri: String,
        description: String,
        photoIntervalDays: Int,
        soilPreference: SoilPreference,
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

        val sanitizedDescription = GrowthTimelineFormatter.sanitizeIfWithinLimit(
            raw = description,
            maxLength = GrowthTimelineFormatter.MAX_DESCRIPTION_LENGTH,
        ) ?: run {
            view.showError("Field journal cannot exceed ${GrowthTimelineFormatter.MAX_DESCRIPTION_LENGTH} characters")
            return
        }
        if (photoIntervalDays !in 0..GrowthTimelineFormatter.MAX_PHOTO_INTERVAL_DAYS) {
            view.showError("Check-in interval must be between 0 and 365 days")
            return
        }

        scope.launch {
            view.setSaving(isSaving = true)
            try {
                val plantId = UUID.randomUUID().toString()
                val initialPhotoId = UUID.randomUUID().toString()
                val storedImageUri = if (imageUri.isNotBlank()) {
                    when {
                        photoStorage.isCloudStorage -> {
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
                                photoStorage.uploadTimelinePhoto(plantId, initialPhotoId, bytes)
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
                        }
                        photoStorage === NoOpPlantPhotoStorage -> imageUri
                        else -> {
                            val bytes = try {
                                photoBytesProvider()
                            } catch (_: Exception) {
                                null
                            }
                            if ((bytes != null) && bytes.isNotEmpty()) {
                                try {
                                    photoStorage.uploadTimelinePhoto(plantId, initialPhotoId, bytes) ?: imageUri
                                } catch (_: Exception) {
                                    imageUri
                                }
                            } else {
                                imageUri
                            }
                        }
                    }
                } else {
                    ""
                }

                val nowMillis = clock()
                val nextWateringTime = nowMillis + (totalMinutes.toLong() * PlantIntervalValidator.MILLIS_PER_MINUTE)
                val nextPhotoTime = when {
                    photoIntervalDays <= 0 -> 0L
                    storedImageUri.isNotBlank() ->
                        GrowthTimelineFormatter.computeNextPhotoDeadline(nowMillis, photoIntervalDays)
                    else -> nowMillis
                }
                val newPlant = Plant(
                    id = plantId,
                    name = sanitizedName,
                    imageUri = storedImageUri,
                    nextWateringTimeMillis = nextWateringTime,
                    intervalMinutes = totalMinutes,
                    description = sanitizedDescription,
                    photoIntervalDays = photoIntervalDays,
                    nextPhotoTimeMillis = nextPhotoTime,
                    soilPreference = soilPreference,
                )

                plantRepository.addPlant(newPlant)
                if (storedImageUri.isNotBlank()) {
                    val dayOneCaption = sanitizedDescription
                        .lineSequence()
                        .firstOrNull { it.isNotBlank() }
                        ?.take(DAY_ONE_CAPTION_MAX_LENGTH)
                        ?.trim()
                        .orEmpty()
                        .ifBlank { DEFAULT_DAY_ONE_CAPTION }
                    journalRepository.addPhoto(
                        PlantPhoto(
                            id = initialPhotoId,
                            plantId = plantId,
                            imageUri = storedImageUri,
                            caption = dayOneCaption,
                            takenAtMillis = nowMillis,
                        ),
                    )
                }

                val scheduleResult = scheduler.schedule(newPlant)
                photoReminderScheduler.schedule(newPlant)
                val successMessage = if (scheduleResult == ScheduleResult.INEXACT_FALLBACK) {
                    "Plant saved! Reminders may be slightly delayed."
                } else {
                    "Plant saved successfully!"
                }
                view.showSuccess(successMessage)
                view.closeScreen()
            } catch (e: Exception) {
                view.setSaving(isSaving = false)
                val message = ErrorMessageFormatter.friendlyMessage(
                    error = e,
                    fallback = "Could not save plant. Please check your connection.",
                )
                view.showError(message)
            }
        }
    }

    companion object {
        private const val DAY_ONE_CAPTION_MAX_LENGTH = 80
        private const val DEFAULT_DAY_ONE_CAPTION = "Day 1"
    }
}
