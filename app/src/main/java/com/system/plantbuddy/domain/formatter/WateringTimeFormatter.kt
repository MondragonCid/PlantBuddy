package com.system.plantbuddy.domain.formatter

import kotlin.math.abs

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
 * Pure-Kotlin time breakdown calculator for watering countdowns, intervals,
 * Soil Check snooze defaults, and Adaptive Rhythm suggestions.
 */
object WateringTimeFormatter {

    const val MINUTES_PER_DAY = 1_440
    const val MILLIS_PER_DAY = 86_400_000L
    const val MIN_ADAPTIVE_DAYS = 1
    const val MAX_ADAPTIVE_DAYS = 60
    const val ADAPTIVE_DIFF_THRESHOLD_DAYS = 2
    const val DEFAULT_CHECK_INTERVAL_DAYS = 4

    private const val MILLIS_PER_SECOND = 1_000L
    private const val CEILING_SUBSECOND_OFFSET_MS = 999L
    private const val SECONDS_PER_MINUTE = 60L
    private const val SECONDS_PER_HOUR = 3_600L
    private const val SECONDS_PER_DAY = 86_400L
    private const val MINUTES_PER_HOUR = 60
    private const val SHORT_RHYTHM_THRESHOLD_MINUTES = 2 * MINUTES_PER_DAY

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

    /**
     * Returns the smart snooze duration (in days) when a user taps "Still Damp":
     * 1 day for thirsty plants checked every <= 2 days, otherwise 2 days.
     */
    fun computeSnoozeDays(intervalMinutes: Int): Int =
        if (intervalMinutes <= SHORT_RHYTHM_THRESHOLD_MINUTES) 1 else 2

    /**
     * Suggests an updated check rhythm (in whole days, clamped 1..60) when the user waters
     * a plant whose actual drying duration differs from its current rhythm by at least 2 days.
     * Returns null for sub-day intervals, missing history, or small natural variance.
     */
    fun suggestAdaptiveRhythmDays(
        currentIntervalMinutes: Int,
        lastWateredTimeMillis: Long?,
        nowMillis: Long,
    ): Int? {
        if (lastWateredTimeMillis == null) return null
        if (currentIntervalMinutes < MINUTES_PER_DAY) return null

        val elapsedMillis = nowMillis - lastWateredTimeMillis
        if (elapsedMillis < (MILLIS_PER_DAY / 2L)) return null

        val actualDays = ((elapsedMillis + (MILLIS_PER_DAY / 2L)) / MILLIS_PER_DAY).toInt()
        val currentDays = approxIntervalDays(currentIntervalMinutes)
        val suggested = actualDays.coerceIn(MIN_ADAPTIVE_DAYS, MAX_ADAPTIVE_DAYS)

        return if (abs(suggested - currentDays) >= ADAPTIVE_DIFF_THRESHOLD_DAYS) {
            suggested
        } else {
            null
        }
    }

    fun approxIntervalDays(intervalMinutes: Int): Int =
        ((intervalMinutes.coerceAtLeast(MINUTES_PER_DAY) + (MINUTES_PER_DAY / 2)) / MINUTES_PER_DAY)
            .coerceAtLeast(1)

    fun intervalToWholeDaysOrNull(intervalMinutes: Int): Int? =
        if ((intervalMinutes >= MINUTES_PER_DAY) && (intervalMinutes % MINUTES_PER_DAY == 0)) {
            intervalMinutes / MINUTES_PER_DAY
        } else {
            null
        }
}
