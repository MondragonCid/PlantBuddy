package com.system.plantbuddy.notification

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.system.plantbuddy.R
import com.system.plantbuddy.data.model.Plant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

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

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    override fun schedule(plant: Plant): ScheduleResult {
        if ((plant.photoIntervalDays <= 0) || (plant.nextPhotoTimeMillis <= System.currentTimeMillis())) {
            cancel(plant.id)
            return ScheduleResult.CANCELLED
        }

        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = buildPendingIntent(
            plantId = plant.id,
            plantName = plant.name,
            flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return ScheduleResult.CANCELLED

        val result = if (canScheduleExactAlarms(alarmManager)) {
            try {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    plant.nextPhotoTimeMillis,
                    pendingIntent,
                )
                ScheduleResult.EXACT
            } catch (_: SecurityException) {
                scheduleInexact(alarmManager, plant.nextPhotoTimeMillis, pendingIntent)
                ScheduleResult.INEXACT_FALLBACK
            }
        } else {
            scheduleInexact(alarmManager, plant.nextPhotoTimeMillis, pendingIntent)
            ScheduleResult.INEXACT_FALLBACK
        }

        val persisted = PersistedPhotoAlarm(
            plantId = plant.id,
            plantName = plant.name,
            photoIntervalDays = plant.photoIntervalDays,
            triggerAtMillis = plant.nextPhotoTimeMillis,
        )
        prefs.edit().putString(plant.id, json.encodeToString(persisted)).apply()
        return result
    }

    override fun cancel(plantId: String) {
        prefs.edit().remove(plantId).apply()
        cancelSystemAlarm(plantId)
    }

    override fun cancelAll() {
        val persistedIds = prefs.all.keys.toList()
        persistedIds.forEach { plantId ->
            cancelSystemAlarm(plantId)
        }
        prefs.edit().clear().apply()
    }

    override fun syncAlarms(plants: List<Plant>) {
        val incomingIds = plants.mapTo(mutableSetOf()) { it.id }
        val staleIds = prefs.all.keys.filter { it !in incomingIds }
        staleIds.forEach { staleId ->
            cancel(staleId)
        }

        val now = System.currentTimeMillis()
        plants.forEach { plant ->
            if ((plant.photoIntervalDays > 0) && (plant.nextPhotoTimeMillis > now)) {
                schedule(plant)
            } else {
                cancel(plant.id)
            }
        }
    }

    override fun reschedulePersistedAlarms() {
        val now = System.currentTimeMillis()
        val entries = prefs.all.toMap()
        entries.forEach { entry ->
            val key = entry.key
            val raw = entry.value as? String
            val persisted = raw?.let {
                try {
                    json.decodeFromString<PersistedPhotoAlarm>(it)
                } catch (_: Exception) {
                    null
                }
            }
            if ((persisted == null) ||
                persisted.plantId.isBlank() ||
                (persisted.photoIntervalDays <= 0) ||
                (persisted.triggerAtMillis <= now)
            ) {
                cancel(key)
            } else {
                schedule(
                    Plant(
                        id = persisted.plantId,
                        name = persisted.plantName,
                        imageUri = "",
                        nextWateringTimeMillis = 0L,
                        intervalMinutes = 1,
                        photoIntervalDays = persisted.photoIntervalDays,
                        nextPhotoTimeMillis = persisted.triggerAtMillis,
                    ),
                )
            }
        }
    }

    private fun cancelSystemAlarm(plantId: String) {
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = buildPendingIntent(
            plantId = plantId,
            plantName = null,
            flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    private fun canScheduleExactAlarms(alarmManager: AlarmManager): Boolean =
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) || alarmManager.canScheduleExactAlarms()

    private fun scheduleInexact(
        alarmManager: AlarmManager,
        triggerAtMillis: Long,
        pendingIntent: PendingIntent,
    ) {
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerAtMillis,
            pendingIntent,
        )
    }

    private fun buildPendingIntent(
        plantId: String,
        plantName: String?,
        flags: Int,
    ): PendingIntent? {
        val intent = Intent(appContext, PhotoReminderReceiver::class.java).apply {
            putExtra(EXTRA_PLANT_ID, plantId)
            plantName?.let { putExtra(EXTRA_PLANT_NAME, it) }
        }
        return PendingIntent.getBroadcast(
            appContext,
            requestCodeFor(plantId),
            intent,
            flags,
        )
    }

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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val appContext = context.applicationContext
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    appContext.getString(R.string.notification_journal_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = appContext.getString(R.string.notification_journal_channel_description)
                }
                val notificationManager =
                    appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                notificationManager.createNotificationChannel(channel)
            }
        }
    }
}
