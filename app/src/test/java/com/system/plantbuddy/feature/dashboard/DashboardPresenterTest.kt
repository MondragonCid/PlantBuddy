package com.system.plantbuddy.feature.dashboard

import com.system.plantbuddy.data.mock.DatabaseMock
import com.system.plantbuddy.data.model.GardenCircle
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.data.model.PlantPhoto
import com.system.plantbuddy.data.model.User
import com.system.plantbuddy.data.repository.AuthProvider
import com.system.plantbuddy.data.repository.AuthRepository
import com.system.plantbuddy.data.repository.AuthResult
import com.system.plantbuddy.data.repository.PlantPhotoStorage
import com.system.plantbuddy.data.repository.PlantRepository
import com.system.plantbuddy.data.repository.SessionExpiredException
import com.system.plantbuddy.domain.formatter.GrowthTimelineFormatter
import com.system.plantbuddy.domain.formatter.PhotoCheckInStatus
import com.system.plantbuddy.domain.formatter.PlantTimelineSummary
import com.system.plantbuddy.notification.PhotoReminderAlarmScheduler
import com.system.plantbuddy.notification.ScheduleResult
import com.system.plantbuddy.notification.WateringAlarmScheduler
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

    private class FakeScheduler : WateringAlarmScheduler {
        val scheduledIds = mutableListOf<String>()
        val cancelledIds = mutableListOf<String>()
        var cancelAllCount = 0
        val syncedBatches = mutableListOf<List<Plant>>()

        override fun schedule(plant: Plant): ScheduleResult {
            scheduledIds.add(plant.id)
            return ScheduleResult.EXACT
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
    }

    private class FakePhotoStorage : PlantPhotoStorage {
        override val isCloudStorage: Boolean = false
        val deletedRefs = mutableListOf<String>()
        override suspend fun uploadPlantPhoto(plantId: String, jpegBytes: ByteArray): String? = null
        override suspend fun downloadPlantPhoto(storageRef: String): ByteArray? = null
        override suspend fun deletePlantPhoto(storageRef: String) {
            deletedRefs.add(storageRef)
        }
    }

    @Before
    fun setUp() {
        DatabaseMock.clear()
    }

    @Test
    fun calculateTimeRemaining_formatsAllUnitsAndNeverShowsZeroSeconds() = runTest {
        val now = 10_000_000L
        val presenter = DashboardPresenter(FakeDashboardView(), FakeScheduler(), this, clock = { now })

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
        val presenter = DashboardPresenter(FakeDashboardView(), FakeScheduler(), this, clock = { now })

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
    fun searchFilter_isPreservedAcrossWaterAndDelete_andDeletesStoredPhoto() = runTest {
        val now = 10_000_000L
        val photoRef = "supabase-storage://plant-photos/uid/1.jpg"
        val fern = Plant("1", "Boston Fern", photoRef, now - 1000L, 60)
        val cactus = Plant("2", "Desert Cactus", "", now + 60_000L, 120)
        DatabaseMock.addPlant(fern)
        DatabaseMock.addPlant(cactus)

        val view = FakeDashboardView()
        val photoStorage = FakePhotoStorage()
        val presenter = DashboardPresenter(
            view = view,
            scheduler = FakeScheduler(),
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
        val presenter = DashboardPresenter(view, FakeScheduler(), this)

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

        val scheduler = FakeScheduler()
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
        var signedOut = false
        val authRepo = object : AuthRepository {
            override suspend fun registerUser(user: User): AuthResult =
                AuthResult.Authenticated(AuthProvider.EMAIL)
            override suspend fun loginWithEmail(email: String, password: String): AuthResult =
                AuthResult.Authenticated(AuthProvider.EMAIL)
            override suspend fun signInWithProvider(provider: AuthProvider): AuthResult =
                AuthResult.OAuthLaunched
            override suspend fun hasActiveSession(): Boolean = true
            override suspend fun signOut() {
                signedOut = true
            }
        }

        val view = FakeDashboardView()
        val presenter = DashboardPresenter(view, FakeScheduler(), this, authRepository = authRepo)

        presenter.logout()
        advanceUntilIdle()

        assertTrue(signedOut)
        assertTrue(view.navigatedToLogin)
    }

    @Test
    fun deletePlant_doesNotCancelAlarmWhenRepositoryDeleteFails() = runTest {
        val plant = Plant("p1", "Aloe", "", 10_000_000L, 60)
        val failingRepo = object : PlantRepository {
            override suspend fun getPlants(): List<Plant> = listOf(plant)
            override suspend fun getPlantById(plantId: String): Plant? =
                getPlants().firstOrNull { item -> item.id == plantId }
            override suspend fun addPlant(plant: Plant) = Unit
            override suspend fun updatePlant(plant: Plant) = Unit
            override suspend fun deletePlant(plantId: String) {
                throw RuntimeException("Network unavailable")
            }
        }
        val view = FakeDashboardView()
        val scheduler = FakeScheduler()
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
        val scheduler = object : WateringAlarmScheduler {
            override fun schedule(plant: Plant): ScheduleResult = ScheduleResult.EXACT
            override fun cancel(plantId: String) = Unit
            override fun cancelAll() {
                events.add("cancelAll")
            }
        }
        val authRepo = object : AuthRepository {
            override suspend fun registerUser(user: User): AuthResult =
                AuthResult.Authenticated(AuthProvider.EMAIL)
            override suspend fun loginWithEmail(email: String, password: String): AuthResult =
                AuthResult.Authenticated(AuthProvider.EMAIL)
            override suspend fun signInWithProvider(provider: AuthProvider): AuthResult =
                AuthResult.OAuthLaunched
            override suspend fun hasActiveSession(): Boolean = true
            override suspend fun signOut() {
                events.add("signOut")
            }
        }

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
        val repo = object : PlantRepository {
            override suspend fun getPlants(): List<Plant> {
                if (shouldExpire) throw SessionExpiredException()
                return listOf(plant)
            }
            override suspend fun getPlantById(plantId: String): Plant? =
                getPlants().firstOrNull { item -> item.id == plantId }
            override suspend fun addPlant(plant: Plant) = Unit
            override suspend fun updatePlant(plant: Plant) = Unit
            override suspend fun deletePlant(plantId: String) = Unit
        }
        val view = FakeDashboardView()
        val scheduler = FakeScheduler()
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
        val authRepo = object : AuthRepository {
            override suspend fun registerUser(user: User): AuthResult =
                AuthResult.Authenticated(AuthProvider.EMAIL)
            override suspend fun loginWithEmail(email: String, password: String): AuthResult =
                AuthResult.Authenticated(AuthProvider.EMAIL)
            override suspend fun signInWithProvider(provider: AuthProvider): AuthResult =
                AuthResult.OAuthLaunched
            override suspend fun hasActiveSession(): Boolean = false
            override suspend fun signOut() = Unit
        }
        val view = FakeDashboardView()
        val scheduler = FakeScheduler()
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
        var updateCalls = 0
        var deleteCalls = 0

        val repo = object : PlantRepository {
            override suspend fun getPlants(): List<Plant> = listOf(plant)
            override suspend fun getPlantById(plantId: String): Plant? =
                getPlants().firstOrNull { item -> item.id == plantId }
            override suspend fun addPlant(plant: Plant) = Unit
            override suspend fun updatePlant(plant: Plant) {
                updateCalls++
                updateGate.await()
            }
            override suspend fun deletePlant(plantId: String) {
                deleteCalls++
                deleteGate.await()
            }
        }
        val presenter = DashboardPresenter(
            view = FakeDashboardView(),
            scheduler = FakeScheduler(),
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

        assertEquals(1, updateCalls)
        assertEquals(0, deleteCalls)
        assertFalse(presenter.isPlantActionInFlight(plant.id))

        presenter.deletePlant(plant)
        assertTrue(presenter.isPlantActionInFlight(plant.id))
        presenter.deletePlant(plant)
        deleteGate.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, deleteCalls)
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
        val photoStorage = FakePhotoStorage()
        val photoCancelledIds = mutableListOf<String>()
        val photoScheduledPlants = mutableListOf<Plant>()
        val photoReminderScheduler = object : PhotoReminderAlarmScheduler {
            override fun schedule(plant: Plant): ScheduleResult {
                photoScheduledPlants.add(plant)
                return ScheduleResult.EXACT
            }
            override fun cancel(plantId: String) {
                photoCancelledIds.add(plantId)
            }
        }
        val presenter = DashboardPresenter(
            view = view,
            scheduler = FakeScheduler(),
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
        assertEquals(1, photoScheduledPlants.size)

        // Deleting the plant cleans up every timeline photo reference and cancels its photo reminder.
        presenter.deletePlant(DatabaseMock.getPlantById("p1")!!)
        advanceUntilIdle()
        assertTrue(DatabaseMock.getPhotosForPlant("p1").isEmpty())
        assertEquals(listOf("p1"), photoCancelledIds)
        assertTrue(photoStorage.deletedRefs.contains(originUri))
        assertTrue(photoStorage.deletedRefs.contains("content://img/day5"))
    }

    @Test
    fun createAndJoinCircle_validateInputsAndEmitCircleEvents() = runTest {
        val now = 10_000_000_000L
        DatabaseMock.registerUser(User("max@example.com", "Plant123!"))

        val view = FakeDashboardView()
        val presenter = DashboardPresenter(view = view, scheduler = FakeScheduler(), scope = this, clock = { now })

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
}
