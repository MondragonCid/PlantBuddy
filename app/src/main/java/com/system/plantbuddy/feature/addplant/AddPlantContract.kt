package com.system.plantbuddy.feature.addplant

import com.system.plantbuddy.data.model.SoilPreference
import com.system.plantbuddy.domain.formatter.GrowthTimelineFormatter

interface AddPlantContract {
    interface View {
        fun setSaving(isSaving: Boolean)
        fun showSuccess(message: String)
        fun showError(message: String)
        fun closeScreen()
    }

    interface Presenter {
        fun savePlant(
            name: String,
            hours: String,
            minutes: String,
            imageUri: String,
            description: String = "",
            photoIntervalDays: Int = GrowthTimelineFormatter.DEFAULT_PHOTO_INTERVAL_DAYS,
            soilPreference: SoilPreference = SoilPreference.DEFAULT,
            photoBytesProvider: suspend () -> ByteArray? = { null },
        )
    }
}
