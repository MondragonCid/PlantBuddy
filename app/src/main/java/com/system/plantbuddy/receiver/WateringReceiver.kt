package com.system.plantbuddy.receiver

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.system.plantbuddy.R

class WateringReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val plantName = intent.getStringExtra("PLANT_NAME") ?: "Your plant"
        val plantId = intent.getStringExtra("PLANT_ID") ?: ""

        val builder = NotificationCompat.Builder(context, "PLANT_CARE_CHANNEL")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Watering Time!")
            .setContentText("$plantName needs some watering!")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(plantId.hashCode(), builder.build())
    }
}
