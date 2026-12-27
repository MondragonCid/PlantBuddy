package com.system.plantbuddy.domain.formatter

sealed interface CountdownDisplay {
    data object Overdue : CountdownDisplay
    data class DaysHours(val days: Long, val hours: Long) : CountdownDisplay
    data class HoursMinutes(val hours: Long, val minutes: Long) : CountdownDisplay
    data class MinutesSeconds(val minutes: Long, val seconds: Long) : CountdownDisplay
    data class SecondsOnly(val seconds: Long) : CountdownDisplay
}

data class IntervalParts(
    val hours: Int,
    val minutes: Int,
)

/**
 * Pure-Kotlin time breakdown calculator for watering countdowns and intervals.
 */
object WateringTimeFormatter {

    private const val MILLIS_PER_SECOND = 1_000L
    private const val CEILING_SUBSECOND_OFFSET_MS = 999L
    private const val SECONDS_PER_MINUTE = 60L
    private const val SECONDS_PER_HOUR = 3_600L
    private const val SECONDS_PER_DAY = 86_400L
    private const val MINUTES_PER_HOUR = 60

    fun computeCountdown(nextWateringTimeMillis: Long, nowMillis: Long): CountdownDisplay {
        val remainingMillis = nextWateringTimeMillis - nowMillis
        if (remainingMillis <= 0L) {
            return CountdownDisplay.Overdue
        }

        val totalSeconds = (remainingMillis + CEILING_SUBSECOND_OFFSET_MS) / MILLIS_PER_SECOND
        val days = totalSeconds / SECONDS_PER_DAY
        val remainingAfterDays = totalSeconds % SECONDS_PER_DAY
        val hours = remainingAfterDays / SECONDS_PER_HOUR
        val remainingAfterHours = remainingAfterDays % SECONDS_PER_HOUR
        val minutes = remainingAfterHours / SECONDS_PER_MINUTE
        val seconds = remainingAfterHours % SECONDS_PER_MINUTE

        return when {
            days > 0L -> CountdownDisplay.DaysHours(days = days, hours = hours)
            hours > 0L -> CountdownDisplay.HoursMinutes(hours = hours, minutes = minutes)
            minutes > 0L -> CountdownDisplay.MinutesSeconds(minutes = minutes, seconds = seconds)
            else -> CountdownDisplay.SecondsOnly(seconds = seconds)
        }
    }

    fun splitIntervalMinutes(intervalMinutes: Int): IntervalParts {
        val safeMinutes = intervalMinutes.coerceAtLeast(0)
        return IntervalParts(
            hours = safeMinutes / MINUTES_PER_HOUR,
            minutes = safeMinutes % MINUTES_PER_HOUR,
        )
    }
}
