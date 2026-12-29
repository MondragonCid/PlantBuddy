package com.system.plantbuddy.domain

import com.system.plantbuddy.data.model.SoilPreference
import com.system.plantbuddy.domain.formatter.CountdownDisplay
import com.system.plantbuddy.domain.formatter.IntervalParts
import com.system.plantbuddy.domain.formatter.WateringTimeFormatter
import com.system.plantbuddy.domain.validator.IntervalValidationError
import com.system.plantbuddy.domain.validator.IntervalValidationResult
import com.system.plantbuddy.domain.validator.NameValidationError
import com.system.plantbuddy.domain.validator.NameValidationResult
import com.system.plantbuddy.domain.validator.PlantIntervalValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlantDomainHelpersTest {

    @Test
    fun isValidPlantId_acceptsUuidsAndSafeIds_rejectsMalformedInputs() {
        assertTrue(PlantIntervalValidator.isValidPlantId("550e8400-e29b-41d4-a716-446655440000"))
        assertTrue(PlantIntervalValidator.isValidPlantId("plant_01-abc"))

        assertFalse(PlantIntervalValidator.isValidPlantId(null))
        assertFalse(PlantIntervalValidator.isValidPlantId(""))
        assertFalse(PlantIntervalValidator.isValidPlantId("   "))
        assertFalse(PlantIntervalValidator.isValidPlantId("a".repeat(PlantIntervalValidator.MAX_PLANT_ID_LENGTH + 1)))
        assertFalse(PlantIntervalValidator.isValidPlantId("../secret"))
        assertFalse(PlantIntervalValidator.isValidPlantId("plant/1"))
        assertFalse(PlantIntervalValidator.isValidPlantId("plant\\1"))
        assertFalse(PlantIntervalValidator.isValidPlantId("plant 1"))
        assertFalse(PlantIntervalValidator.isValidPlantId("plant\n1"))
    }

    @Test
    fun validateName_sanitizesControlCharsAndEnforcesLengthBounds() {
        assertEquals(
            NameValidationResult.Valid("Monstera Deliciosa"),
            PlantIntervalValidator.validateName("  Mon\u0000stera\n Deliciosa  "),
        )

        assertEquals(
            NameValidationResult.Invalid(NameValidationError.EMPTY),
            PlantIntervalValidator.validateName("  \u0007\t "),
        )

        val exactMax = "A".repeat(PlantIntervalValidator.MAX_PLANT_NAME_LENGTH)
        assertEquals(NameValidationResult.Valid(exactMax), PlantIntervalValidator.validateName(exactMax))

        val tooLong = "A".repeat(PlantIntervalValidator.MAX_PLANT_NAME_LENGTH + 1)
        assertEquals(
            NameValidationResult.Invalid(NameValidationError.TOO_LONG),
            PlantIntervalValidator.validateName(tooLong),
        )
    }

    @Test
    fun validateInterval_checksBoundsAndPreventsOverflow() {
        assertEquals(
            IntervalValidationResult.Invalid(IntervalValidationError.EMPTY),
            PlantIntervalValidator.validateInterval("  ", ""),
        )
        assertEquals(
            IntervalValidationResult.Invalid(IntervalValidationError.INVALID_VALUE),
            PlantIntervalValidator.validateInterval("0", "0"),
        )
        assertEquals(
            IntervalValidationResult.Invalid(IntervalValidationError.INVALID_VALUE),
            PlantIntervalValidator.validateInterval("-1", "0"),
        )
        assertEquals(
            IntervalValidationResult.Invalid(IntervalValidationError.INVALID_VALUE),
            PlantIntervalValidator.validateInterval("abc", "5"),
        )
        assertEquals(
            IntervalValidationResult.Invalid(IntervalValidationError.EXCEEDS_MAX),
            PlantIntervalValidator.validateInterval("8761", "0"),
        )
        assertEquals(
            IntervalValidationResult.Invalid(IntervalValidationError.EXCEEDS_MAX),
            PlantIntervalValidator.validateInterval("0", "525601"),
        )
        assertEquals(
            IntervalValidationResult.Invalid(IntervalValidationError.EXCEEDS_MAX),
            PlantIntervalValidator.validateInterval("9999999999999999999999999", "0"),
        )
        assertEquals(
            IntervalValidationResult.Valid(525_600),
            PlantIntervalValidator.validateInterval("8760", "0"),
        )
        assertEquals(
            IntervalValidationResult.Valid(150),
            PlantIntervalValidator.validateInterval("2", "30"),
        )
    }

    @Test
    fun computeCountdown_andSplitIntervalMinutes_returnExpectedBreakdowns() {
        val now = 10_000_000L
        assertEquals(CountdownDisplay.Overdue, WateringTimeFormatter.computeCountdown(now, now))
        assertEquals(CountdownDisplay.Overdue, WateringTimeFormatter.computeCountdown(now - 500L, now))
        assertEquals(
            CountdownDisplay.SecondsOnly(seconds = 1L),
            WateringTimeFormatter.computeCountdown(now + 1L, now),
        )
        assertEquals(
            CountdownDisplay.MinutesSeconds(minutes = 5L, seconds = 10L),
            WateringTimeFormatter.computeCountdown(now + 310_000L, now),
        )
        assertEquals(
            CountdownDisplay.HoursMinutes(hours = 2L, minutes = 15L),
            WateringTimeFormatter.computeCountdown(now + (((2 * 3600) + (15 * 60)) * 1000L), now),
        )
        assertEquals(
            CountdownDisplay.DaysHours(days = 3L, hours = 4L),
            WateringTimeFormatter.computeCountdown(now + (((3 * 86_400) + (4 * 3600)) * 1000L), now),
        )

        assertEquals(IntervalParts(hours = 0, minutes = 0), WateringTimeFormatter.splitIntervalMinutes(-5))
        assertEquals(IntervalParts(hours = 0, minutes = 45), WateringTimeFormatter.splitIntervalMinutes(45))
        assertEquals(IntervalParts(hours = 2, minutes = 0), WateringTimeFormatter.splitIntervalMinutes(120))
        assertEquals(IntervalParts(hours = 2, minutes = 30), WateringTimeFormatter.splitIntervalMinutes(150))
    }

    @Test
    fun soilPreference_fromStorageKey_mapsKnownKeysAndDefaultsSafely() {
        assertEquals(SoilPreference.SLIGHTLY_MOIST, SoilPreference.fromStorageKey("moist"))
        assertEquals(SoilPreference.SLIGHTLY_MOIST, SoilPreference.fromStorageKey("  MOIST "))
        assertEquals(SoilPreference.TOP_TWO_INCHES_DRY, SoilPreference.fromStorageKey("top_dry"))
        assertEquals(SoilPreference.COMPLETELY_DRY, SoilPreference.fromStorageKey("bone_dry"))
        assertEquals(SoilPreference.TOP_TWO_INCHES_DRY, SoilPreference.fromStorageKey(null))
        assertEquals(SoilPreference.TOP_TWO_INCHES_DRY, SoilPreference.fromStorageKey("unknown"))
    }

    @Test
    fun validateIntervalDays_validatesRangeAndConvertsToMinutes() {
        assertEquals(
            IntervalValidationResult.Invalid(IntervalValidationError.EMPTY),
            PlantIntervalValidator.validateIntervalDays("   "),
        )
        assertEquals(
            IntervalValidationResult.Invalid(IntervalValidationError.INVALID_VALUE),
            PlantIntervalValidator.validateIntervalDays("0"),
        )
        assertEquals(
            IntervalValidationResult.Invalid(IntervalValidationError.INVALID_VALUE),
            PlantIntervalValidator.validateIntervalDays("-3"),
        )
        assertEquals(
            IntervalValidationResult.Invalid(IntervalValidationError.INVALID_VALUE),
            PlantIntervalValidator.validateIntervalDays("abc"),
        )
        assertEquals(
            IntervalValidationResult.Invalid(IntervalValidationError.EXCEEDS_MAX),
            PlantIntervalValidator.validateIntervalDays("366"),
        )
        assertEquals(
            IntervalValidationResult.Valid(5 * WateringTimeFormatter.MINUTES_PER_DAY),
            PlantIntervalValidator.validateIntervalDays("5"),
        )
        assertEquals(
            IntervalValidationResult.Valid(365 * WateringTimeFormatter.MINUTES_PER_DAY),
            PlantIntervalValidator.validateIntervalDays("365"),
        )
    }

    @Test
    fun computeSnoozeDays_andSuggestAdaptiveRhythmDays_followSoilFirstRules() {
        val dayMs = WateringTimeFormatter.MILLIS_PER_DAY
        val dayMin = WateringTimeFormatter.MINUTES_PER_DAY
        val now = 50_000_000_000L

        assertEquals(1, WateringTimeFormatter.computeSnoozeDays(1 * dayMin))
        assertEquals(1, WateringTimeFormatter.computeSnoozeDays(2 * dayMin))
        assertEquals(2, WateringTimeFormatter.computeSnoozeDays(3 * dayMin))
        assertEquals(2, WateringTimeFormatter.computeSnoozeDays(14 * dayMin))

        // No history or sub-day schedule -> never suggest
        assertNull(WateringTimeFormatter.suggestAdaptiveRhythmDays(4 * dayMin, null, now))
        assertNull(WateringTimeFormatter.suggestAdaptiveRhythmDays(60, now - (5L * dayMs), now))
        // Accidental double tap (< 12h) -> never suggest
        assertNull(WateringTimeFormatter.suggestAdaptiveRhythmDays(4 * dayMin, now - (2L * 3_600_000L), now))
        // Small natural variance (diff < 2 days) -> stay quiet
        assertNull(WateringTimeFormatter.suggestAdaptiveRhythmDays(4 * dayMin, now - (5L * dayMs), now))
        assertNull(WateringTimeFormatter.suggestAdaptiveRhythmDays(4 * dayMin, now - (3L * dayMs), now))
        // Meaningful shift (>= 2 days slower or faster) -> suggest clamped 1..60
        assertEquals(6, WateringTimeFormatter.suggestAdaptiveRhythmDays(4 * dayMin, now - (6L * dayMs), now))
        assertEquals(2, WateringTimeFormatter.suggestAdaptiveRhythmDays(5 * dayMin, now - (2L * dayMs), now))
        assertEquals(60, WateringTimeFormatter.suggestAdaptiveRhythmDays(7 * dayMin, now - (90L * dayMs), now))
    }
}
