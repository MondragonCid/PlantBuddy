package com.system.plantbuddy.feature.addplant

import com.system.plantbuddy.data.MockPlantRepository
import com.system.plantbuddy.data.NoOpPlantPhotoStorage
import com.system.plantbuddy.data.PlantPhotoStorage
import com.system.plantbuddy.data.PlantRepository
import com.system.plantbuddy.data.SessionExpiredException
import com.system.plantbuddy.data.model.Plant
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
        val trimmedName = name.trim()
        val trimmedHours = hours.trim()
        val trimmedMinutes = minutes.trim()

        if (trimmedName.isEmpty() || (trimmedHours.isEmpty() && trimmedMinutes.isEmpty())) {
            view.showError("Please fill in plant name and at least one interval field")
            return
        }

        val h = if (trimmedHours.isEmpty()) 0L else trimmedHours.toLongOrNull()
        val m = if (trimmedMinutes.isEmpty()) 0L else trimmedMinutes.toLongOrNull()

        if ((h == null) || (m == null) || (h < 0L) || (m < 0L) || ((h == 0L) && (m == 0L))) {
            view.showError("Please enter a valid interval")
            return
        }

        if ((h > MAX_INTERVAL_HOURS) || (m > MAX_INTERVAL_MINUTES)) {
            view.showError("Interval cannot exceed 365 days")
            return
        }

        val totalMinutes = (h * 60L) + m
        if (totalMinutes > MAX_INTERVAL_MINUTES) {
            view.showError("Interval cannot exceed 365 days")
            return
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

                val nextWateringTime = clock() + (totalMinutes * MILLIS_PER_MINUTE)
                val newPlant = Plant(
                    id = plantId,
                    name = trimmedName,
                    imageUri = storedImageUri,
                    nextWateringTimeMillis = nextWateringTime,
                    intervalMinutes = totalMinutes.toInt(),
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
                val message = e.message?.lineSequence()?.firstOrNull()?.take(120)
                    ?.takeIf { it.isNotBlank() }
                    ?: "Could not save plant. Please check your connection."
                view.showError(message)
            }
        }
    }

    companion object {
        private const val MILLIS_PER_MINUTE = 60_000L
        const val MAX_INTERVAL_HOURS = 365L * 24L
        const val MAX_INTERVAL_MINUTES = MAX_INTERVAL_HOURS * 60L
    }
}
