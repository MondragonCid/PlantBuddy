package com.system.plantbuddy.feature.addplant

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
            photoBytesProvider: suspend () -> ByteArray? = { null },
        )
    }
}
