package com.system.plantbuddy.dashboard

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.system.plantbuddy.model.DatabaseMock
import com.system.plantbuddy.model.Plant
import com.system.plantbuddy.receiver.WateringReceiver

class DashboardPresenter(private val context: Context, private val view: DashboardContract.View) : DashboardContract.Presenter {

    override fun loadPlants() {
        val plants = DatabaseMock.getPlants()
        if (plants.isEmpty()) {
            view.showEmptyState()
        } else {
            view.showPlants(plants)
        }
    }

    override fun calculateTimeRemaining(nextWateringTimeMillis: Long): String {
        val currentTime = System.currentTimeMillis()
        val timeDifference = nextWateringTimeMillis - currentTime

        return formatTime(timeDifference)
    }

    private fun formatTime(timeDifference: Long): String {
        if (timeDifference <= 0) return "Needs Water!"

        val totalSeconds = timeDifference / 1000
        val days = totalSeconds / (24 * 3600)
        val remainingAfterDays = totalSeconds % (24 * 3600)
        val hours = remainingAfterDays / 3600
        val remainingAfterHours = remainingAfterDays % 3600
        val minutes = remainingAfterHours / 60
        val seconds = remainingAfterHours % 60

        return when {
            days > 0 -> "In $days d ${hours}h"
            hours > 0 -> "In ${hours}h ${minutes}m"
            minutes > 0 -> "In ${minutes}m ${seconds}s"
            else -> "In $seconds Seconds"
        }
    }

    override fun getUpdatedStatus(plant: Plant): String {
        return calculateTimeRemaining(plant.nextWateringTimeMillis)
    }

    override fun waterPlant(plant: Plant) {
        val currentTime = System.currentTimeMillis()
        // Save current deadline for undo
        plant.previousDeadlineMillis = plant.nextWateringTimeMillis
        
        val intervalMillis = plant.intervalMinutes * 60 * 1000L
        plant.nextWateringTimeMillis = currentTime + intervalMillis
        plant.lastWateredTimeMillis = currentTime
        
        if (canScheduleExactAlarms()) {
            scheduleNotification(plant)
        } else {
            view.requestExactAlarmPermission()
        }
        loadPlants()
    }

    override fun redoWatering(plant: Plant) {
        plant.previousDeadlineMillis?.let { oldDeadline ->
            plant.nextWateringTimeMillis = oldDeadline
            plant.previousDeadlineMillis = null
            
            if (canScheduleExactAlarms()) {
                scheduleNotification(plant)
            } else {
                view.requestExactAlarmPermission()
            }
            loadPlants()
        }
    }

    private fun canScheduleExactAlarms(): Boolean {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            return alarmManager.canScheduleExactAlarms()
        }
        return true
    }

    override fun deletePlant(plant: Plant) {
        cancelNotification(plant)
        DatabaseMock.deletePlant(plant.id)
        loadPlants()
    }

    private fun scheduleNotification(plant: Plant) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, WateringReceiver::class.java).apply {
            putExtra("PLANT_ID", plant.id)
            putExtra("PLANT_NAME", plant.name)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            plant.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                plant.nextWateringTimeMillis,
                pendingIntent
            )
        } else {
            alarmManager.setExact(
                AlarmManager.RTC_WAKEUP,
                plant.nextWateringTimeMillis,
                pendingIntent
            )
        }
    }

    private fun cancelNotification(plant: Plant) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, WateringReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            plant.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(pendingIntent)
    }

    override fun searchPlants(query: String) {
        val allPlants = DatabaseMock.getPlants()
        val filteredPlants = if (query.isEmpty()) {
            allPlants
        } else {
            allPlants.filter { it.name.contains(query, ignoreCase = true) }
        }

        if (filteredPlants.isEmpty()) {
            view.showEmptyState()
        } else {
            view.showPlants(filteredPlants)
        }
    }
}