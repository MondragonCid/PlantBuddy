package com.system.plantbuddy.addplant

interface AddPlantContract {
    interface View {
        fun showSuccess(message: String)
        fun showError(message: String)
        fun requestExactAlarmPermission()
        fun closeScreen()
    }
    interface Presenter {
        fun savePlant(name: String, hours: String, minutes: String, imageUri: String)
    }
}