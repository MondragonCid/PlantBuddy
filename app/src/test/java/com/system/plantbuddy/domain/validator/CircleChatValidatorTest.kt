package com.system.plantbuddy.domain.validator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class CircleChatValidatorTest {

    @Test
    fun validateMessage_trimsWhitespaceAndRejectsBlankWithoutTag() {
        assertEquals(
            ChatMessageValidationResult.Empty,
            CircleChatValidator.validateMessage("   \n\t  ", hasTaggedPlant = false),
        )

        val valid = CircleChatValidator.validateMessage("  Hello Sunday Growers! \r\n ", hasTaggedPlant = false)
        assertTrue(valid is ChatMessageValidationResult.Valid)
        assertEquals("Hello Sunday Growers!", (valid as ChatMessageValidationResult.Valid).sanitizedBody)
    }

    @Test
    fun validateMessage_allowsBlankBodyWhenSharedPlantIsTagged() {
        val result = CircleChatValidator.validateMessage("   ", hasTaggedPlant = true)
        assertTrue(result is ChatMessageValidationResult.Valid)
        assertEquals(
            CircleChatValidator.DEFAULT_TAGGED_PLANT_BODY,
            (result as ChatMessageValidationResult.Valid).sanitizedBody,
        )
    }

    @Test
    fun validateMessage_enforcesMax500Characters() {
        val atLimit = "a".repeat(CircleChatValidator.MAX_MESSAGE_LENGTH)
        val overLimit = "a".repeat(CircleChatValidator.MAX_MESSAGE_LENGTH + 1)

        assertTrue(CircleChatValidator.validateMessage(atLimit) is ChatMessageValidationResult.Valid)
        assertEquals(
            ChatMessageValidationResult.TooLong,
            CircleChatValidator.validateMessage(overLimit),
        )
    }

    @Test
    fun extractSenderInitial_handlesLettersPunctuationAndEmptyNames() {
        assertEquals("M", CircleChatValidator.extractSenderInitial("  maya "))
        assertEquals("7", CircleChatValidator.extractSenderInitial("7leaf"))
        assertEquals("G", CircleChatValidator.extractSenderInitial("   "))
    }

    @Test
    fun formatTimestamp_formatsSameDaySameYearAndOlderYear() {
        val zone = ZoneId.of("UTC")
        val nowMillis = LocalDateTime.of(2026, 12, 22, 14, 30)
            .atZone(zone).toInstant().toEpochMilli()
        val sameDayMorning = LocalDateTime.of(2026, 12, 22, 9, 18)
            .atZone(zone).toInstant().toEpochMilli()
        val earlierSameYear = LocalDateTime.of(2026, 12, 20, 19, 5)
            .atZone(zone).toInstant().toEpochMilli()
        val previousYear = LocalDateTime.of(2025, 8, 14, 11, 0)
            .atZone(zone).toInstant().toEpochMilli()

        assertEquals("9:18 AM", CircleChatValidator.formatTimestamp(sameDayMorning, nowMillis, zone))
        assertEquals("Dec 20, 7:05 PM", CircleChatValidator.formatTimestamp(earlierSameYear, nowMillis, zone))
        assertEquals("Aug 14, 2025", CircleChatValidator.formatTimestamp(previousYear, nowMillis, zone))
    }

    @Test
    fun sanitizePlantName_collapsesWhitespaceAndCapsAtMaxLength() {
        assertEquals("", CircleChatValidator.sanitizePlantName(null))
        assertEquals("Monstera Deliciosa", CircleChatValidator.sanitizePlantName("  Monstera\t  Deliciosa  "))
        assertEquals(
            "a".repeat(CircleChatValidator.MAX_PLANT_NAME_LENGTH),
            CircleChatValidator.sanitizePlantName("a".repeat(CircleChatValidator.MAX_PLANT_NAME_LENGTH + 15)),
        )
    }

    @Test
    fun formatTimestamp_handlesNonPositiveAndFutureClockSkew() {
        val zone = ZoneId.of("UTC")
        assertEquals("", CircleChatValidator.formatTimestamp(0L, 1_000L, zone))
        assertEquals("", CircleChatValidator.formatTimestamp(-500L, 1_000L, zone))

        val futureMsg = LocalDateTime.of(2026, 12, 22, 16, 45)
            .atZone(zone).toInstant().toEpochMilli()
        val slightlyBehindNow = futureMsg - 60_000L
        assertEquals("4:45 PM", CircleChatValidator.formatTimestamp(futureMsg, slightlyBehindNow, zone))
    }
}
