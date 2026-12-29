package com.system.plantbuddy.feature.plantdetail

import com.system.plantbuddy.data.model.SoilPreference
import com.system.plantbuddy.domain.formatter.AnnotatedPlantPhoto
import com.system.plantbuddy.domain.formatter.CountdownDisplay
import com.system.plantbuddy.domain.formatter.GrowthTimelineFormatter
import com.system.plantbuddy.domain.formatter.IntervalParts
import com.system.plantbuddy.domain.formatter.PhotoCheckInStatus

enum class PlantDetailMode {
    VIEW,
    EDIT,
}

enum class PrimaryWaterAction {
    WATER_NOW,
    UNDO_WATERING,
    WAITING_LOCKED,
}

enum class DraftPhotoMode {
    UNCHANGED,
    REPLACED,
    REMOVED,
}

enum class PlantDetailNotice {
    SAVED,
    SAVED_INEXACT_REMINDER,
    WATERED,
    WATERING_UNDONE,
    SOIL_CHECK_SNOOZED,
    WATERING_RHYTHM_UPDATED,
    DELETED,
    CHECK_IN_SAVED,
    DESCRIPTION_SAVED,
    RHYTHM_UPDATED,
    SNAPSHOT_DELETED,
}

enum class PlantDetailError {
    PLANT_NOT_FOUND,
    NAME_EMPTY,
    NAME_TOO_LONG,
    INTERVAL_EMPTY,
    INTERVAL_INVALID,
    INTERVAL_EXCEEDS_MAX,
    PHOTO_PROCESS_FAILED,
    PHOTO_TOO_LARGE,
    PHOTO_UPLOAD_FAILED,
    LOAD_FAILED,
    SAVE_FAILED,
    WATER_FAILED,
    UNDO_FAILED,
    DELETE_FAILED,
    DESCRIPTION_TOO_LONG,
    PHOTO_INTERVAL_INVALID,
    CAPTION_TOO_LONG,
    SNAPSHOT_DELETE_FAILED,
}

/**
 * Immutable snapshot driving declarative rendering of [PlantDetailActivity].
 */
data class PlantDetailUiState(
    val isLoading: Boolean = true,
    val isMutating: Boolean = false,
    val mode: PlantDetailMode = PlantDetailMode.VIEW,
    val plantName: String = "",
    val imageUri: String = "",
    val countdown: CountdownDisplay = CountdownDisplay.Overdue,
    val isWatered: Boolean = false,
    val intervalParts: IntervalParts = IntervalParts(hours = 0, minutes = 0),
    val lastWateredTimeMillis: Long? = null,
    val primaryAction: PrimaryWaterAction = PrimaryWaterAction.WATER_NOW,
    val editNameInput: String = "",
    val editHoursInput: String = "",
    val editMinutesInput: String = "",
    val draftPhotoMode: DraftPhotoMode = DraftPhotoMode.UNCHANGED,
    val draftReplacedUri: String = "",
    val editPreviewImageUri: String = "",
    val canRemovePhotoInEdit: Boolean = false,
    val description: String = "",
    val photoIntervalDays: Int = GrowthTimelineFormatter.DEFAULT_PHOTO_INTERVAL_DAYS,
    val photoCheckInStatus: PhotoCheckInStatus = PhotoCheckInStatus.Disabled,
    val timelineEntries: List<AnnotatedPlantPhoto> = emptyList(),
    val currentDayNumber: Long = 1L,
    val editDescriptionInput: String = "",
    val editPhotoIntervalDaysInput: String = GrowthTimelineFormatter.DEFAULT_PHOTO_INTERVAL_DAYS.toString(),
    val isReadOnly: Boolean = false,
    val ownerDisplayName: String = "",
    val soilPreference: SoilPreference = SoilPreference.DEFAULT,
    val editSoilPreference: SoilPreference = SoilPreference.DEFAULT,
    val snoozeDays: Int = 2,
)

/**
 * MVP contract for the Plant Detail, Field Notes & Growth Timeline screen.
 */
interface PlantDetailContract {

    interface View {
        fun render(state: PlantDetailUiState)
        fun showNotice(notice: PlantDetailNotice)
        fun showError(error: PlantDetailError)
        fun showDeleteConfirmation(plantName: String)
        fun showDeleteSnapshotConfirmation(photoId: String, dayNumber: Long) = Unit
        fun showSoilCheckSnoozedNotice(plantName: String, snoozeDays: Int) = Unit
        fun showAdaptiveRhythmSuggestion(
            plantName: String,
            currentDays: Int,
            suggestedDays: Int,
        ) = Unit
        fun navigateToLogin()
        fun closeScreen()
    }

    interface Presenter {
        fun loadPlant(plantId: String)
        fun restoreEditDraft(
            name: String,
            hours: String,
            minutes: String,
            photoMode: DraftPhotoMode,
            replacedUri: String,
            description: String = "",
            photoIntervalDays: String = GrowthTimelineFormatter.DEFAULT_PHOTO_INTERVAL_DAYS.toString(),
            soilPreference: SoilPreference = SoilPreference.DEFAULT,
        )
        fun onTick()
        fun onEditClicked()
        fun onCancelEditClicked()
        fun onEditDraftChanged(
            name: String,
            hours: String,
            minutes: String,
            description: String = "",
            photoIntervalDays: String = "",
            soilPreference: SoilPreference? = null,
        )
        fun onEditSoilPreferenceSelected(soilPreference: SoilPreference) = Unit
        fun onPhotoSelected(localUri: String)
        fun onRemovePhotoClicked()
        fun onSaveEditClicked(
            name: String,
            hours: String,
            minutes: String,
            description: String? = null,
            photoIntervalDays: String? = null,
            soilPreference: SoilPreference? = null,
            photoBytesProvider: suspend (String) -> ByteArray?,
        )
        fun onPrimaryWaterActionClicked()
        fun onSnoozeSoilCheckClicked() = Unit
        fun onApplySuggestedRhythm(newDays: Int) = Unit
        fun onDeleteClicked()
        fun onConfirmDelete()
        fun onPhotoIntervalPresetSelected(days: Int) = Unit
        fun onQuickSaveDescription(rawDescription: String) = Unit
        fun onLogCheckInPhoto(
            localUri: String,
            caption: String,
            photoBytesProvider: suspend (String) -> ByteArray?,
            onFinished: (Boolean) -> Unit = {},
        ) = Unit
        fun onDeleteSnapshotClicked(photoId: String) = Unit
        fun onConfirmDeleteSnapshot(photoId: String) = Unit
    }
}
