package com.system.plantbuddy.domain.validator

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

sealed interface ChatMessageValidationResult {
    data class Valid(val sanitizedBody: String) : ChatMessageValidationResult
    data object Empty : ChatMessageValidationResult
    data object TooLong : ChatMessageValidationResult
}

object CircleChatValidator {

    const val MAX_MESSAGE_LENGTH = 500
    const val MAX_PLANT_NAME_LENGTH = 60
    const val DEFAULT_TAGGED_PLANT_BODY = "Shared a plant update"

    private val WHITESPACE_REGEX = Regex("\\s+")
    private val timeOnlyFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("h:mm a", Locale.US)
    private val monthDayTimeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.US)
    private val fullDateFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

    fun validateMessage(
        rawBody: String,
        hasTaggedPlant: Boolean = false,
    ): ChatMessageValidationResult {
        val normalized = rawBody
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .trim()
        if (normalized.isEmpty()) {
            return if (hasTaggedPlant) {
                ChatMessageValidationResult.Valid(DEFAULT_TAGGED_PLANT_BODY)
            } else {
                ChatMessageValidationResult.Empty
            }
        }
        if (normalized.length > MAX_MESSAGE_LENGTH) {
            return ChatMessageValidationResult.TooLong
        }
        return ChatMessageValidationResult.Valid(normalized)
    }

    fun sanitizePlantName(rawName: String?): String =
        rawName.orEmpty().trim().replace(WHITESPACE_REGEX, " ").take(MAX_PLANT_NAME_LENGTH)

    fun extractSenderInitial(displayName: String): String {
        val firstAlphaNum = displayName.trim().firstOrNull { it.isLetterOrDigit() }
        return firstAlphaNum?.uppercaseChar()?.toString() ?: "G"
    }

    fun formatTimestamp(
        createdAtMillis: Long,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        if (createdAtMillis <= 0L) return ""
        val messageZdt = Instant.ofEpochMilli(createdAtMillis).atZone(zoneId)
        val nowZdt = Instant.ofEpochMilli(nowMillis.coerceAtLeast(createdAtMillis)).atZone(zoneId)
        val messageDate = messageZdt.toLocalDate()
        val nowDate = nowZdt.toLocalDate()
        return when {
            messageDate == nowDate -> messageZdt.format(timeOnlyFormatter)
            messageDate.year == nowDate.year -> messageZdt.format(monthDayTimeFormatter)
            else -> messageZdt.format(fullDateFormatter)
        }
    }
}
