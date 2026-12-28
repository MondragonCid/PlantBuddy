package com.system.plantbuddy.notification

import android.app.NotificationManager
import android.content.Context
import com.system.plantbuddy.R
import com.system.plantbuddy.data.model.Plant
import kotlinx.serialization.Serializable

enum class ScheduleResult {
    EXACT,
    INEXACT_FALLBACK,
    CANCELLED,
}

interface WateringAlarmScheduler {
    fun schedule(plant: Plant): ScheduleResult
    fun cancel(plantId: String)
    fun cancelAll() = Unit
    fun syncAlarms(plants: List<Plant>) = Unit
    fun reschedulePersistedAlarms() = Unit
}

class WateringScheduler(context: Context) : WateringAlarmScheduler {

    private val coordinator = PlantAlarmCoordinator(
        context = context,
        prefsName = PREFS_NAME,
        receiverClass = WateringReceiver::class.java,
        extraPlantId = EXTRA_PLANT_ID,
        extraPlantName = EXTRA_PLANT_NAME,
        requestCodeFor = { plantId -> plantId.hashCode() },
        isEligible = { plant, nowMillis -> plant.nextWateringTimeMillis > nowMillis },
        triggerAtMillisFor = { plant -> plant.nextWateringTimeMillis },
        encodePersisted = { plant ->
            notificationJson.encodeToString(
                PersistedAlarm(
                    plantId = plant.id,
                    plantName = plant.name,
                    triggerAtMillis = plant.nextWateringTimeMillis,
                ),
            )
        },
        decodePersisted = { raw, nowMillis ->
            val persisted = try {
                notificationJson.decodeFromString<PersistedAlarm>(raw)
            } catch (_: Exception) {
                null
            }
            if ((persisted == null) || persisted.plantId.isBlank() || (persisted.triggerAtMillis <= nowMillis)) {
                null
            } else {
                Plant(
                    id = persisted.plantId,
                    name = persisted.plantName,
                    imageUri = "",
                    nextWateringTimeMillis = persisted.triggerAtMillis,
                    intervalMinutes = 1,
                )
            }
        },
    )

    override fun schedule(plant: Plant): ScheduleResult = coordinator.schedule(plant)

    override fun cancel(plantId: String) = coordinator.cancel(plantId)

    override fun cancelAll() = coordinator.cancelAll()

    override fun syncAlarms(plants: List<Plant>) = coordinator.syncAlarms(plants)

    override fun reschedulePersistedAlarms() = coordinator.reschedulePersistedAlarms()

    @Serializable
    private data class PersistedAlarm(
        val plantId: String,
        val plantName: String,
        val triggerAtMillis: Long,
    )

    companion object {
        private const val PREFS_NAME = "watering_alarm_registry"
        const val CHANNEL_ID = "PLANT_CARE_CHANNEL"
        const val EXTRA_PLANT_ID = "PLANT_ID"
        const val EXTRA_PLANT_NAME = "PLANT_NAME"

        fun ensureNotificationChannel(context: Context) {
            ensureChannel(
                context = context,
                channelId = CHANNEL_ID,
                nameResId = R.string.notification_channel_name,
                descriptionResId = R.string.notification_channel_description,
                importance = NotificationManager.IMPORTANCE_HIGH,
            )
        }
    }
}
