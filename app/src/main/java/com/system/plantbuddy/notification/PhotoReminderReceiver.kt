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
import com.system.plantbuddy.feature.dashboard.DashboardActivity

class PhotoReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val lacksNotificationPermission = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) &&
            (
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                )
        if (lacksNotificationPermission) {
            return
        }

        PhotoReminderScheduler.ensureNotificationChannel(context)

        val plantName = intent.getStringExtra(PhotoReminderScheduler.EXTRA_PLANT_NAME)
            ?.takeIf { it.isNotBlank() }
            ?: context.getString(R.string.notification_default_plant_name)
        val plantId = intent.getStringExtra(PhotoReminderScheduler.EXTRA_PLANT_ID) ?: plantName

        val openAppIntent = Intent(context, DashboardActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(DashboardActivity.EXTRA_FROM_NOTIFICATION, true)
            putExtra(DashboardActivity.EXTRA_OPEN_TIMELINES, true)
            putExtra(DashboardActivity.EXTRA_TARGET_PLANT_ID, plantId)
        }
        val requestCode = PhotoReminderScheduler.requestCodeFor(plantId)
        val contentIntent = PendingIntent.getActivity(
            context,
            requestCode,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, PhotoReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_sprout)
            .setContentTitle(context.getString(R.string.notification_photo_title))
            .setContentText(context.getString(R.string.notification_photo_body, plantName))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .build()

        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(requestCode, notification)
    }
}
