package com.system.plantbuddy.domain.validator

import kotlin.random.Random

sealed interface CircleNameValidationResult {
    data class Valid(val sanitizedName: String) : CircleNameValidationResult
    data object Invalid : CircleNameValidationResult
}

/**
 * Pure-Kotlin validator & invite code helper for Shared Garden Circles.
 */
object GardenCircleValidator {

    const val INVITE_CODE_LENGTH = 6
    const val MAX_CIRCLE_NAME_LENGTH = 50
    const val MAX_DISPLAY_NAME_LENGTH = 30
    const val DEFAULT_DISPLAY_NAME = "Gardener"

    // Omits visually ambiguous 0, O, 1, I characters for effortless code sharing.
    const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    private val WHITESPACE_REGEX = Regex("\\s+")

    fun validateCircleName(raw: String): CircleNameValidationResult {
        val sanitized = raw.filterNot { ch -> ch.isISOControl() }
            .replace(WHITESPACE_REGEX, " ")
            .trim()
        if (sanitized.isEmpty() || (sanitized.length > MAX_CIRCLE_NAME_LENGTH)) {
            return CircleNameValidationResult.Invalid
        }
        return CircleNameValidationResult.Valid(sanitized)
    }

    fun sanitizeDisplayName(raw: String, fallback: String = DEFAULT_DISPLAY_NAME): String {
        val sanitized = raw.filterNot { ch -> ch.isISOControl() }
            .replace(WHITESPACE_REGEX, " ")
            .trim()
        return if (sanitized.isEmpty()) {
            fallback.take(MAX_DISPLAY_NAME_LENGTH)
        } else {
            sanitized.take(MAX_DISPLAY_NAME_LENGTH).trimEnd()
        }
    }

    fun normalizeInviteCode(raw: String): String =
        raw.filter { ch -> ch.isLetterOrDigit() }.uppercase()

    fun isValidInviteCode(raw: String): Boolean {
        val normalized = normalizeInviteCode(raw)
        return (normalized.length == INVITE_CODE_LENGTH) &&
            normalized.all { ch -> (ch in 'A'..'Z') || (ch in '0'..'9') }
    }

    fun isValidCircleId(circleId: String?): Boolean =
        PlantIntervalValidator.isValidPlantId(circleId)

    fun generateInviteCode(random: Random = Random.Default): String = buildString(INVITE_CODE_LENGTH) {
        repeat(INVITE_CODE_LENGTH) {
            append(CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)])
        }
    }

    fun deriveDisplayNameFromEmail(email: String?): String {
        val localPart = email?.substringBefore('@')?.trim().orEmpty()
        if (localPart.isEmpty()) return DEFAULT_DISPLAY_NAME
        val words = localPart
            .replace('.', ' ')
            .replace('_', ' ')
            .replace('-', ' ')
            .split(WHITESPACE_REGEX)
            .filter { it.isNotBlank() }
            .map { word ->
                word.lowercase().replaceFirstChar { ch -> ch.titlecase() }
            }
        return sanitizeDisplayName(words.joinToString(" "), DEFAULT_DISPLAY_NAME)
    }
}
