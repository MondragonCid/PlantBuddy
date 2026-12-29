package com.system.plantbuddy.data.model

/**
 * Botanical soil dryness target for a plant.
 * Guides the user on what to check for when their Soil Check reminder arrives.
 */
enum class SoilPreference(val storageKey: String) {
    SLIGHTLY_MOIST("moist"),
    TOP_TWO_INCHES_DRY("top_dry"),
    COMPLETELY_DRY("bone_dry");

    companion object {
        val DEFAULT: SoilPreference = TOP_TWO_INCHES_DRY
        const val DEFAULT_KEY: String = "top_dry"

        fun fromStorageKey(raw: String?): SoilPreference = when (raw?.trim()?.lowercase()) {
            SLIGHTLY_MOIST.storageKey -> SLIGHTLY_MOIST
            COMPLETELY_DRY.storageKey -> COMPLETELY_DRY
            else -> TOP_TWO_INCHES_DRY
        }
    }
}
