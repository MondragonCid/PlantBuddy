package com.system.plantbuddy.notification

import android.app.NotificationManager
import android.content.Context
import com.system.plantbuddy.R
import com.system.plantbuddy.data.model.Plant
import kotlinx.serialization.Serializable

interface PhotoReminderAlarmScheduler {
    fun schedule(plant: Plant): ScheduleResult
    fun cancel(plantId: String)
    fun cancelAll() = Unit
    fun syncAlarms(plants: List<Plant>) = Unit
    fun reschedulePersistedAlarms() = Unit
}

object NoOpPhotoReminderScheduler : PhotoReminderAlarmScheduler {
    override fun schedule(plant: Plant): ScheduleResult = ScheduleResult.CANCELLED
    override fun cancel(plantId: String) = Unit
}

/**
 * Schedules gentle, non-blocking photo check-in reminders using an isolated
 * SharedPreferences registry and PendingIntent request-code namespace so
 * watering alarms and photo reminders never collide.
 */
class PhotoReminderScheduler(context: Context) : PhotoReminderAlarmScheduler {

    private val coordinator = PlantAlarmCoordinator(
        context = context,
        prefsName = PREFS_NAME,
        receiverClass = PhotoReminderReceiver::class.java,
        extraPlantId = EXTRA_PLANT_ID,
        extraPlantName = EXTRA_PLANT_NAME,
        requestCodeFor = ::requestCodeFor,
        isEligible = { plant, nowMillis ->
            (plant.photoIntervalDays > 0) && (plant.nextPhotoTimeMillis > nowMillis)
        },
        triggerAtMillisFor = { plant -> plant.nextPhotoTimeMillis },
        encodePersisted = { plant ->
            notificationJson.encodeToString(
                PersistedPhotoAlarm(
                    plantId = plant.id,
                    plantName = plant.name,
                    photoIntervalDays = plant.photoIntervalDays,
                    triggerAtMillis = plant.nextPhotoTimeMillis,
                ),
            )
        },
        decodePersisted = { raw, nowMillis ->
            val persisted = try {
                notificationJson.decodeFromString<PersistedPhotoAlarm>(raw)
            } catch (_: Exception) {
                null
            }
            if ((persisted == null) ||
                persisted.plantId.isBlank() ||
                (persisted.photoIntervalDays <= 0) ||
                (persisted.triggerAtMillis <= nowMillis)
            ) {
                null
            } else {
                Plant(
                    id = persisted.plantId,
                    name = persisted.plantName,
                    imageUri = "",
                    nextWateringTimeMillis = 0L,
                    intervalMinutes = 1,
                    photoIntervalDays = persisted.photoIntervalDays,
                    nextPhotoTimeMillis = persisted.triggerAtMillis,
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
    private data class PersistedPhotoAlarm(
        val plantId: String,
        val plantName: String,
        val photoIntervalDays: Int,
        val triggerAtMillis: Long,
    )

    companion object {
        private const val PREFS_NAME = "photo_reminder_alarm_registry"
        const val CHANNEL_ID = "PLANT_JOURNAL_CHANNEL"
        const val EXTRA_PLANT_ID = "PHOTO_PLANT_ID"
        const val EXTRA_PLANT_NAME = "PHOTO_PLANT_NAME"

        fun requestCodeFor(plantId: String): Int = "photo_checkin:$plantId".hashCode()

        fun ensureNotificationChannel(context: Context) {
            ensureChannel(
                context = context,
                channelId = CHANNEL_ID,
                nameResId = R.string.notification_journal_channel_name,
                descriptionResId = R.string.notification_journal_channel_description,
                importance = NotificationManager.IMPORTANCE_DEFAULT,
            )
        }
    }
}
