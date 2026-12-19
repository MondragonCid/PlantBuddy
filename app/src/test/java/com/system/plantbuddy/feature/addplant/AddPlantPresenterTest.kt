package com.system.plantbuddy.feature.addplant

import com.system.plantbuddy.data.DatabaseMock
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.notification.ScheduleResult
import com.system.plantbuddy.notification.WateringAlarmScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AddPlantPresenterTest {

    private class FakeAddPlantView : AddPlantContract.View {
        var successMessage: String? = null
        var errorMessage: String? = null
        var closed = false

        override fun showSuccess(message: String) {
            successMessage = message
        }

        override fun showError(message: String) {
            errorMessage = message
        }

        override fun closeScreen() {
            closed = true
        }
    }

    private class FakeScheduler(
        private val resultToReturn: ScheduleResult = ScheduleResult.EXACT,
    ) : WateringAlarmScheduler {
        val scheduledPlants = mutableListOf<Plant>()
        val cancelledIds = mutableListOf<String>()

        override fun schedule(plant: Plant): ScheduleResult {
            scheduledPlants.add(plant)
            return resultToReturn
        }

        override fun cancel(plantId: String) {
            cancelledIds.add(plantId)
        }
    }

    @Before
    fun setUp() {
        DatabaseMock.clear()
    }

    @Test
    fun savePlant_rejectsWhitespaceOnlyName() {
        val view = FakeAddPlantView()
        val scheduler = FakeScheduler()
        val presenter = AddPlantPresenter(view, scheduler)

        presenter.savePlant("   ", "1", "0", "")

        assertEquals(0, DatabaseMock.getPlants().size)
        assertFalse(view.closed)
        assertEquals(
            "Please fill in plant name and at least one interval field",
            view.errorMessage,
        )
    }

    @Test
    fun savePlant_rejectsZeroInterval() {
        val view = FakeAddPlantView()
        val presenter = AddPlantPresenter(view, FakeScheduler())

        presenter.savePlant("Fern", "0", "0", "")

        assertEquals(0, DatabaseMock.getPlants().size)
        assertEquals("Please enter a valid interval", view.errorMessage)
    }

    @Test
    fun savePlant_rejectsIntervalAbove365DaysWithoutLongOverflow() {
        val view = FakeAddPlantView()
        val presenter = AddPlantPresenter(view, FakeScheduler())

        presenter.savePlant("Cactus", "9999", "0", "")
        assertEquals(0, DatabaseMock.getPlants().size)
        assertEquals("Interval cannot exceed 365 days", view.errorMessage)

        presenter.savePlant("Cactus", "999999999999999999", "0", "")
        assertEquals(0, DatabaseMock.getPlants().size)
        assertEquals("Interval cannot exceed 365 days", view.errorMessage)
    }

    @Test
    fun savePlant_savesOnceAndClosesEvenWhenInexactFallback() {
        val now = 1_000_000L
        val view = FakeAddPlantView()
        val scheduler = FakeScheduler(ScheduleResult.INEXACT_FALLBACK)
        val presenter = AddPlantPresenter(view, scheduler, clock = { now })

        presenter.savePlant("  Monstera  ", "1", "30", "content://img/1")

        val plants = DatabaseMock.getPlants()
        assertEquals(1, plants.size)
        assertEquals("Monstera", plants.first().name)
        assertEquals(90, plants.first().intervalMinutes)
        assertEquals(now + 90 * 60_000L, plants.first().nextWateringTimeMillis)
        assertEquals(1, scheduler.scheduledPlants.size)
        assertTrue(view.closed)
        assertEquals("Plant saved! Reminders may be slightly delayed.", view.successMessage)
    }
}
