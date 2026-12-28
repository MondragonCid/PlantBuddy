package com.system.plantbuddy.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class WateringBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action in RESCHEDULE_ACTIONS) {
            val appContext = context.applicationContext
            WateringScheduler(appContext).reschedulePersistedAlarms()
            PhotoReminderScheduler(appContext).reschedulePersistedAlarms()
        }
    }

    companion object {
        private val RESCHEDULE_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
        )
    }
}
