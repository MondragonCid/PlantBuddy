package com.system.plantbuddy.notification

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.system.plantbuddy.R
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.feature.dashboard.DashboardActivity
import kotlinx.serialization.json.Json

internal val notificationJson = Json { ignoreUnknownKeys = true }

internal class PlantAlarmCoordinator(
    context: Context,
    prefsName: String,
    private val receiverClass: Class<*>,
    private val extraPlantId: String,
    private val extraPlantName: String,
    private val requestCodeFor: (String) -> Int,
    private val isEligible: (Plant, Long) -> Boolean,
    private val triggerAtMillisFor: (Plant) -> Long,
    private val encodePersisted: (Plant) -> String,
    private val decodePersisted: (String, Long) -> Plant?,
) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    fun schedule(plant: Plant): ScheduleResult {
        if (!isEligible(plant, System.currentTimeMillis())) {
            cancel(plant.id)
            return ScheduleResult.CANCELLED
        }

        val triggerAtMillis = triggerAtMillisFor(plant)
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
                    triggerAtMillis,
                    pendingIntent,
                )
                ScheduleResult.EXACT
            } catch (_: SecurityException) {
                scheduleInexact(alarmManager, triggerAtMillis, pendingIntent)
                ScheduleResult.INEXACT_FALLBACK
            }
        } else {
            scheduleInexact(alarmManager, triggerAtMillis, pendingIntent)
            ScheduleResult.INEXACT_FALLBACK
        }

        prefs.edit().putString(plant.id, encodePersisted(plant)).apply()
        return result
    }

    fun cancel(plantId: String) {
        prefs.edit().remove(plantId).apply()
        cancelSystemAlarm(plantId)
    }

    fun cancelAll() {
        val persistedIds = prefs.all.keys.toList()
        persistedIds.forEach { plantId ->
            cancelSystemAlarm(plantId)
        }
        prefs.edit().clear().apply()
    }

    fun syncAlarms(plants: List<Plant>) {
        val incomingIds = plants.mapTo(mutableSetOf()) { it.id }
        val staleIds = prefs.all.keys.filter { it !in incomingIds }
        staleIds.forEach { staleId ->
            cancel(staleId)
        }

        val now = System.currentTimeMillis()
        plants.forEach { plant ->
            if (isEligible(plant, now)) {
                schedule(plant)
            } else {
                cancel(plant.id)
            }
        }
    }

    fun reschedulePersistedAlarms() {
        val now = System.currentTimeMillis()
        val entries = prefs.all.toMap()
        entries.forEach { entry ->
            val key = entry.key
            val raw = entry.value as? String
            val plant = raw?.let { decodePersisted(it, now) }
            if (plant == null) {
                cancel(key)
            } else {
                schedule(plant)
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
        val intent = Intent(appContext, receiverClass).apply {
            putExtra(extraPlantId, plantId)
            plantName?.let { putExtra(extraPlantName, it) }
        }
        return PendingIntent.getBroadcast(
            appContext,
            requestCodeFor(plantId),
            intent,
            flags,
        )
    }
}

internal fun ensureChannel(
    context: Context,
    channelId: String,
    nameResId: Int,
    descriptionResId: Int,
    importance: Int,
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val appContext = context.applicationContext
        val channel = NotificationChannel(
            channelId,
            appContext.getString(nameResId),
            importance,
        ).apply {
            description = appContext.getString(descriptionResId)
        }
        val notificationManager =
            appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.createNotificationChannel(channel)
    }
}

internal data class PlantNotificationConfig(
    val channelId: String,
    val extraPlantId: String,
    val extraPlantName: String,
    val smallIconResId: Int,
    val titleResId: Int,
    val bodyResId: Int,
    val priority: Int,
    val requestCodeFor: (String) -> Int,
    val ensureChannel: (Context) -> Unit,
    val configureOpenIntent: Intent.(String) -> Unit = {},
)

internal fun postPlantNotification(
    context: Context,
    intent: Intent,
    config: PlantNotificationConfig,
) {
    val lacksNotificationPermission = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) &&
        (
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            )
    if (lacksNotificationPermission) {
        return
    }

    config.ensureChannel(context)

    val plantName = intent.getStringExtra(config.extraPlantName)
        ?.takeIf { it.isNotBlank() }
        ?: context.getString(R.string.notification_default_plant_name)
    val plantId = intent.getStringExtra(config.extraPlantId) ?: plantName

    val openAppIntent = Intent(context, DashboardActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_CLEAR_TOP or
            Intent.FLAG_ACTIVITY_SINGLE_TOP
        putExtra(DashboardActivity.EXTRA_FROM_NOTIFICATION, true)
        config.configureOpenIntent(this, plantId)
    }
    val requestCode = config.requestCodeFor(plantId)
    val contentIntent = PendingIntent.getActivity(
        context,
        requestCode,
        openAppIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val notification = NotificationCompat.Builder(context, config.channelId)
        .setSmallIcon(config.smallIconResId)
        .setContentTitle(context.getString(config.titleResId))
        .setContentText(context.getString(config.bodyResId, plantName))
        .setPriority(config.priority)
        .setContentIntent(contentIntent)
        .setAutoCancel(true)
        .build()

    val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    notificationManager.notify(requestCode, notification)
}
