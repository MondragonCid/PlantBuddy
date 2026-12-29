package com.system.plantbuddy.ui

import androidx.annotation.StringRes
import com.system.plantbuddy.R
import com.system.plantbuddy.data.model.SoilPreference

/**
 * Maps [SoilPreference] domain values to localized titles, compact labels, and botanical soil cues.
 */
object SoilPreferenceUi {

    @StringRes
    fun titleRes(preference: SoilPreference): Int = when (preference) {
        SoilPreference.SLIGHTLY_MOIST -> R.string.soil_pref_moist_title
        SoilPreference.TOP_TWO_INCHES_DRY -> R.string.soil_pref_top_dry_title
        SoilPreference.COMPLETELY_DRY -> R.string.soil_pref_bone_dry_title
    }

    @StringRes
    fun shortLabelRes(preference: SoilPreference): Int = when (preference) {
        SoilPreference.SLIGHTLY_MOIST -> R.string.soil_pref_moist_short
        SoilPreference.TOP_TWO_INCHES_DRY -> R.string.soil_pref_top_dry_short
        SoilPreference.COMPLETELY_DRY -> R.string.soil_pref_bone_dry_short
    }

    @StringRes
    fun cueRes(preference: SoilPreference): Int = when (preference) {
        SoilPreference.SLIGHTLY_MOIST -> R.string.soil_pref_moist_cue
        SoilPreference.TOP_TWO_INCHES_DRY -> R.string.soil_pref_top_dry_cue
        SoilPreference.COMPLETELY_DRY -> R.string.soil_pref_bone_dry_cue
    }
}
