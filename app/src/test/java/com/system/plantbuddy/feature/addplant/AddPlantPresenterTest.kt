package com.system.plantbuddy.feature.addplant

import com.system.plantbuddy.data.mock.DatabaseMock
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.data.repository.PlantPhotoStorage
import com.system.plantbuddy.domain.formatter.GrowthTimelineFormatter
import com.system.plantbuddy.notification.PhotoReminderAlarmScheduler
import com.system.plantbuddy.notification.ScheduleResult
import com.system.plantbuddy.notification.WateringAlarmScheduler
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

    private class FakePhotoStorage(
        private val uploadedRef: String? = "supabase-storage://plant-photos/user-1/plant.jpg",
        override val isCloudStorage: Boolean = true,
        private val throwOnUpload: Boolean = false,
    ) : PlantPhotoStorage {
        var uploadCount = 0

        override suspend fun uploadPlantPhoto(plantId: String, jpegBytes: ByteArray): String? {
            uploadCount++
            if (throwOnUpload) {
                throw RuntimeException("Storage upload failed")
            }
            return uploadedRef
        }

        override suspend fun downloadPlantPhoto(storageRef: String): ByteArray? = null
        override suspend fun deletePlantPhoto(storageRef: String) = Unit
    }

    @Before
    fun setUp() {
        DatabaseMock.clear()
    }

    @Test
    fun savePlant_rejectsWhitespaceOnlyName() = runTest {
        val view = FakeAddPlantView()
        val presenter = AddPlantPresenter(view, FakeScheduler(), this)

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
        val presenter = AddPlantPresenter(view, FakeScheduler(), this)

        presenter.savePlant("Fern", "0", "0", "")
        advanceUntilIdle()

        assertEquals(0, DatabaseMock.getPlants().size)
        assertEquals("Please enter a valid interval", view.errorMessage)
    }

    @Test
    fun savePlant_rejectsIntervalAbove365DaysWithoutLongOverflow() = runTest {
        val view = FakeAddPlantView()
        val presenter = AddPlantPresenter(view, FakeScheduler(), this)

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
        val scheduler = FakeScheduler(ScheduleResult.INEXACT_FALLBACK)
        val photoStorage = FakePhotoStorage("supabase-storage://plant-photos/uid/monstera.jpg")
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
        val scheduler = FakeScheduler()
        val photoStorage = FakePhotoStorage(isCloudStorage = true)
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
        val scheduler = FakeScheduler()
        val photoStorage = FakePhotoStorage(isCloudStorage = true, throwOnUpload = true)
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
        val scheduler = FakeScheduler()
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
        val wateringScheduler = FakeScheduler()
        val scheduledPhotoPlants = mutableListOf<Plant>()
        val photoReminderScheduler = object : PhotoReminderAlarmScheduler {
            override fun schedule(plant: Plant): ScheduleResult {
                scheduledPhotoPlants.add(plant)
                return ScheduleResult.EXACT
            }
            override fun cancel(plantId: String) = Unit
        }
        val photoStorage = FakePhotoStorage("supabase-storage://plant-photos/uid/p_day1.jpg")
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
        assertEquals(1, scheduledPhotoPlants.size)

        val photos = DatabaseMock.getPhotosForPlant(saved.id)
        assertEquals(1, photos.size)
        assertEquals("supabase-storage://plant-photos/uid/p_day1.jpg", photos.first().imageUri)
        assertEquals("Loves filtered morning light", photos.first().caption)
        assertEquals(now, photos.first().takenAtMillis)
        assertTrue(view.closed)
    }
}
