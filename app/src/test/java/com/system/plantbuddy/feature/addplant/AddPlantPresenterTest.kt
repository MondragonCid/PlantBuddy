package com.system.plantbuddy.feature.addplant

import com.system.plantbuddy.data.mock.DatabaseMock
import com.system.plantbuddy.data.model.SoilPreference
import com.system.plantbuddy.data.repository.NoOpPlantPhotoStorage
import com.system.plantbuddy.data.repository.SessionExpiredException
import com.system.plantbuddy.domain.formatter.GrowthTimelineFormatter
import com.system.plantbuddy.notification.ScheduleResult
import com.system.plantbuddy.testutil.FakePhotoReminderScheduler
import com.system.plantbuddy.testutil.FakePlantPhotoStorage
import com.system.plantbuddy.testutil.FakeWateringScheduler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AddPlantPresenterTest {

    private class FakeAddPlantView : AddPlantContract.View {
        var savingStates = mutableListOf<Boolean>()
        var successMessage: String? = null
        var errorMessage: String? = null
        var closed = false

        override fun setSaving(isSaving: Boolean) {
            savingStates.add(isSaving)
        }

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

    @Before
    fun setUp() {
        DatabaseMock.clear()
    }

    @Test
    fun savePlant_rejectsWhitespaceOnlyName() = runTest {
        val view = FakeAddPlantView()
        val presenter = AddPlantPresenter(view, FakeWateringScheduler(), this)

        presenter.savePlant("   ", "1", "0", "")
        advanceUntilIdle()

        assertEquals(0, DatabaseMock.getPlants().size)
        assertFalse(view.closed)
        assertEquals(
            "Please fill in plant name and at least one interval field",
            view.errorMessage,
        )
    }

    @Test
    fun savePlant_rejectsZeroInterval() = runTest {
        val view = FakeAddPlantView()
        val presenter = AddPlantPresenter(view, FakeWateringScheduler(), this)

        presenter.savePlant("Fern", "0", "0", "")
        advanceUntilIdle()

        assertEquals(0, DatabaseMock.getPlants().size)
        assertEquals("Please enter a valid interval", view.errorMessage)
    }

    @Test
    fun savePlant_rejectsIntervalAbove365DaysWithoutLongOverflow() = runTest {
        val view = FakeAddPlantView()
        val presenter = AddPlantPresenter(view, FakeWateringScheduler(), this)

        presenter.savePlant("Cactus", "9999", "0", "")
        assertEquals(0, DatabaseMock.getPlants().size)
        assertEquals("Interval cannot exceed 365 days", view.errorMessage)

        presenter.savePlant("Cactus", "999999999999999999", "0", "")
        advanceUntilIdle()
        assertEquals(0, DatabaseMock.getPlants().size)
        assertEquals("Interval cannot exceed 365 days", view.errorMessage)
    }

    @Test
    fun savePlant_uploadsPhotoAndSavesOnceEvenWhenInexactFallback() = runTest {
        val now = 1_000_000L
        val view = FakeAddPlantView()
        val scheduler = FakeWateringScheduler(ScheduleResult.INEXACT_FALLBACK)
        val photoStorage = FakePlantPhotoStorage(uploadedRef = "supabase-storage://plant-photos/uid/monstera.jpg")
        val presenter = AddPlantPresenter(
            view = view,
            scheduler = scheduler,
            scope = this,
            photoStorage = photoStorage,
            clock = { now },
        )

        presenter.savePlant(
            name = "  Monstera  ",
            hours = "1",
            minutes = "30",
            imageUri = "content://img/1",
            photoBytesProvider = { byteArrayOf(1, 2, 3) },
        )
        advanceUntilIdle()

        val plants = DatabaseMock.getPlants()
        assertEquals(1, plants.size)
        assertEquals("Monstera", plants.first().name)
        assertEquals("supabase-storage://plant-photos/uid/monstera.jpg", plants.first().imageUri)
        assertEquals(1, photoStorage.uploadCount)
        assertEquals(90, plants.first().intervalMinutes)
        assertEquals(now + 90 * 60_000L, plants.first().nextWateringTimeMillis)
        assertEquals(1, scheduler.scheduledPlants.size)
        assertTrue(view.closed)
        assertEquals("Plant saved! Reminders may be slightly delayed.", view.successMessage)
    }

    @Test
    fun savePlant_cloudStorageAbortsWhenPhotoCompressionReturnsNull() = runTest {
        val view = FakeAddPlantView()
        val scheduler = FakeWateringScheduler()
        val photoStorage = FakePlantPhotoStorage(isCloudStorage = true)
        val presenter = AddPlantPresenter(
            view = view,
            scheduler = scheduler,
            scope = this,
            photoStorage = photoStorage,
        )

        presenter.savePlant(
            name = "Fern",
            hours = "1",
            minutes = "0",
            imageUri = "content://img/bad",
            photoBytesProvider = { null },
        )
        advanceUntilIdle()

        assertEquals(0, DatabaseMock.getPlants().size)
        assertEquals(0, photoStorage.uploadCount)
        assertEquals(0, scheduler.scheduledPlants.size)
        assertFalse(view.closed)
        assertEquals(
            "Unable to process selected photo. Please choose another image.",
            view.errorMessage,
        )
    }

    @Test
    fun savePlant_cloudStorageAbortsWhenUploadFailsWithoutSavingLocalUri() = runTest {
        val view = FakeAddPlantView()
        val scheduler = FakeWateringScheduler()
        val photoStorage = FakePlantPhotoStorage(isCloudStorage = true, throwOnUpload = true)
        val presenter = AddPlantPresenter(
            view = view,
            scheduler = scheduler,
            scope = this,
            photoStorage = photoStorage,
        )

        presenter.savePlant(
            name = "Fern",
            hours = "1",
            minutes = "0",
            imageUri = "content://img/local",
            photoBytesProvider = { byteArrayOf(1, 2, 3) },
        )
        advanceUntilIdle()

        assertEquals(0, DatabaseMock.getPlants().size)
        assertEquals(1, photoStorage.uploadCount)
        assertEquals(0, scheduler.scheduledPlants.size)
        assertFalse(view.closed)
        assertEquals(
            "Could not upload plant photo. Please check your connection and try again.",
            view.errorMessage,
        )
    }

    @Test
    fun savePlant_mockNoOpStoragePreservesLocalContentUri() = runTest {
        val view = FakeAddPlantView()
        val scheduler = FakeWateringScheduler()
        val presenter = AddPlantPresenter(
            view = view,
            scheduler = scheduler,
            scope = this,
        )

        presenter.savePlant(
            name = "Pothos",
            hours = "2",
            minutes = "0",
            imageUri = "content://img/local",
            photoBytesProvider = { null },
        )
        advanceUntilIdle()

        val plants = DatabaseMock.getPlants()
        assertEquals(1, plants.size)
        assertEquals("content://img/local", plants.first().imageUri)
        assertEquals(1, scheduler.scheduledPlants.size)
        assertTrue(view.closed)
    }

    @Test
    fun savePlant_recordsDayOneSnapshotDescriptionAndSchedulesPhotoReminder() = runTest {
        val now = 2_000_000L
        val view = FakeAddPlantView()
        val wateringScheduler = FakeWateringScheduler()
        val photoReminderScheduler = FakePhotoReminderScheduler()
        val photoStorage = FakePlantPhotoStorage(uploadedRef = "supabase-storage://plant-photos/uid/p_day1.jpg")
        val presenter = AddPlantPresenter(
            view = view,
            scheduler = wateringScheduler,
            scope = this,
            photoStorage = photoStorage,
            clock = { now },
            photoReminderScheduler = photoReminderScheduler,
        )

        presenter.savePlant(
            name = "Calathea",
            hours = "48",
            minutes = "0",
            imageUri = "content://img/day1",
            description = "Loves filtered morning light",
            photoIntervalDays = 4,
            photoBytesProvider = { byteArrayOf(1, 2, 3) },
        )
        advanceUntilIdle()

        val saved = DatabaseMock.getPlants().single()
        assertEquals("Loves filtered morning light", saved.description)
        assertEquals(4, saved.photoIntervalDays)
        assertEquals(now + (4L * GrowthTimelineFormatter.MILLIS_PER_DAY), saved.nextPhotoTimeMillis)
        assertEquals(1, photoReminderScheduler.scheduledPlants.size)

        val photos = DatabaseMock.getPhotosForPlant(saved.id)
        assertEquals(1, photos.size)
        assertEquals("supabase-storage://plant-photos/uid/p_day1.jpg", photos.first().imageUri)
        assertEquals("Loves filtered morning light", photos.first().caption)
        assertEquals(now, photos.first().takenAtMillis)
        assertTrue(view.closed)
    }

    @Test
    fun savePlant_noOpStorageSkipsPhotoBytesProvider() = runTest {
        val view = FakeAddPlantView()
        val scheduler = FakeWateringScheduler()
        val presenter = AddPlantPresenter(
            view = view,
            scheduler = scheduler,
            scope = this,
            photoStorage = NoOpPlantPhotoStorage,
        )
        var bytesProviderCalled = false

        presenter.savePlant(
            name = "Snake Plant",
            hours = "6",
            minutes = "0",
            imageUri = "content://img/local-only",
            photoBytesProvider = {
                bytesProviderCalled = true
                byteArrayOf(9, 9)
            },
        )
        advanceUntilIdle()

        assertFalse(bytesProviderCalled)
        assertEquals("content://img/local-only", DatabaseMock.getPlants().single().imageUri)
        assertTrue(view.closed)
    }

    @Test
    fun savePlant_rejectsOverlongDescriptionAndOutOfRangePhotoInterval() = runTest {
        val view = FakeAddPlantView()
        val presenter = AddPlantPresenter(view, FakeWateringScheduler(), this)

        presenter.savePlant(
            name = "Monstera",
            hours = "12",
            minutes = "0",
            imageUri = "",
            description = "a".repeat(GrowthTimelineFormatter.MAX_DESCRIPTION_LENGTH + 1),
            photoIntervalDays = 4,
        )
        assertEquals(
            "Field journal cannot exceed ${GrowthTimelineFormatter.MAX_DESCRIPTION_LENGTH} characters",
            view.errorMessage,
        )
        assertTrue(DatabaseMock.getPlants().isEmpty())

        presenter.savePlant(
            name = "Monstera",
            hours = "12",
            minutes = "0",
            imageUri = "",
            description = "Valid notes",
            photoIntervalDays = GrowthTimelineFormatter.MAX_PHOTO_INTERVAL_DAYS + 1,
        )
        assertEquals("Check-in interval must be between 0 and 365 days", view.errorMessage)
        assertTrue(DatabaseMock.getPlants().isEmpty())
    }

    @Test
    fun savePlant_sessionExpiredDuringUpload_stopsSavingAndShowsMessage() = runTest {
        val view = FakeAddPlantView()
        val photoStorage = FakePlantPhotoStorage(
            isCloudStorage = true,
            uploadException = SessionExpiredException(),
        )
        val presenter = AddPlantPresenter(
            view = view,
            scheduler = FakeWateringScheduler(),
            scope = this,
            photoStorage = photoStorage,
        )

        presenter.savePlant(
            name = "Fern",
            hours = "2",
            minutes = "0",
            imageUri = "content://img/session-expired",
            photoBytesProvider = { byteArrayOf(1, 2, 3) },
        )
        advanceUntilIdle()

        assertEquals(listOf(true, false), view.savingStates)
        assertFalse(view.closed)
        assertTrue(DatabaseMock.getPlants().isEmpty())
        assertEquals("Please log in to sync your plants.", view.errorMessage)
    }

    @Test
    fun savePlant_persistsSelectedSoilPreference() = runTest {
        val view = FakeAddPlantView()
        val presenter = AddPlantPresenter(view, FakeWateringScheduler(), this)

        presenter.savePlant(
            name = "ZZ Plant",
            hours = "336",
            minutes = "0",
            imageUri = "",
            soilPreference = SoilPreference.COMPLETELY_DRY,
        )
        advanceUntilIdle()

        val saved = DatabaseMock.getPlants().single()
        assertEquals(SoilPreference.COMPLETELY_DRY, saved.soilPreference)
        assertEquals(336 * 60, saved.intervalMinutes)
        assertTrue(view.closed)
    }
}
