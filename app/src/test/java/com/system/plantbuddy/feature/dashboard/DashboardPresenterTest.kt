package com.system.plantbuddy.feature.dashboard

import com.system.plantbuddy.data.DatabaseMock
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.notification.ScheduleResult
import com.system.plantbuddy.notification.WateringAlarmScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DashboardPresenterTest {

    private class FakeDashboardView : DashboardContract.View {
        var displayedPlants: List<Plant> = emptyList()
        var isEmptyShown = false
        var emptyWasSearch = false

        override fun showPlants(plants: List<Plant>) {
            isEmptyShown = false
            displayedPlants = plants
        }

        override fun showEmptyState(isSearchActive: Boolean) {
            isEmptyShown = true
            emptyWasSearch = isSearchActive
            displayedPlants = emptyList()
        }
    }

    private class FakeScheduler : WateringAlarmScheduler {
        val scheduledIds = mutableListOf<String>()
        val cancelledIds = mutableListOf<String>()

        override fun schedule(plant: Plant): ScheduleResult {
            scheduledIds.add(plant.id)
            return ScheduleResult.EXACT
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
    fun calculateTimeRemaining_formatsAllUnitsAndNeverShowsZeroSeconds() {
        val now = 10_000_000L
        val presenter = DashboardPresenter(FakeDashboardView(), FakeScheduler(), clock = { now })

        assertEquals("Needs Water!", presenter.calculateTimeRemaining(now))
        assertEquals("Needs Water!", presenter.calculateTimeRemaining(now - 5_000L))
        assertEquals("In 1s", presenter.calculateTimeRemaining(now + 1L))
        assertEquals("In 1s", presenter.calculateTimeRemaining(now + 500L))
        assertEquals("In 1s", presenter.calculateTimeRemaining(now + 1_000L))
        assertEquals("In 45s", presenter.calculateTimeRemaining(now + 45_000L))
        assertEquals("In 5m 10s", presenter.calculateTimeRemaining(now + 310_000L))
        assertEquals("In 2h 15m", presenter.calculateTimeRemaining(now + (2 * 3600 + 15 * 60) * 1000L))
        assertEquals("In 3d 4h", presenter.calculateTimeRemaining(now + (3 * 86_400 + 4 * 3600) * 1000L))
    }

    @Test
    fun getPlantUiState_isAtomicAtBoundary() {
        var now = 10_000_000L
        val plant = Plant("p1", "Fern", "", nextWateringTimeMillis = now + 500L, intervalMinutes = 60, previousDeadlineMillis = now - 1000L)
        val presenter = DashboardPresenter(FakeDashboardView(), FakeScheduler(), clock = { now })

        val wateredState = presenter.getPlantUiState(plant)
        assertEquals("In 1s", wateredState.statusText)
        assertTrue(wateredState.isWatered)
        assertTrue(wateredState.canUndoWatering)

        now = plant.nextWateringTimeMillis
        val dueState = presenter.getPlantUiState(plant)
        assertEquals("Needs Water!", dueState.statusText)
        assertFalse(dueState.isWatered)
        assertFalse(dueState.canUndoWatering)
    }

    @Test
    fun searchFilter_isPreservedAcrossWaterAndDelete() {
        val now = 10_000_000L
        val fern = Plant("1", "Boston Fern", "", now - 1000L, 60)
        val cactus = Plant("2", "Desert Cactus", "", now + 60_000L, 120)
        DatabaseMock.addPlant(fern)
        DatabaseMock.addPlant(cactus)

        val view = FakeDashboardView()
        val presenter = DashboardPresenter(view, FakeScheduler(), clock = { now })

        presenter.searchPlants("fern")
        assertEquals(listOf("1"), view.displayedPlants.map { it.id })

        presenter.waterPlant(fern)
        assertEquals(listOf("1"), view.displayedPlants.map { it.id })
        assertEquals(now + 60 * 60_000L, view.displayedPlants.first().nextWateringTimeMillis)

        presenter.deletePlant(view.displayedPlants.first())
        assertTrue(view.isEmptyShown)
        assertTrue(view.emptyWasSearch)
    }

    @Test
    fun loadPlants_distinguishesEmptyCollectionFromEmptySearch() {
        val view = FakeDashboardView()
        val presenter = DashboardPresenter(view, FakeScheduler())

        presenter.loadPlants()
        assertTrue(view.isEmptyShown)
        assertFalse(view.emptyWasSearch)
    }

    @Test
    fun waterAndRedoWatering_persistViaRepositoryAndCancelPastAlarm() {
        val now = 10_000_000L
        val oldDeadline = now - 5_000L
        val plant = Plant("p1", "Aloe", "", oldDeadline, 60)
        DatabaseMock.addPlant(plant)

        val scheduler = FakeScheduler()
        val presenter = DashboardPresenter(FakeDashboardView(), scheduler, clock = { now })

        presenter.waterPlant(plant)
        val wateredPlant = DatabaseMock.getPlants().single()
        assertEquals(now + 60 * 60_000L, wateredPlant.nextWateringTimeMillis)
        assertEquals(oldDeadline, wateredPlant.previousDeadlineMillis)
        assertEquals(listOf("p1"), scheduler.scheduledIds)

        presenter.redoWatering(wateredPlant)
        val revertedPlant = DatabaseMock.getPlants().single()
        assertEquals(oldDeadline, revertedPlant.nextWateringTimeMillis)
        assertNull(revertedPlant.previousDeadlineMillis)
        assertEquals(listOf("p1"), scheduler.cancelledIds)
    }
}
