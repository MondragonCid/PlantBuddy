package com.system.plantbuddy.feature.addplant

import com.system.plantbuddy.data.MockPlantRepository
import com.system.plantbuddy.data.PlantRepository
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.notification.ScheduleResult
import com.system.plantbuddy.notification.WateringAlarmScheduler
import java.util.UUID

class AddPlantPresenter(
    private val view: AddPlantContract.View,
    private val scheduler: WateringAlarmScheduler,
    private val plantRepository: PlantRepository = MockPlantRepository(),
    private val clock: () -> Long = { System.currentTimeMillis() },
) : AddPlantContract.Presenter {

    override fun savePlant(name: String, hours: String, minutes: String, imageUri: String) {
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

        val nextWateringTime = clock() + (totalMinutes * MILLIS_PER_MINUTE)
        val newPlant = Plant(
            id = UUID.randomUUID().toString(),
            name = trimmedName,
            imageUri = imageUri,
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
    }

    companion object {
        private const val MILLIS_PER_MINUTE = 60_000L
        const val MAX_INTERVAL_HOURS = 365L * 24L
        const val MAX_INTERVAL_MINUTES = MAX_INTERVAL_HOURS * 60L
    }
}
