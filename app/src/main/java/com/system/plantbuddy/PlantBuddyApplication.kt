package com.system.plantbuddy

import android.app.Application
import com.system.plantbuddy.data.AppPreferences

class PlantBuddyApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AppPreferences.applySavedTheme(this)
    }
}
