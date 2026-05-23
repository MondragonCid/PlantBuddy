package com.system.plantbuddy.addplant

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.system.plantbuddy.model.DatabaseMock
import com.system.plantbuddy.model.Plant
import com.system.plantbuddy.receiver.WateringReceiver
import java.util.UUID

class AddPlantPresenter(private val context: Context, private val view: AddPlantContract.View) : AddPlantContract.Presenter {

    override fun savePlant(name: String, hours: String, minutes: String, imageUri: String) {
        if (name.isEmpty() || (hours.isEmpty() && minutes.isEmpty())) {
            view.showError("Please fill in plant name and at least one interval field")
            return
        }

        val h = hours.toIntOrNull() ?: 0
        val m = minutes.toIntOrNull() ?: 0

        if (h < 0 || m < 0 || (h == 0 && m == 0)) {
            view.showError("Please enter a valid interval")
            return
        }

        val totalMinutes = (h * 60) + m
        val nextWateringTime = System.currentTimeMillis() + (totalMinutes * 60 * 1000L)

        val newPlant = Plant(
            id = UUID.randomUUID().toString(),
            name = name,
            imageUri = imageUri,
            nextWateringTimeMillis = nextWateringTime,
            intervalMinutes = totalMinutes
        )

        DatabaseMock.addPlant(newPlant)
        if (canScheduleExactAlarms()) {
            scheduleNotification(newPlant)
            view.showSuccess("Plant saved successfully!")
            view.closeScreen()
        } else {
            view.requestExactAlarmPermission()
        }
    }

    private fun canScheduleExactAlarms(): Boolean {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            return alarmManager.canScheduleExactAlarms()
        }
        return true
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

        alarmManager.setExactAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            plant.nextWateringTimeMillis,
            pendingIntent
        )
    }
}