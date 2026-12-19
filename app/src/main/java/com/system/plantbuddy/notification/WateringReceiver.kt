package com.system.plantbuddy.notification

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.system.plantbuddy.R
import com.system.plantbuddy.feature.auth.login.LoginActivity

class WateringReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val lacksNotificationPermission = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) &&
            (
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                )
        if (lacksNotificationPermission) {
            return
        }

        WateringScheduler.ensureNotificationChannel(context)

        val plantName = intent.getStringExtra(WateringScheduler.EXTRA_PLANT_NAME)
            ?.takeIf { it.isNotBlank() }
            ?: context.getString(R.string.notification_default_plant_name)
        val plantId = intent.getStringExtra(WateringScheduler.EXTRA_PLANT_ID) ?: plantName

        val openAppIntent = (
            context.packageManager.getLaunchIntentForPackage(context.packageName)
                ?: Intent(context, LoginActivity::class.java)
            ).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            plantId.hashCode(),
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, WateringScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_water_drop)
            .setContentTitle(context.getString(R.string.notification_watering_title))
            .setContentText(context.getString(R.string.notification_watering_body, plantName))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .build()

        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(plantId.hashCode(), notification)
    }
}
