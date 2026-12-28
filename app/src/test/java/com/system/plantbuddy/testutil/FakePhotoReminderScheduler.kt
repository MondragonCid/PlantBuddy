package com.system.plantbuddy.testutil

import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.notification.PhotoReminderAlarmScheduler
import com.system.plantbuddy.notification.ScheduleResult

class FakePhotoReminderScheduler(
    private val scheduleResult: ScheduleResult = ScheduleResult.EXACT,
) : PhotoReminderAlarmScheduler {
    val scheduledPlants = mutableListOf<Plant>()
    val cancelledIds = mutableListOf<String>()
    var cancelAllCount = 0
    val syncedBatches = mutableListOf<List<Plant>>()
    var rescheduleCount = 0

    override fun schedule(plant: Plant): ScheduleResult {
        scheduledPlants.add(plant)
        return scheduleResult
    }

    override fun cancel(plantId: String) {
        cancelledIds.add(plantId)
    }

    override fun cancelAll() {
        cancelAllCount++
    }

    override fun syncAlarms(plants: List<Plant>) {
        syncedBatches.add(plants)
    }

    override fun reschedulePersistedAlarms() {
        rescheduleCount++
    }
}
