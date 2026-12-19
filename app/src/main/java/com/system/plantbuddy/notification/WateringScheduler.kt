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

enum class ScheduleResult {
    EXACT,
    INEXACT_FALLBACK,
    CANCELLED,
}

interface WateringAlarmScheduler {
    fun schedule(plant: Plant): ScheduleResult
    fun cancel(plantId: String)
}

class WateringScheduler(context: Context) : WateringAlarmScheduler {

    private val appContext = context.applicationContext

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

        return if (canScheduleExactAlarms(alarmManager)) {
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
    }

    override fun cancel(plantId: String) {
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

    companion object {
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
