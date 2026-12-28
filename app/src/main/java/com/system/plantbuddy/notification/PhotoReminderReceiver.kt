package com.system.plantbuddy.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.system.plantbuddy.R
import com.system.plantbuddy.data.AppPreferences
import com.system.plantbuddy.feature.dashboard.DashboardActivity

class PhotoReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!AppPreferences.isPhotoRemindersEnabled(context)) {
            return
        }
        postPlantNotification(context, intent, NOTIFICATION_CONFIG)
    }

    companion object {
        private val NOTIFICATION_CONFIG = PlantNotificationConfig(
            channelId = PhotoReminderScheduler.CHANNEL_ID,
            extraPlantId = PhotoReminderScheduler.EXTRA_PLANT_ID,
            extraPlantName = PhotoReminderScheduler.EXTRA_PLANT_NAME,
            smallIconResId = R.drawable.ic_sprout,
            titleResId = R.string.notification_photo_title,
            bodyResId = R.string.notification_photo_body,
            priority = NotificationCompat.PRIORITY_DEFAULT,
            requestCodeFor = PhotoReminderScheduler::requestCodeFor,
            ensureChannel = PhotoReminderScheduler::ensureNotificationChannel,
            configureOpenIntent = { plantId ->
                putExtra(DashboardActivity.EXTRA_OPEN_TIMELINES, true)
                putExtra(DashboardActivity.EXTRA_TARGET_PLANT_ID, plantId)
            },
        )
    }
}
