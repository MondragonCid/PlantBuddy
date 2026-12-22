package com.system.plantbuddy.feature.plantdetail

import com.system.plantbuddy.domain.CountdownDisplay
import com.system.plantbuddy.domain.IntervalParts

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
    DELETED,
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
)

/**
 * MVP contract for the Plant Detail & Edit screen.
 * Presenters communicate exclusively via typed enums and immutable UI state.
 */
interface PlantDetailContract {

    interface View {
        fun render(state: PlantDetailUiState)
        fun showNotice(notice: PlantDetailNotice)
        fun showError(error: PlantDetailError)
        fun showDeleteConfirmation(plantName: String)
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
        )
        fun onTick()
        fun onEditClicked()
        fun onCancelEditClicked()
        fun onEditDraftChanged(name: String, hours: String, minutes: String)
        fun onPhotoSelected(localUri: String)
        fun onRemovePhotoClicked()
        fun onSaveEditClicked(
            name: String,
            hours: String,
            minutes: String,
            photoBytesProvider: suspend (String) -> ByteArray?,
        )
        fun onPrimaryWaterActionClicked()
        fun onDeleteClicked()
        fun onConfirmDelete()
    }
}
