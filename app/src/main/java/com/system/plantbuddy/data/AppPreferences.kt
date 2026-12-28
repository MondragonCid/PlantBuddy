package com.system.plantbuddy.data

import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate

/**
 * Local device preferences for Appearance, Reminder muting, and Haptic feedback.
 */
object AppPreferences {

    enum class ThemeMode(
        val key: String,
        val nightMode: Int,
    ) {
        SYSTEM("system", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM),
        LIGHT("light", AppCompatDelegate.MODE_NIGHT_NO),
        DARK("dark", AppCompatDelegate.MODE_NIGHT_YES),
        ;

        companion object {
            fun fromKey(key: String?): ThemeMode =
                entries.firstOrNull { it.key == key } ?: SYSTEM
        }
    }

    private const val PREFS_NAME = "plantbuddy_app_prefs"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_WATERING_REMINDERS = "watering_reminders_enabled"
    private const val KEY_PHOTO_REMINDERS = "photo_reminders_enabled"
    private const val KEY_HAPTICS_ENABLED = "haptics_enabled"
    private const val KEY_PLANT_GRID_MODE = "plant_grid_mode"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getThemeMode(context: Context): ThemeMode =
        ThemeMode.fromKey(prefs(context).getString(KEY_THEME_MODE, ThemeMode.SYSTEM.key))

    fun setThemeMode(context: Context, mode: ThemeMode) {
        prefs(context).edit().putString(KEY_THEME_MODE, mode.key).apply()
        AppCompatDelegate.setDefaultNightMode(mode.nightMode)
    }

    fun applySavedTheme(context: Context) {
        AppCompatDelegate.setDefaultNightMode(getThemeMode(context).nightMode)
    }

    fun isWateringRemindersEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_WATERING_REMINDERS, true)

    fun setWateringRemindersEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_WATERING_REMINDERS, enabled).apply()
    }

    fun isPhotoRemindersEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_PHOTO_REMINDERS, true)

    fun setPhotoRemindersEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_PHOTO_REMINDERS, enabled).apply()
    }

    fun isHapticsEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_HAPTICS_ENABLED, true)

    fun setHapticsEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_HAPTICS_ENABLED, enabled).apply()
    }

    fun isPlantGridMode(context: Context): Boolean =
        prefs(context).getBoolean(KEY_PLANT_GRID_MODE, true)

    fun setPlantGridMode(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_PLANT_GRID_MODE, enabled).apply()
    }
}
