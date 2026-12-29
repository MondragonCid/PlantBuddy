package com.system.plantbuddy.feature.dashboard

import com.system.plantbuddy.data.mock.DatabaseMock
import com.system.plantbuddy.data.model.GardenCircle
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.data.model.PlantPhoto
import com.system.plantbuddy.data.model.User
import com.system.plantbuddy.data.repository.SessionExpiredException
import com.system.plantbuddy.domain.formatter.GrowthTimelineFormatter
import com.system.plantbuddy.domain.formatter.PhotoCheckInStatus
import com.system.plantbuddy.domain.formatter.PlantTimelineSummary
import com.system.plantbuddy.domain.formatter.WateringTimeFormatter
import com.system.plantbuddy.testutil.FakeAuthRepository
import com.system.plantbuddy.testutil.FakePhotoReminderScheduler
import com.system.plantbuddy.testutil.FakePlantPhotoStorage
import com.system.plantbuddy.testutil.FakePlantRepository
import com.system.plantbuddy.testutil.FakeWateringScheduler
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardPresenterTest {

    private class FakeDashboardView : DashboardContract.View {
        var displayedPlants: List<Plant> = emptyList()
        var displayedTimelines: List<PlantTimelineSummary> = emptyList()
        var displayedCircles: List<GardenCircle> = emptyList()
        var lastCircleResult: Pair<GardenCircle, Boolean>? = null
        var timelineDueCount: Int = 0
        var checkInSavedPlantName: String? = null
        var lastBatchWateredCount: Int = 0
        var lastSnoozed: Pair<String, Int>? = null
        var lastAdaptiveSuggestion: Triple<String, Int, Int>? = null
        var lastAdaptivePlantId: String? = null
        var lastRhythmUpdated: Pair<String, Int>? = null
        var isEmptyShown = false
        var emptyWasSearch = false
        var lastError: String? = null
        var navigatedToLogin = false

        override fun showPlants(plants: List<Plant>) {
            isEmptyShown = false
            displayedPlants = plants
        }

        override fun showTimelines(summaries: List<PlantTimelineSummary>, dueCount: Int) {
            displayedTimelines = summaries
            timelineDueCount = dueCount
        }

        override fun showCircles(circles: List<GardenCircle>, suggestedDisplayName: String) {
            displayedCircles = circles
        }

        override fun onCircleCreatedOrJoined(circle: GardenCircle, wasCreated: Boolean) {
            lastCircleResult = circle to wasCreated
        }

        override fun onCheckInSaved(plantName: String) {
            checkInSavedPlantName = plantName
        }

        override fun onBatchWatered(count: Int) {
            lastBatchWateredCount = count
        }

        override fun onSoilCheckSnoozed(plantName: String, snoozeDays: Int) {
            lastSnoozed = plantName to snoozeDays
        }

        override fun onAdaptiveRhythmSuggested(
            plantId: String,
            plantName: String,
            currentDays: Int,
            suggestedDays: Int,
        ) {
            lastAdaptivePlantId = plantId
            lastAdaptiveSuggestion = Triple(plantName, currentDays, suggestedDays)
        }

        override fun onRhythmUpdated(plantName: String, newDays: Int) {
            lastRhythmUpdated = plantName to newDays
        }

        override fun showEmptyState(isSearchActive: Boolean) {
            isEmptyShown = true
            emptyWasSearch = isSearchActive
            displayedPlants = emptyList()
        }

        override fun showError(message: String) {
            lastError = message
        }

        override fun navigateToLogin() {
            navigatedToLogin = true
        }
    }

    @Before
    fun setUp() {
        DatabaseMock.clear()
    }

    @Test
    fun calculateTimeRemaining_formatsAllUnitsAndNeverShowsZeroSeconds() = runTest {
        val now = 10_000_000L
        val presenter = DashboardPresenter(FakeDashboardView(), FakeWateringScheduler(), this, clock = { now })

        assertEquals("Check Soil", presenter.calculateTimeRemaining(now))
        assertEquals("Check Soil", presenter.calculateTimeRemaining(now - 5_000L))
        assertEquals("In 1s", presenter.calculateTimeRemaining(now + 1L))
        assertEquals("In 1s", presenter.calculateTimeRemaining(now + 500L))
        assertEquals("In 1s", presenter.calculateTimeRemaining(now + 1_000L))
        assertEquals("In 45s", presenter.calculateTimeRemaining(now + 45_000L))
        assertEquals("In 5m 10s", presenter.calculateTimeRemaining(now + 310_000L))
        assertEquals("In 2h 15m", presenter.calculateTimeRemaining(now + (2 * 3600 + 15 * 60) * 1000L))
        assertEquals("In 3d 4h", presenter.calculateTimeRemaining(now + (3 * 86_400 + 4 * 3600) * 1000L))
    }

    @Test
    fun getPlantUiState_isAtomicAtBoundary() = runTest {
        var now = 10_000_000L
        val plant = Plant(
            id = "p1",
            name = "Fern",
            imageUri = "",
            nextWateringTimeMillis = now + 500L,
            intervalMinutes = 60,
            previousDeadlineMillis = now - 1000L,
        )
        val presenter = DashboardPresenter(FakeDashboardView(), FakeWateringScheduler(), this, clock = { now })

        val wateredState = presenter.getPlantUiState(plant)
        assertEquals("In 1s", wateredState.statusText)
        assertTrue(wateredState.isWatered)
        assertTrue(wateredState.canUndoWatering)

        now = plant.nextWateringTimeMillis
        val dueState = presenter.getPlantUiState(plant)
        assertEquals("Check Soil", dueState.statusText)
        assertFalse(dueState.isWatered)
        assertFalse(dueState.canUndoWatering)
    }

    @Test
    fun searchFilter_isPreservedAcrossWaterAndDelete_andDeletesStoredPhoto() = runTest {
        val now = 10_000_000L
        val photoRef = "supabase-storage://plant-photos/uid/1.jpg"
        val fern = Plant("1", "Boston Fern", photoRef, now - 1000L, 60)
        val cactus = Plant("2", "Desert Cactus", "", now + 60_000L, 120)
        DatabaseMock.addPlant(fern)
        DatabaseMock.addPlant(cactus)

        val view = FakeDashboardView()
        val photoStorage = FakePlantPhotoStorage(isCloudStorage = false)
        val presenter = DashboardPresenter(
            view = view,
            scheduler = FakeWateringScheduler(),
            scope = this,
            photoStorage = photoStorage,
            clock = { now },
        )

        presenter.loadPlants()
        advanceUntilIdle()

        presenter.searchPlants("fern")
        assertEquals(listOf("1"), view.displayedPlants.map { it.id })

        presenter.waterPlant(fern)
        advanceUntilIdle()
        assertEquals(listOf("1"), view.displayedPlants.map { it.id })
        assertEquals(now + 60 * 60_000L, view.displayedPlants.first().nextWateringTimeMillis)

        presenter.deletePlant(view.displayedPlants.first())
        advanceUntilIdle()
        assertTrue(view.isEmptyShown)
        assertTrue(view.emptyWasSearch)
        assertEquals(listOf(photoRef), photoStorage.deletedRefs)
    }

    @Test
    fun loadPlants_distinguishesEmptyCollectionFromEmptySearch() = runTest {
        val view = FakeDashboardView()
        val presenter = DashboardPresenter(view, FakeWateringScheduler(), this)

        presenter.loadPlants()
        advanceUntilIdle()
        assertTrue(view.isEmptyShown)
        assertFalse(view.emptyWasSearch)
    }

    @Test
    fun waterAndRedoWatering_persistViaRepositoryAndCancelPastAlarm() = runTest {
        val now = 10_000_000L
        val oldDeadline = now - 5_000L
        val plant = Plant("p1", "Aloe", "", oldDeadline, 60)
        DatabaseMock.addPlant(plant)

        val scheduler = FakeWateringScheduler()
        val presenter = DashboardPresenter(FakeDashboardView(), scheduler, this, clock = { now })

        presenter.loadPlants()
        advanceUntilIdle()

        presenter.waterPlant(plant)
        advanceUntilIdle()
        val wateredPlant = DatabaseMock.getPlants().single()
        assertEquals(now + 60 * 60_000L, wateredPlant.nextWateringTimeMillis)
        assertEquals(oldDeadline, wateredPlant.previousDeadlineMillis)
        assertEquals(listOf("p1"), scheduler.scheduledIds)

        presenter.redoWatering(wateredPlant)
        advanceUntilIdle()
        val revertedPlant = DatabaseMock.getPlants().single()
        assertEquals(oldDeadline, revertedPlant.nextWateringTimeMillis)
        assertNull(revertedPlant.previousDeadlineMillis)
        assertEquals(listOf("p1"), scheduler.cancelledIds)
    }

    @Test
    fun logout_signsOutAndNavigatesToLogin() = runTest {
        val authRepo = FakeAuthRepository(activeSession = true)

        val view = FakeDashboardView()
        val presenter = DashboardPresenter(view, FakeWateringScheduler(), this, authRepository = authRepo)

        presenter.logout()
        advanceUntilIdle()

        assertEquals(1, authRepo.signOutCount)
        assertTrue(view.navigatedToLogin)
    }

    @Test
    fun deletePlant_doesNotCancelAlarmWhenRepositoryDeleteFails() = runTest {
        val plant = Plant("p1", "Aloe", "", 10_000_000L, 60)
        val failingRepo = FakePlantRepository(
            initialPlants = listOf(plant),
            onDeletePlant = { throw RuntimeException("Network unavailable") },
        )
        val view = FakeDashboardView()
        val scheduler = FakeWateringScheduler()
        val presenter = DashboardPresenter(view, scheduler, this, plantRepository = failingRepo)

        presenter.loadPlants()
        advanceUntilIdle()

        presenter.deletePlant(plant)
        advanceUntilIdle()

        assertTrue(scheduler.cancelledIds.isEmpty())
        assertEquals("Network unavailable", view.lastError)
        assertEquals(listOf("p1"), view.displayedPlants.map { it.id })
    }

    @Test
    fun logout_cancelsAllAlarmsAndSignsOut() = runTest {
        val events = mutableListOf<String>()
        val scheduler = FakeWateringScheduler(onCancelAll = { events.add("cancelAll") })
        val authRepo = FakeAuthRepository(onSignOut = { events.add("signOut") })

        val view = FakeDashboardView()
        val presenter = DashboardPresenter(view, scheduler, this, authRepository = authRepo)

        presenter.logout()
        advanceUntilIdle()

        assertEquals(listOf("cancelAll", "signOut"), events)
        assertTrue(view.navigatedToLogin)
    }

    @Test
    fun loadPlants_syncsAlarmsAndRedirectsOnSessionExpired() = runTest {
        val plant = Plant("p1", "Fern", "", 20_000_000L, 60)
        var shouldExpire = false
        val repo = FakePlantRepository(
            initialPlants = listOf(plant),
            onGetPlants = { items ->
                if (shouldExpire) throw SessionExpiredException()
                items
            },
        )
        val view = FakeDashboardView()
        val scheduler = FakeWateringScheduler()
        val presenter = DashboardPresenter(view, scheduler, this, plantRepository = repo)

        presenter.loadPlants()
        advanceUntilIdle()
        assertEquals(listOf(listOf(plant)), scheduler.syncedBatches)
        assertFalse(view.navigatedToLogin)

        shouldExpire = true
        presenter.loadPlants()
        advanceUntilIdle()
        assertEquals(1, scheduler.cancelAllCount)
        assertTrue(view.navigatedToLogin)
    }

    @Test
    fun verifySessionIfNeeded_redirectsAndCancelsAlarmsWhenNoActiveSession() = runTest {
        val authRepo = FakeAuthRepository(activeSession = false)
        val view = FakeDashboardView()
        val scheduler = FakeWateringScheduler()
        val presenter = DashboardPresenter(view, scheduler, this, authRepository = authRepo)

        presenter.verifySessionIfNeeded()
        advanceUntilIdle()

        assertEquals(1, scheduler.cancelAllCount)
        assertTrue(view.navigatedToLogin)
    }

    @Test
    fun inFlightGuard_ignoresDuplicateConcurrentWaterAndDeleteRequests() = runTest {
        val plant = Plant("p1", "Basil", "", 10_000_000L, 60)
        val updateGate = CompletableDeferred<Unit>()
        val deleteGate = CompletableDeferred<Unit>()

        val repo = FakePlantRepository(
            initialPlants = listOf(plant),
            onUpdatePlant = { updateGate.await() },
            onDeletePlant = { deleteGate.await() },
        )
        val presenter = DashboardPresenter(
            view = FakeDashboardView(),
            scheduler = FakeWateringScheduler(),
            scope = this,
            plantRepository = repo,
            clock = { 10_000_000L },
        )

        presenter.loadPlants()
        advanceUntilIdle()

        presenter.waterPlant(plant)
        assertTrue(presenter.isPlantActionInFlight(plant.id))
        presenter.waterPlant(plant)
        presenter.deletePlant(plant)
        updateGate.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, repo.updateCalls)
        assertEquals(0, repo.deleteCalls)
        assertFalse(presenter.isPlantActionInFlight(plant.id))

        presenter.deletePlant(plant)
        assertTrue(presenter.isPlantActionInFlight(plant.id))
        presenter.deletePlant(plant)
        deleteGate.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, repo.deleteCalls)
        assertFalse(presenter.isPlantActionInFlight(plant.id))
    }

    @Test
    fun photoCheckIn_neverBlocksWatering_preservesOriginAndDeletesAllRefsOnPlantDelete() = runTest {
        val now = 10_000_000_000L
        val originUri = "supabase-storage://plant-photos/uid/p1_old.jpg"
        val plant = Plant(
            id = "p1",
            name = "Fiddle Leaf",
            imageUri = originUri,
            nextWateringTimeMillis = now - 1_000L,
            intervalMinutes = 60,
            photoIntervalDays = 4,
            nextPhotoTimeMillis = now - 5_000L,
        )
        DatabaseMock.addPlant(plant)
        DatabaseMock.addPlantPhoto(
            PlantPhoto("old1", "p1", originUri, "Origin day", now - (4L * GrowthTimelineFormatter.MILLIS_PER_DAY)),
        )

        val view = FakeDashboardView()
        val photoStorage = FakePlantPhotoStorage(isCloudStorage = false)
        val photoReminderScheduler = FakePhotoReminderScheduler()
        val presenter = DashboardPresenter(
            view = view,
            scheduler = FakeWateringScheduler(),
            scope = this,
            photoStorage = photoStorage,
            clock = { now },
            photoReminderScheduler = photoReminderScheduler,
        )

        presenter.loadPlants()
        advanceUntilIdle()
        assertEquals(1, view.timelineDueCount)
        assertEquals(PhotoCheckInStatus.DueNow, view.displayedTimelines.single().checkInStatus)

        // Watering MUST succeed even while photo check-in is due.
        presenter.waterPlant(plant)
        advanceUntilIdle()
        assertTrue(DatabaseMock.getPlantById("p1")!!.isWateredAt(now))

        var finishedResult: Boolean? = null
        presenter.recordPhotoCheckIn(
            plantId = "p1",
            localUri = "content://img/day5",
            caption = "Two new leaves!",
            photoBytesProvider = { null },
            onFinished = { finishedResult = it },
        )
        advanceUntilIdle()

        assertEquals(true, finishedResult)
        assertEquals("Fiddle Leaf", view.checkInSavedPlantName)
        assertEquals(0, view.timelineDueCount)
        assertEquals(2, DatabaseMock.getPhotosForPlant("p1").size)
        assertEquals("content://img/day5", DatabaseMock.getPlantById("p1")?.imageUri)
        assertEquals(1, photoReminderScheduler.scheduledPlants.size)

        // Deleting the plant cleans up every timeline photo reference and cancels its photo reminder.
        presenter.deletePlant(DatabaseMock.getPlantById("p1")!!)
        advanceUntilIdle()
        assertTrue(DatabaseMock.getPhotosForPlant("p1").isEmpty())
        assertEquals(listOf("p1"), photoReminderScheduler.cancelledIds)
        assertTrue(photoStorage.deletedRefs.contains(originUri))
        assertTrue(photoStorage.deletedRefs.contains("content://img/day5"))
    }

    @Test
    fun createAndJoinCircle_validateInputsAndEmitCircleEvents() = runTest {
        val now = 10_000_000_000L
        DatabaseMock.registerUser(User("max@example.com", "Plant123!"))

        val view = FakeDashboardView()
        val presenter = DashboardPresenter(view = view, scheduler = FakeWateringScheduler(), scope = this, clock = { now })

        presenter.createCircle("   ", "Max")
        assertEquals("Please enter a circle name (1–50 characters).", view.lastError)

        presenter.joinCircle("BAD", "Max")
        assertEquals("Please enter a valid 6-character invite code.", view.lastError)

        presenter.createCircle("Plant Squad", "Max")
        advanceUntilIdle()
        assertEquals(1, view.displayedCircles.size)
        assertEquals("Plant Squad", view.lastCircleResult?.first?.name)
        assertEquals(true, view.lastCircleResult?.second)

        val code = view.displayedCircles.single().inviteCode
        presenter.joinCircle(code.lowercase(), "Maximus")
        advanceUntilIdle()
        assertEquals(false, view.lastCircleResult?.second)
        assertEquals(code, view.lastCircleResult?.first?.inviteCode)
    }

    @Test
    fun filterModes_andWaterAllDuePlants_filterAccuratelyAndBatchHydrateOnlyThirstyPlants() = runTest {
        val now = 10_000_000_000L
        val thirsty1 = Plant("p1", "Monstera", "uri-1", now - 2_000L, 60, photoIntervalDays = 4, nextPhotoTimeMillis = now - 1_000L)
        val thirsty2 = Plant("p2", "Snake Plant", "uri-2", now - 5_000L, 120, photoIntervalDays = 0)
        val hydrated = Plant("p3", "Fiddle Fig", "uri-3", now + 60_000L, 60, photoIntervalDays = 4, nextPhotoTimeMillis = now + 100_000L)
        DatabaseMock.addPlant(thirsty1)
        DatabaseMock.addPlant(thirsty2)
        DatabaseMock.addPlant(hydrated)

        val view = FakeDashboardView()
        val scheduler = FakeWateringScheduler()
        val presenter = DashboardPresenter(view = view, scheduler = scheduler, scope = this, clock = { now })

        presenter.loadPlants()
        advanceUntilIdle()
        assertEquals(listOf("p1", "p2", "p3"), view.displayedPlants.map { it.id })

        presenter.setFilterMode(PlantFilterMode.NEEDS_WATER)
        assertEquals(listOf("p1", "p2"), view.displayedPlants.map { it.id })

        presenter.setFilterMode(PlantFilterMode.SNAPSHOT_DUE)
        assertEquals(listOf("p1"), view.displayedPlants.map { it.id })

        presenter.setFilterMode(PlantFilterMode.ALL)
        presenter.waterAllDuePlants()
        advanceUntilIdle()

        assertEquals(2, view.lastBatchWateredCount)
        assertEquals(listOf("p1", "p2"), scheduler.scheduledPlants.map { it.id })
        assertTrue(DatabaseMock.getPlantById("p1")!!.isWateredAt(now))
        assertTrue(DatabaseMock.getPlantById("p2")!!.isWateredAt(now))
        assertEquals(now + 60_000L, DatabaseMock.getPlantById("p3")!!.nextWateringTimeMillis)

        presenter.setFilterMode(PlantFilterMode.NEEDS_WATER)
        assertTrue(view.isEmptyShown)
        assertTrue(view.emptyWasSearch)
        assertEquals(3, view.displayedTimelines.size)
    }

    @Test
    fun snoozeSoilCheck_advancesDeadlineOnlyAndPreservesLastWateredHistory() = runTest {
        val now = 20_000_000_000L
        val originalLastWatered = now - (4L * WateringTimeFormatter.MILLIS_PER_DAY)
        val oldDeadline = now - 5_000L
        val plant = Plant(
            id = "p-snooze",
            name = "Monstera",
            imageUri = "",
            nextWateringTimeMillis = oldDeadline,
            intervalMinutes = 4 * WateringTimeFormatter.MINUTES_PER_DAY,
            lastWateredTimeMillis = originalLastWatered,
        )
        DatabaseMock.addPlant(plant)

        val view = FakeDashboardView()
        val scheduler = FakeWateringScheduler()
        val presenter = DashboardPresenter(view = view, scheduler = scheduler, scope = this, clock = { now })

        presenter.loadPlants()
        advanceUntilIdle()

        assertEquals(2, presenter.getPlantUiState(plant).snoozeDays)

        presenter.snoozeSoilCheck(plant)
        advanceUntilIdle()

        val snoozed = DatabaseMock.getPlantById("p-snooze")!!
        assertEquals(originalLastWatered, snoozed.lastWateredTimeMillis)
        assertEquals(oldDeadline, snoozed.previousDeadlineMillis)
        assertEquals(now + (2L * WateringTimeFormatter.MILLIS_PER_DAY), snoozed.nextWateringTimeMillis)
        assertEquals(listOf("p-snooze"), scheduler.scheduledIds)
        assertEquals("Monstera" to 2, view.lastSnoozed)
    }

    @Test
    fun waterPlant_suggestsAdaptiveRhythmAndApplySuggestedRhythmUpdatesSchedule() = runTest {
        val now = 30_000_000_000L
        val sixDaysAgo = now - (6L * WateringTimeFormatter.MILLIS_PER_DAY)
        val plant = Plant(
            id = "p-adapt",
            name = "Monstera",
            imageUri = "",
            nextWateringTimeMillis = now - 2_000L,
            intervalMinutes = 4 * WateringTimeFormatter.MINUTES_PER_DAY,
            lastWateredTimeMillis = sixDaysAgo,
        )
        DatabaseMock.addPlant(plant)

        val view = FakeDashboardView()
        val scheduler = FakeWateringScheduler()
        val presenter = DashboardPresenter(view = view, scheduler = scheduler, scope = this, clock = { now })

        presenter.loadPlants()
        advanceUntilIdle()

        presenter.waterPlant(plant)
        advanceUntilIdle()

        assertEquals("p-adapt", view.lastAdaptivePlantId)
        assertEquals(Triple("Monstera", 4, 6), view.lastAdaptiveSuggestion)

        presenter.applySuggestedRhythm("p-adapt", 6)
        advanceUntilIdle()

        val updated = DatabaseMock.getPlantById("p-adapt")!!
        assertEquals(6 * WateringTimeFormatter.MINUTES_PER_DAY, updated.intervalMinutes)
        assertEquals(now + (6L * WateringTimeFormatter.MILLIS_PER_DAY), updated.nextWateringTimeMillis)
        assertEquals("Monstera" to 6, view.lastRhythmUpdated)
    }
}
