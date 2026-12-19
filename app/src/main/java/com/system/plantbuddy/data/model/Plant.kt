package com.system.plantbuddy.data.model

data class Plant(
    val id: String,
    val name: String,
    val imageUri: String,
    val nextWateringTimeMillis: Long,
    val intervalMinutes: Int,
    val lastWateredTimeMillis: Long? = null,
    val previousDeadlineMillis: Long? = null,
) {
    fun isWateredAt(nowMillis: Long): Boolean = nowMillis < nextWateringTimeMillis

    fun canUndoWateringAt(nowMillis: Long): Boolean =
        isWateredAt(nowMillis) && (previousDeadlineMillis != null)
}
