package com.system.plantbuddy.model

data class Plant(
    val id: String,
    val name: String,
    val imageUri: String,
    var nextWateringTimeMillis: Long,
    val intervalMinutes: Int,
    var lastWateredTimeMillis: Long? = null,
    var previousDeadlineMillis: Long? = null
) {
    /**
     * Derived property: Is the plant currently in a 'watered' state (deadline in future)?
     * This is the single source of truth for the plant's state.
     */
    val isWatered: Boolean
        get() = System.currentTimeMillis() < nextWateringTimeMillis

    /**
     * Derived property: Does the plant need water (deadline passed)?
     */
    val needsWater: Boolean
        get() = !isWatered
}