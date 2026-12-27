package com.system.plantbuddy.domain.validator

enum class NameValidationError {
    EMPTY,
    TOO_LONG,
}

sealed interface NameValidationResult {
    data class Valid(val sanitizedName: String) : NameValidationResult
    data class Invalid(val error: NameValidationError) : NameValidationResult
}

enum class IntervalValidationError {
    EMPTY,
    INVALID_VALUE,
    EXCEEDS_MAX,
}

sealed interface IntervalValidationResult {
    data class Valid(val totalMinutes: Int) : IntervalValidationResult
    data class Invalid(val error: IntervalValidationError) : IntervalValidationResult
}

/**
 * Pure-Kotlin sanitizer and validator for plant identifiers, names, and watering intervals.
 */
object PlantIntervalValidator {

    const val MAX_PLANT_ID_LENGTH = 64
    const val MAX_PLANT_NAME_LENGTH = 80
    const val MINUTES_PER_HOUR = 60L
    const val HOURS_PER_DAY = 24L
    const val MAX_INTERVAL_DAYS = 365L
    const val MAX_INTERVAL_HOURS = MAX_INTERVAL_DAYS * HOURS_PER_DAY
    const val MAX_INTERVAL_MINUTES = MAX_INTERVAL_HOURS * MINUTES_PER_HOUR
    const val MILLIS_PER_MINUTE = 60_000L

    fun isValidPlantId(plantId: String?): Boolean =
        !plantId.isNullOrBlank() &&
            (plantId.length <= MAX_PLANT_ID_LENGTH) &&
            plantId.all { ch -> ch.isLetterOrDigit() || (ch == '-') || (ch == '_') }

    fun sanitizeName(rawName: String): String =
        rawName.filterNot { ch -> ch.isISOControl() }.trim()

    fun validateName(rawName: String): NameValidationResult {
        val sanitized = sanitizeName(rawName)
        if (sanitized.isEmpty()) {
            return NameValidationResult.Invalid(NameValidationError.EMPTY)
        }
        if (sanitized.length > MAX_PLANT_NAME_LENGTH) {
            return NameValidationResult.Invalid(NameValidationError.TOO_LONG)
        }
        return NameValidationResult.Valid(sanitized)
    }

    fun validateInterval(rawHours: String, rawMinutes: String): IntervalValidationResult {
        val trimmedHours = rawHours.trim()
        val trimmedMinutes = rawMinutes.trim()

        if (trimmedHours.isEmpty() && trimmedMinutes.isEmpty()) {
            return IntervalValidationResult.Invalid(IntervalValidationError.EMPTY)
        }

        val hours = parseNonNegativeField(trimmedHours)
            ?: return IntervalValidationResult.Invalid(classifyParseFailure(trimmedHours))
        val minutes = parseNonNegativeField(trimmedMinutes)
            ?: return IntervalValidationResult.Invalid(classifyParseFailure(trimmedMinutes))

        if ((hours == 0L) && (minutes == 0L)) {
            return IntervalValidationResult.Invalid(IntervalValidationError.INVALID_VALUE)
        }

        if ((hours > MAX_INTERVAL_HOURS) || (minutes > MAX_INTERVAL_MINUTES)) {
            return IntervalValidationResult.Invalid(IntervalValidationError.EXCEEDS_MAX)
        }

        val totalMinutes = (hours * MINUTES_PER_HOUR) + minutes
        if (totalMinutes > MAX_INTERVAL_MINUTES) {
            return IntervalValidationResult.Invalid(IntervalValidationError.EXCEEDS_MAX)
        }

        return IntervalValidationResult.Valid(totalMinutes.toInt())
    }

    private fun parseNonNegativeField(trimmedField: String): Long? {
        if (trimmedField.isEmpty()) return 0L
        if (!trimmedField.all { ch -> ch.isDigit() }) return null
        return trimmedField.toLongOrNull()
    }

    private fun classifyParseFailure(trimmedField: String): IntervalValidationError =
        if (trimmedField.isNotEmpty() && trimmedField.all { ch -> ch.isDigit() }) {
            IntervalValidationError.EXCEEDS_MAX
        } else {
            IntervalValidationError.INVALID_VALUE
        }
}
