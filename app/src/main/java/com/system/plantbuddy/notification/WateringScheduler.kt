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

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    override fun schedule(plant: Plant): ScheduleResult {
        if (plant.nextWateringTimeMillis <= System.currentTimeMillis()) {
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
                    plant.nextWateringTimeMillis,
                    pendingIntent,
                )
                ScheduleResult.EXACT
            } catch (_: SecurityException) {
                scheduleInexact(alarmManager, plant.nextWateringTimeMillis, pendingIntent)
                ScheduleResult.INEXACT_FALLBACK
            }
        } else {
            scheduleInexact(alarmManager, plant.nextWateringTimeMillis, pendingIntent)
            ScheduleResult.INEXACT_FALLBACK
        }

        val persisted = PersistedAlarm(
            plantId = plant.id,
            plantName = plant.name,
            triggerAtMillis = plant.nextWateringTimeMillis,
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
            if (plant.nextWateringTimeMillis > now) {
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
                    json.decodeFromString<PersistedAlarm>(it)
                } catch (_: Exception) {
                    null
                }
            }
            if ((persisted == null) || persisted.plantId.isBlank() || (persisted.triggerAtMillis <= now)) {
                cancel(key)
            } else {
                schedule(
                    Plant(
                        id = persisted.plantId,
                        name = persisted.plantName,
                        imageUri = "",
                        nextWateringTimeMillis = persisted.triggerAtMillis,
                        intervalMinutes = 1,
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
        val intent = Intent(appContext, WateringReceiver::class.java).apply {
            putExtra(EXTRA_PLANT_ID, plantId)
            plantName?.let { putExtra(EXTRA_PLANT_NAME, it) }
        }
        return PendingIntent.getBroadcast(
            appContext,
            plantId.hashCode(),
            intent,
            flags,
        )
    }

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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val appContext = context.applicationContext
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    appContext.getString(R.string.notification_channel_name),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = appContext.getString(R.string.notification_channel_description)
                }
                val notificationManager =
                    appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                notificationManager.createNotificationChannel(channel)
            }
        }
    }
}
