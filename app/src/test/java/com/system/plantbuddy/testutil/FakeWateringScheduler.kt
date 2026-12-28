package com.system.plantbuddy.testutil

import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.notification.ScheduleResult
import com.system.plantbuddy.notification.WateringAlarmScheduler

class FakeWateringScheduler(
    private val scheduleResult: ScheduleResult = ScheduleResult.EXACT,
    private val onCancelAll: () -> Unit = {},
) : WateringAlarmScheduler {
    val scheduledPlants = mutableListOf<Plant>()
    val scheduledIds = mutableListOf<String>()
    val cancelledIds = mutableListOf<String>()
    var cancelAllCount = 0
    val syncedBatches = mutableListOf<List<Plant>>()
    var rescheduleCount = 0

    override fun schedule(plant: Plant): ScheduleResult {
        scheduledPlants.add(plant)
        scheduledIds.add(plant.id)
        return scheduleResult
    }

    override fun cancel(plantId: String) {
        cancelledIds.add(plantId)
    }

    override fun cancelAll() {
        cancelAllCount++
        onCancelAll()
    }

    override fun syncAlarms(plants: List<Plant>) {
        syncedBatches.add(plants)
    }

    override fun reschedulePersistedAlarms() {
        rescheduleCount++
    }
}
