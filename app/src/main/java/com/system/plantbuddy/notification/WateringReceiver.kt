package com.system.plantbuddy.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.system.plantbuddy.R

class WateringReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        postPlantNotification(context, intent, NOTIFICATION_CONFIG)
    }

    companion object {
        private val NOTIFICATION_CONFIG = PlantNotificationConfig(
            channelId = WateringScheduler.CHANNEL_ID,
            extraPlantId = WateringScheduler.EXTRA_PLANT_ID,
            extraPlantName = WateringScheduler.EXTRA_PLANT_NAME,
            smallIconResId = R.drawable.ic_water_drop,
            titleResId = R.string.notification_watering_title,
            bodyResId = R.string.notification_watering_body,
            priority = NotificationCompat.PRIORITY_HIGH,
            requestCodeFor = { plantId -> plantId.hashCode() },
            ensureChannel = WateringScheduler::ensureNotificationChannel,
        )
    }
}
