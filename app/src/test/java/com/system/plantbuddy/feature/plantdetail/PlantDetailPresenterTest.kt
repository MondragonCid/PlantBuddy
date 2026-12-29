package com.system.plantbuddy.feature.plantdetail

import com.system.plantbuddy.data.mock.DatabaseMock
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.data.model.PlantPhoto
import com.system.plantbuddy.data.model.SoilPreference
import com.system.plantbuddy.data.repository.PlantPhotoStorage
import com.system.plantbuddy.data.repository.SessionExpiredException
import com.system.plantbuddy.domain.formatter.GrowthTimelineFormatter
import com.system.plantbuddy.domain.formatter.WateringTimeFormatter
import com.system.plantbuddy.domain.validator.PlantIntervalValidator
import com.system.plantbuddy.notification.ScheduleResult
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
class PlantDetailPresenterTest {

    private class FakeDetailView : PlantDetailContract.View {
        var lastState: PlantDetailUiState? = null
        val notices = mutableListOf<PlantDetailNotice>()
        val errors = mutableListOf<PlantDetailError>()
        var deleteDialogPlantName: String? = null
        var deleteSnapshotConfirmation: Pair<String, Long>? = null
        var lastSnoozedNotice: Pair<String, Int>? = null
        var lastAdaptiveSuggestion: Triple<String, Int, Int>? = null
        var navigatedToLogin = false
        var closed = false

        override fun render(state: PlantDetailUiState) {
            lastState = state
        }

        override fun showNotice(notice: PlantDetailNotice) {
            notices.add(notice)
        }

        override fun showError(error: PlantDetailError) {
            errors.add(error)
        }

        override fun showDeleteConfirmation(plantName: String) {
            deleteDialogPlantName = plantName
        }

        override fun showDeleteSnapshotConfirmation(photoId: String, dayNumber: Long) {
            deleteSnapshotConfirmation = photoId to dayNumber
        }

        override fun showSoilCheckSnoozedNotice(plantName: String, snoozeDays: Int) {
            lastSnoozedNotice = plantName to snoozeDays
        }

        override fun showAdaptiveRhythmSuggestion(
            plantName: String,
            currentDays: Int,
            suggestedDays: Int,
        ) {
            lastAdaptiveSuggestion = Triple(plantName, currentDays, suggestedDays)
        }

        override fun navigateToLogin() {
            navigatedToLogin = true
        }

        override fun closeScreen() {
            closed = true
        }
    }

    @Before
    fun setUp() {
        DatabaseMock.clear()
    }

    @Test
    fun loadPlant_validIdRendersView_invalidOrMissingIdFailsClosed() = runTest {
        val plant = Plant("p1", "Monstera", "supabase-storage://plant-photos/user-1/p1.jpg", 20_000_000L, 120)
        DatabaseMock.addPlant(plant)

        val validView = FakeDetailView()
        val presenter = PlantDetailPresenter(validView, FakeWateringScheduler(), this, clock = { 10_000_000L })
        presenter.loadPlant("p1")
        advanceUntilIdle()

        assertEquals(PlantDetailMode.VIEW, validView.lastState?.mode)
        assertEquals("Monstera", validView.lastState?.plantName)
        assertFalse(validView.closed)

        val malformedView = FakeDetailView()
        PlantDetailPresenter(malformedView, FakeWateringScheduler(), this).loadPlant("../bad")
        assertEquals(listOf(PlantDetailError.PLANT_NOT_FOUND), malformedView.errors)
        assertTrue(malformedView.closed)

        val missingView = FakeDetailView()
        PlantDetailPresenter(missingView, FakeWateringScheduler(), this).loadPlant("missing-id")
        advanceUntilIdle()
        assertEquals(listOf(PlantDetailError.PLANT_NOT_FOUND), missingView.errors)
        assertTrue(missingView.closed)
    }

    @Test
    fun editAndCancel_restoresViewStateWithoutSaving() = runTest {
        val plant = Plant("p1", "Fern", "", 20_000_000L, 90)
        DatabaseMock.addPlant(plant)

        val view = FakeDetailView()
        val presenter = PlantDetailPresenter(view, FakeWateringScheduler(), this, clock = { 10_000_000L })
        presenter.loadPlant("p1")
        advanceUntilIdle()

        presenter.onEditClicked()
        assertEquals(PlantDetailMode.EDIT, view.lastState?.mode)
        assertEquals("1", view.lastState?.editHoursInput)
        assertEquals("30", view.lastState?.editMinutesInput)

        presenter.onCancelEditClicked()
        assertEquals(PlantDetailMode.VIEW, view.lastState?.mode)
        assertEquals("Fern", view.lastState?.plantName)
    }

    @Test
    fun saveEdit_intervalUnchangedKeepsDeadline_andNameChangeReschedules() = runTest {
        val now = 10_000_000L
        val originalDeadline = now + 500_000L
        val plant = Plant("p1", "Fern", "", originalDeadline, 60, lastWateredTimeMillis = now - 3_100_000L)
        DatabaseMock.addPlant(plant)

        val view = FakeDetailView()
        val scheduler = FakeWateringScheduler()
        val presenter = PlantDetailPresenter(view, scheduler, this, clock = { now })
        presenter.loadPlant("p1")
        advanceUntilIdle()

        presenter.onEditClicked()
        presenter.onSaveEditClicked("  Boston Fern  ", "1", "0") { null }
        advanceUntilIdle()

        val saved = DatabaseMock.getPlantById("p1")!!
        assertEquals("Boston Fern", saved.name)
        assertEquals(originalDeadline, saved.nextWateringTimeMillis)
        assertEquals(listOf("Boston Fern"), scheduler.scheduledPlants.map { it.name })
        assertEquals(listOf(PlantDetailNotice.SAVED), view.notices)
        assertEquals(PlantDetailMode.VIEW, view.lastState?.mode)
    }

    @Test
    fun saveEdit_intervalChangedRecalculatesFromLastWateredOrNow() = runTest {
        val now = 10_000_000L
        val lastWatered = now - 7_200_000L
        val plantWithHistory = Plant("p1", "Fern", "", now + 600_000L, 180, lastWateredTimeMillis = lastWatered)
        val plantWithoutHistory = Plant("p2", "Aloe", "", now + 600_000L, 180, lastWateredTimeMillis = null)
        DatabaseMock.addPlant(plantWithHistory)
        DatabaseMock.addPlant(plantWithoutHistory)

        val scheduler1 = FakeWateringScheduler()
        val presenter1 = PlantDetailPresenter(FakeDetailView(), scheduler1, this, clock = { now })
        presenter1.loadPlant("p1")
        advanceUntilIdle()
        presenter1.onEditClicked()
        presenter1.onSaveEditClicked("Fern", "1", "0") { null }
        advanceUntilIdle()

        val updated1 = DatabaseMock.getPlantById("p1")!!
        val expectedPastDeadline = lastWatered + (60L * PlantIntervalValidator.MILLIS_PER_MINUTE)
        assertEquals(expectedPastDeadline, updated1.nextWateringTimeMillis)
        assertEquals(listOf("p1"), scheduler1.cancelledIds)

        val scheduler2 = FakeWateringScheduler(ScheduleResult.INEXACT_FALLBACK)
        val view2 = FakeDetailView()
        val presenter2 = PlantDetailPresenter(view2, scheduler2, this, clock = { now })
        presenter2.loadPlant("p2")
        advanceUntilIdle()
        presenter2.onEditClicked()
        presenter2.onSaveEditClicked("Aloe", "2", "0") { null }
        advanceUntilIdle()

        val updated2 = DatabaseMock.getPlantById("p2")!!
        val expectedFutureDeadline = now + (120L * PlantIntervalValidator.MILLIS_PER_MINUTE)
        assertEquals(expectedFutureDeadline, updated2.nextWateringTimeMillis)
        assertEquals(1, scheduler2.scheduledPlants.size)
        assertEquals(listOf(PlantDetailNotice.SAVED_INEXACT_REMINDER), view2.notices)
    }

    @Test
    fun saveEdit_photoReplaceUploadsAndEvictsCache_withoutDeletingSameUpsertPath() = runTest {
        val photoRef = "supabase-storage://plant-photos/user-1/p1.jpg"
        DatabaseMock.addPlant(Plant("p1", "Fern", photoRef, 20_000_000L, 60))

        val evictedUris = mutableListOf<String>()
        val photoStorage = FakePlantPhotoStorage(isCloudStorage = true, uploadedRef = photoRef)
        val presenter = PlantDetailPresenter(
            view = FakeDetailView(),
            scheduler = FakeWateringScheduler(),
            scope = this,
            photoStorage = photoStorage,
            photoCacheEvictor = { uri -> evictedUris.add(uri) },
            clock = { 10_000_000L },
        )

        presenter.loadPlant("p1")
        advanceUntilIdle()
        presenter.onEditClicked()
        presenter.onPhotoSelected("content://img/new")
        presenter.onSaveEditClicked("Fern", "1", "0") { byteArrayOf(1, 2, 3) }
        advanceUntilIdle()

        assertEquals(1, photoStorage.uploadCount)
        assertTrue(photoStorage.deletedRefs.isEmpty())
        assertTrue(evictedUris.contains(photoRef))
        assertTrue(evictedUris.contains("content://img/new"))
        assertEquals(photoRef, DatabaseMock.getPlantById("p1")?.imageUri)
    }

    @Test
    fun saveEdit_photoRemovalDeletesCloudObjectEvictsCacheAndClearsUri() = runTest {
        val photoRef = "supabase-storage://plant-photos/user-1/p1.jpg"
        DatabaseMock.addPlant(Plant("p1", "Fern", photoRef, 20_000_000L, 60))

        val evictedUris = mutableListOf<String>()
        val photoStorage = FakePlantPhotoStorage(isCloudStorage = true)
        val presenter = PlantDetailPresenter(
            view = FakeDetailView(),
            scheduler = FakeWateringScheduler(),
            scope = this,
            photoStorage = photoStorage,
            photoCacheEvictor = { uri -> evictedUris.add(uri) },
            clock = { 10_000_000L },
        )

        presenter.loadPlant("p1")
        advanceUntilIdle()
        presenter.onEditClicked()
        presenter.onRemovePhotoClicked()
        presenter.onSaveEditClicked("Fern", "1", "0") { null }
        advanceUntilIdle()

        assertEquals(listOf(photoRef), photoStorage.deletedRefs)
        assertEquals(listOf(photoRef), evictedUris)
        assertEquals("", DatabaseMock.getPlantById("p1")?.imageUri)
    }

    @Test
    fun saveEdit_validatesNameIntervalAndPhotoSizeAndUploadFailures() = runTest {
        DatabaseMock.addPlant(Plant("p1", "Fern", "", 20_000_000L, 60))
        val view = FakeDetailView()
        val photoStorage = FakePlantPhotoStorage(isCloudStorage = true, throwOnUpload = true)
        val presenter = PlantDetailPresenter(
            view = view,
            scheduler = FakeWateringScheduler(),
            scope = this,
            photoStorage = photoStorage,
            clock = { 10_000_000L },
        )

        presenter.loadPlant("p1")
        advanceUntilIdle()
        presenter.onEditClicked()

        presenter.onSaveEditClicked(" \u0000 ", "1", "0") { null }
        presenter.onSaveEditClicked("A".repeat(81), "1", "0") { null }
        presenter.onSaveEditClicked("Fern", "0", "0") { null }
        presenter.onSaveEditClicked("Fern", "99999999999999999999", "0") { null }

        presenter.onPhotoSelected("content://img/bad")
        presenter.onSaveEditClicked("Fern", "1", "0") { null }
        advanceUntilIdle()

        presenter.onSaveEditClicked("Fern", "1", "0") {
            ByteArray(PlantPhotoStorage.MAX_PHOTO_UPLOAD_BYTES + 1)
        }
        advanceUntilIdle()

        presenter.onSaveEditClicked("Fern", "1", "0") { byteArrayOf(1, 2, 3) }
        advanceUntilIdle()

        assertEquals(
            listOf(
                PlantDetailError.NAME_EMPTY,
                PlantDetailError.NAME_TOO_LONG,
                PlantDetailError.INTERVAL_INVALID,
                PlantDetailError.INTERVAL_EXCEEDS_MAX,
                PlantDetailError.PHOTO_PROCESS_FAILED,
                PlantDetailError.PHOTO_TOO_LARGE,
                PlantDetailError.PHOTO_UPLOAD_FAILED,
            ),
            view.errors,
        )
        assertEquals(PlantDetailMode.EDIT, view.lastState?.mode)
    }

    @Test
    fun waterAndUndoWatering_updateDeadlinesAndAlarms() = runTest {
        val now = 10_000_000L
        val oldDeadline = now - 5_000L
        DatabaseMock.addPlant(Plant("p1", "Aloe", "", oldDeadline, 60))

        val view = FakeDetailView()
        val scheduler = FakeWateringScheduler()
        val presenter = PlantDetailPresenter(view, scheduler, this, clock = { now })
        presenter.loadPlant("p1")
        advanceUntilIdle()

        assertEquals(PrimaryWaterAction.WATER_NOW, view.lastState?.primaryAction)
        presenter.onPrimaryWaterActionClicked()
        advanceUntilIdle()

        val watered = DatabaseMock.getPlantById("p1")!!
        assertEquals(now, watered.lastWateredTimeMillis)
        assertEquals(oldDeadline, watered.previousDeadlineMillis)
        assertEquals(now + (60L * PlantIntervalValidator.MILLIS_PER_MINUTE), watered.nextWateringTimeMillis)
        assertEquals(1, scheduler.scheduledPlants.size)
        assertEquals(PrimaryWaterAction.UNDO_WATERING, view.lastState?.primaryAction)

        presenter.onPrimaryWaterActionClicked()
        advanceUntilIdle()

        val undone = DatabaseMock.getPlantById("p1")!!
        assertEquals(oldDeadline, undone.nextWateringTimeMillis)
        assertNull(undone.previousDeadlineMillis)
        assertEquals(listOf("p1"), scheduler.cancelledIds)
        assertEquals(listOf(PlantDetailNotice.WATERED, PlantDetailNotice.WATERING_UNDONE), view.notices)
    }

    @Test
    fun deletePlant_confirmsDeletesRepoBeforeAlarmAndPhoto_andKeepsAlarmOnFailure() = runTest {
        val photoRef = "supabase-storage://plant-photos/user-1/p1.jpg"
        val plant = Plant("p1", "Aloe", photoRef, 20_000_000L, 60)
        var shouldFailDelete = true
        val failingRepo = FakePlantRepository(
            initialPlants = listOf(plant),
            onDeletePlant = {
                if (shouldFailDelete) throw RuntimeException("DB error")
            },
        )
        val view = FakeDetailView()
        val scheduler = FakeWateringScheduler()
        val photoStorage = FakePlantPhotoStorage()
        val evictedUris = mutableListOf<String>()
        val presenter = PlantDetailPresenter(
            view = view,
            scheduler = scheduler,
            scope = this,
            plantRepository = failingRepo,
            photoStorage = photoStorage,
            photoCacheEvictor = { uri -> evictedUris.add(uri) },
        )

        presenter.loadPlant("p1")
        advanceUntilIdle()
        presenter.onDeleteClicked()
        assertEquals("Aloe", view.deleteDialogPlantName)

        presenter.onConfirmDelete()
        advanceUntilIdle()
        assertTrue(scheduler.cancelledIds.isEmpty())
        assertTrue(photoStorage.deletedRefs.isEmpty())
        assertFalse(view.closed)
        assertEquals(listOf(PlantDetailError.DELETE_FAILED), view.errors)

        shouldFailDelete = false
        presenter.onConfirmDelete()
        advanceUntilIdle()
        assertEquals(listOf("p1"), scheduler.cancelledIds)
        assertEquals(listOf(photoRef), photoStorage.deletedRefs)
        assertEquals(listOf(photoRef), evictedUris)
        assertEquals(listOf(PlantDetailNotice.DELETED), view.notices)
        assertTrue(view.closed)
    }

    @Test
    fun inFlightGuard_blocksDuplicateSaveWaterAndDeleteMutations() = runTest {
        val plant = Plant("p1", "Basil", "", 5_000_000L, 60)
        val updateGate = CompletableDeferred<Unit>()
        val deleteGate = CompletableDeferred<Unit>()
        val repo = FakePlantRepository(
            initialPlants = listOf(plant),
            onUpdatePlant = { updateGate.await() },
            onDeletePlant = { deleteGate.await() },
        )
        val presenter = PlantDetailPresenter(
            view = FakeDetailView(),
            scheduler = FakeWateringScheduler(),
            scope = this,
            plantRepository = repo,
            clock = { 10_000_000L },
        )

        presenter.loadPlant("p1")
        advanceUntilIdle()

        presenter.onEditClicked()
        presenter.onSaveEditClicked("Basil 2", "1", "0") { null }
        presenter.onSaveEditClicked("Basil 3", "2", "0") { null }
        presenter.onConfirmDelete()
        updateGate.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, repo.updateCalls)
        assertEquals(0, repo.deleteCalls)

        presenter.onConfirmDelete()
        presenter.onConfirmDelete()
        presenter.onPrimaryWaterActionClicked()
        deleteGate.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, repo.deleteCalls)
        assertEquals(1, repo.updateCalls)
    }

    @Test
    fun sessionExpired_cancelsAllAlarmsAndNavigatesToLogin() = runTest {
        val expiredRepo = FakePlantRepository(
            onGetPlants = { throw SessionExpiredException() },
            onGetPlantById = { _, _ -> throw SessionExpiredException() },
        )
        val view = FakeDetailView()
        val scheduler = FakeWateringScheduler()
        val photoReminderScheduler = FakePhotoReminderScheduler()
        val presenter = PlantDetailPresenter(
            view = view,
            scheduler = scheduler,
            scope = this,
            plantRepository = expiredRepo,
            photoReminderScheduler = photoReminderScheduler,
        )

        presenter.loadPlant("p1")
        advanceUntilIdle()

        assertEquals(1, scheduler.cancelAllCount)
        assertEquals(1, photoReminderScheduler.cancelAllCount)
        assertTrue(view.navigatedToLogin)
    }

    @Test
    fun growthJournal_logsCheckInWithoutDeletingOrigin_updatesRhythmAndNotes_andDeletesSnapshot() = runTest {
        val now = 20_000_000_000L
        val originUri = "supabase-storage://plant-photos/user-1/p1_origin.jpg"
        val checkInUri = "supabase-storage://plant-photos/user-1/p1_snap2.jpg"
        DatabaseMock.addPlant(
            Plant(
                id = "p1",
                name = "Monstera",
                imageUri = originUri,
                nextWateringTimeMillis = now + 60_000L,
                intervalMinutes = 60,
                description = "Initial note",
                photoIntervalDays = 4,
                nextPhotoTimeMillis = now - 1_000L,
            ),
        )
        DatabaseMock.addPlantPhoto(
            PlantPhoto("origin1", "p1", originUri, "Day 1", now - (4L * GrowthTimelineFormatter.MILLIS_PER_DAY)),
        )

        val view = FakeDetailView()
        val photoStorage = FakePlantPhotoStorage(isCloudStorage = true, uploadedRef = checkInUri)
        val photoReminderScheduler = FakePhotoReminderScheduler()
        val presenter = PlantDetailPresenter(
            view = view,
            scheduler = FakeWateringScheduler(),
            scope = this,
            photoStorage = photoStorage,
            clock = { now },
            photoReminderScheduler = photoReminderScheduler,
        )

        presenter.loadPlant("p1")
        advanceUntilIdle()

        presenter.onLogCheckInPhoto(
            localUri = "content://img/snap2",
            caption = "Huge new leaf!",
            photoBytesProvider = { byteArrayOf(1, 2, 3) },
        )
        advanceUntilIdle()

        // Origin photo MUST remain untouched in cloud storage for the Growth Timeline.
        assertTrue(photoStorage.deletedRefs.isEmpty())
        assertEquals(checkInUri, DatabaseMock.getPlantById("p1")?.imageUri)
        assertEquals(2, view.lastState?.timelineEntries?.size)
        assertEquals(1, photoReminderScheduler.scheduledPlants.size)

        presenter.onQuickSaveDescription("Moved closer to the north window")
        advanceUntilIdle()
        assertEquals("Moved closer to the north window", DatabaseMock.getPlantById("p1")?.description)

        presenter.onPhotoIntervalPresetSelected(7)
        advanceUntilIdle()
        assertEquals(7, DatabaseMock.getPlantById("p1")?.photoIntervalDays)
        assertEquals(now + (7L * GrowthTimelineFormatter.MILLIS_PER_DAY), DatabaseMock.getPlantById("p1")?.nextPhotoTimeMillis)

        // Delete the newest snapshot -> plant thumbnail reverts to origin photo.
        val newestId = view.lastState!!.timelineEntries.first().photo.id
        presenter.onConfirmDeleteSnapshot(newestId)
        advanceUntilIdle()
        assertEquals(listOf(checkInUri), photoStorage.deletedRefs)
        assertEquals(originUri, DatabaseMock.getPlantById("p1")?.imageUri)
        assertEquals(1, view.lastState?.timelineEntries?.size)
    }

    @Test
    fun readOnlyMode_displaysFriendsPlantAndTimelineWhileBlockingAllMutations() = runTest {
        val now = 20_000_000_000L
        val originUri = "supabase-storage://plant-photos/alex/fp1_1.jpg"
        DatabaseMock.addPlant(
            Plant(
                id = "fp1",
                name = "Fiddle Leaf Fig",
                imageUri = originUri,
                nextWateringTimeMillis = now - 5_000L,
                intervalMinutes = 120,
                description = "Alex's window rescue",
                photoIntervalDays = 4,
            ),
        )
        DatabaseMock.addPlantPhoto(
            PlantPhoto("snap1", "fp1", originUri, "First day", now - 4L * GrowthTimelineFormatter.MILLIS_PER_DAY),
        )

        val view = FakeDetailView()
        val scheduler = FakeWateringScheduler()
        val presenter = PlantDetailPresenter(
            view = view,
            scheduler = scheduler,
            scope = this,
            clock = { now },
            isReadOnly = true,
            ownerDisplayName = "Alex",
        )

        presenter.loadPlant("fp1")
        advanceUntilIdle()

        assertTrue(view.lastState!!.isReadOnly)
        assertEquals("Alex", view.lastState?.ownerDisplayName)
        assertEquals("Alex's window rescue", view.lastState?.description)
        assertEquals(1, view.lastState?.timelineEntries?.size)

        // Attempt every mutation — all must be silently rejected.
        presenter.onEditClicked()
        presenter.onPrimaryWaterActionClicked()
        presenter.onQuickSaveDescription("Modified!")
        presenter.onPhotoIntervalPresetSelected(14)
        var checkInResult: Boolean? = null
        presenter.onLogCheckInPhoto("content://x", "Sneaky", { null }) { checkInResult = it }
        presenter.onDeleteClicked()
        presenter.onConfirmDelete()
        presenter.onConfirmDeleteSnapshot("snap1")
        advanceUntilIdle()

        assertEquals(PlantDetailMode.VIEW, view.lastState?.mode)
        assertEquals(false, checkInResult)
        assertNull(view.deleteDialogPlantName)
        assertFalse(view.closed)
        assertTrue(scheduler.scheduledPlants.isEmpty())
        assertEquals("Alex's window rescue", DatabaseMock.getPlantById("fp1")?.description)
        assertEquals(4, DatabaseMock.getPlantById("fp1")?.photoIntervalDays)
        assertEquals(1, DatabaseMock.getPhotosForPlant("fp1").size)
    }

    @Test
    fun onEditDraftChanged_preservesNonEmptyDescriptionAndPhotoIntervalWhenDefaultsPassed() = runTest {
        val now = 10_000_000L
        DatabaseMock.addPlant(
            Plant(
                id = "p1",
                name = "Fern",
                imageUri = "",
                nextWateringTimeMillis = now + 60_000L,
                intervalMinutes = 60,
                description = "Keep this note",
                photoIntervalDays = 7,
            ),
        )
        val view = FakeDetailView()
        val presenter = PlantDetailPresenter(view, FakeWateringScheduler(), this, clock = { now })
        presenter.loadPlant("p1")
        advanceUntilIdle()

        presenter.onEditClicked()
        presenter.onEditDraftChanged(name = "Fern 2", hours = "2", minutes = "0")
        presenter.onTick()

        assertEquals("Keep this note", view.lastState?.editDescriptionInput)
        assertEquals("7", view.lastState?.editPhotoIntervalDaysInput)

        presenter.onSaveEditClicked(name = "Fern 2", hours = "2", minutes = "0") { null }
        advanceUntilIdle()
        val saved = DatabaseMock.getPlantById("p1")!!
        assertEquals("Keep this note", saved.description)
        assertEquals(7, saved.photoIntervalDays)
    }

    @Test
    fun deleteSyntheticOriginSnapshot_confirmsAndClearsPlantImageUri() = runTest {
        val now = 20_000_000_000L
        val originUri = "supabase-storage://plant-photos/user-1/origin.jpg"
        DatabaseMock.addPlant(
            Plant(
                id = "p1",
                name = "Pothos",
                imageUri = originUri,
                nextWateringTimeMillis = now + 60_000L,
                intervalMinutes = 60,
            ),
        )
        val view = FakeDetailView()
        val photoStorage = FakePlantPhotoStorage(isCloudStorage = true)
        val presenter = PlantDetailPresenter(
            view = view,
            scheduler = FakeWateringScheduler(),
            scope = this,
            photoStorage = photoStorage,
            clock = { now },
        )

        presenter.loadPlant("p1")
        advanceUntilIdle()

        val syntheticId = "${GrowthTimelineFormatter.SYNTHETIC_ORIGIN_PREFIX}p1"
        presenter.onDeleteSnapshotClicked(syntheticId)
        assertEquals(syntheticId to 1L, view.deleteSnapshotConfirmation)

        presenter.onConfirmDeleteSnapshot(syntheticId)
        advanceUntilIdle()

        assertEquals("", DatabaseMock.getPlantById("p1")?.imageUri)
        assertEquals(listOf(originUri), photoStorage.deletedRefs)
        assertTrue(view.notices.contains(PlantDetailNotice.SNAPSHOT_DELETED))
    }

    @Test
    fun soilFirstCare_snoozeAdaptiveRhythmAndSoilPreferenceEdit_respectReadOnlyMode() = runTest {
        val now = 30_000_000_000L
        val originalLastWatered = now - (7L * WateringTimeFormatter.MILLIS_PER_DAY)
        val plant = Plant(
            id = "p-soil",
            name = "Snake Plant",
            imageUri = "",
            nextWateringTimeMillis = now - 1_000L,
            intervalMinutes = 4 * WateringTimeFormatter.MINUTES_PER_DAY,
            lastWateredTimeMillis = originalLastWatered,
            soilPreference = SoilPreference.TOP_TWO_INCHES_DRY,
        )
        DatabaseMock.addPlant(plant)

        // Read-only guest cannot snooze or adapt rhythm.
        val guestView = FakeDetailView()
        val guestScheduler = FakeWateringScheduler()
        val guestPresenter = PlantDetailPresenter(
            view = guestView,
            scheduler = guestScheduler,
            scope = this,
            clock = { now },
            isReadOnly = true,
            ownerDisplayName = "Alex",
        )
        guestPresenter.loadPlant("p-soil")
        advanceUntilIdle()
        guestPresenter.onSnoozeSoilCheckClicked()
        guestPresenter.onApplySuggestedRhythm(10)
        advanceUntilIdle()
        assertNull(guestView.lastSnoozedNotice)
        assertTrue(guestScheduler.scheduledPlants.isEmpty())
        assertEquals(4 * WateringTimeFormatter.MINUTES_PER_DAY, DatabaseMock.getPlantById("p-soil")?.intervalMinutes)

        // Owner snoozes: next deadline advances +2d, lastWateredTimeMillis stays untouched.
        val ownerView = FakeDetailView()
        val ownerScheduler = FakeWateringScheduler()
        val ownerPresenter = PlantDetailPresenter(
            view = ownerView,
            scheduler = ownerScheduler,
            scope = this,
            clock = { now },
        )
        ownerPresenter.loadPlant("p-soil")
        advanceUntilIdle()

        ownerPresenter.onSnoozeSoilCheckClicked()
        advanceUntilIdle()
        val snoozed = DatabaseMock.getPlantById("p-soil")!!
        assertEquals(originalLastWatered, snoozed.lastWateredTimeMillis)
        assertEquals(now + (2L * WateringTimeFormatter.MILLIS_PER_DAY), snoozed.nextWateringTimeMillis)
        assertEquals("Snake Plant" to 2, ownerView.lastSnoozedNotice)
        assertTrue(ownerView.notices.contains(PlantDetailNotice.SOIL_CHECK_SNOOZED))

        // Undo snooze -> plant is due again -> water after 7 days -> adaptive rhythm suggests 7d.
        ownerPresenter.onPrimaryWaterActionClicked()
        advanceUntilIdle()
        ownerPresenter.onPrimaryWaterActionClicked()
        advanceUntilIdle()
        assertEquals(Triple("Snake Plant", 4, 7), ownerView.lastAdaptiveSuggestion)

        ownerPresenter.onApplySuggestedRhythm(7)
        advanceUntilIdle()
        val adapted = DatabaseMock.getPlantById("p-soil")!!
        assertEquals(7 * WateringTimeFormatter.MINUTES_PER_DAY, adapted.intervalMinutes)
        assertTrue(ownerView.notices.contains(PlantDetailNotice.WATERING_RHYTHM_UPDATED))

        // Edit mode persists updated SoilPreference.
        ownerPresenter.onEditClicked()
        ownerPresenter.onEditSoilPreferenceSelected(SoilPreference.COMPLETELY_DRY)
        ownerPresenter.onSaveEditClicked("Snake Plant", "168", "0") { null }
        advanceUntilIdle()
        assertEquals(SoilPreference.COMPLETELY_DRY, DatabaseMock.getPlantById("p-soil")?.soilPreference)
        assertEquals(SoilPreference.COMPLETELY_DRY, ownerView.lastState?.soilPreference)
    }
}
