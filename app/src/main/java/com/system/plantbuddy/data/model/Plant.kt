package com.system.plantbuddy.data.model

import com.system.plantbuddy.domain.formatter.GrowthTimelineFormatter

data class Plant(
    val id: String,
    val name: String,
    val imageUri: String,
    val nextWateringTimeMillis: Long,
    val intervalMinutes: Int,
    val lastWateredTimeMillis: Long? = null,
    val previousDeadlineMillis: Long? = null,
    val description: String = "",
    val photoIntervalDays: Int = GrowthTimelineFormatter.DEFAULT_PHOTO_INTERVAL_DAYS,
    val nextPhotoTimeMillis: Long = 0L,
) {
    fun isWateredAt(nowMillis: Long): Boolean = nowMillis < nextWateringTimeMillis

    fun canUndoWateringAt(nowMillis: Long): Boolean =
        isWateredAt(nowMillis) && (previousDeadlineMillis != null)

    fun isPhotoReminderScheduledAt(nowMillis: Long): Boolean =
        (photoIntervalDays > 0) && (nextPhotoTimeMillis > nowMillis)
}
