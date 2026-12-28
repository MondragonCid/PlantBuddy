package com.system.plantbuddy.domain.formatter

import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.data.model.PlantPhoto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GrowthTimelineFormatterTest {

    private val dayMs = GrowthTimelineFormatter.MILLIS_PER_DAY
    private val baseNow = 1_700_000_000_000L

    @Test
    fun buildAnnotatedTimeline_computesDayMilestonesNewestFirstAndFlagsOriginLatest() {
        val plant = Plant(
            id = "p1",
            name = "Monstera",
            imageUri = "supabase-storage://plant-photos/u1/p1_c.jpg",
            nextWateringTimeMillis = baseNow + dayMs,
            intervalMinutes = 60,
        )
        val stored = listOf(
            PlantPhoto("c", "p1", "uri-c", "Day 9 leaf", baseNow + (8L * dayMs)),
            PlantPhoto("a", "p1", "uri-a", "Day 1 arrival", baseNow),
            PlantPhoto("b", "p1", "uri-b", "Day 5 sprout", baseNow + (4L * dayMs)),
        )

        val annotated = GrowthTimelineFormatter.buildAnnotatedTimeline(plant, stored, baseNow)

        assertEquals(listOf("c", "b", "a"), annotated.map { it.photo.id })
        assertEquals(listOf(9L, 5L, 1L), annotated.map { it.dayNumber })
        assertTrue(annotated.first().isLatest)
        assertFalse(annotated.first().isOrigin)
        assertTrue(annotated.last().isOrigin)
        assertFalse(annotated.last().isLatest)
    }

    @Test
    fun buildAnnotatedTimeline_synthesizesOriginWhenStoredPhotosEmptyButPlantHasPhoto() {
        val plant = Plant(
            id = "p1",
            name = "Aloe",
            imageUri = "content://img/origin",
            nextWateringTimeMillis = baseNow + dayMs,
            intervalMinutes = 60,
            lastWateredTimeMillis = baseNow - (2L * dayMs),
        )

        val annotated = GrowthTimelineFormatter.buildAnnotatedTimeline(plant, emptyList(), baseNow)

        assertEquals(1, annotated.size)
        assertTrue(GrowthTimelineFormatter.isSyntheticOriginId(annotated.first().photo.id))
        assertEquals(1L, annotated.first().dayNumber)
        assertTrue(annotated.first().isOrigin)
        assertTrue(annotated.first().isLatest)
        assertEquals("content://img/origin", annotated.first().photo.imageUri)
    }

    @Test
    fun computePhotoCheckInStatus_coversDisabledNeedsFirstDueAndUpcoming() {
        val disabled = Plant("p1", "Fern", "", 0L, 60, photoIntervalDays = 0)
        assertEquals(
            PhotoCheckInStatus.Disabled,
            GrowthTimelineFormatter.computePhotoCheckInStatus(disabled, hasTimelinePhotos = false, nowMillis = baseNow),
        )

        val needsFirst = Plant("p2", "Fern", "", 0L, 60, photoIntervalDays = 4)
        assertEquals(
            PhotoCheckInStatus.NeedsFirstPhoto,
            GrowthTimelineFormatter.computePhotoCheckInStatus(needsFirst, hasTimelinePhotos = false, nowMillis = baseNow),
        )

        val dueNow = Plant("p3", "Fern", "uri", 0L, 60, photoIntervalDays = 4, nextPhotoTimeMillis = baseNow)
        assertEquals(
            PhotoCheckInStatus.DueNow,
            GrowthTimelineFormatter.computePhotoCheckInStatus(dueNow, hasTimelinePhotos = true, nowMillis = baseNow),
        )

        val upcoming = Plant(
            id = "p4",
            name = "Fern",
            imageUri = "uri",
            nextWateringTimeMillis = 0L,
            intervalMinutes = 60,
            photoIntervalDays = 4,
            nextPhotoTimeMillis = baseNow + (2L * dayMs) + (5L * GrowthTimelineFormatter.MILLIS_PER_HOUR),
        )
        assertEquals(
            PhotoCheckInStatus.Upcoming(days = 2L, hours = 5L),
            GrowthTimelineFormatter.computePhotoCheckInStatus(upcoming, hasTimelinePhotos = true, nowMillis = baseNow),
        )
    }

    @Test
    fun buildTimelineSummary_picksOriginLatestDayCountAndFeaturedNote() {
        val plant = Plant(
            id = "p1",
            name = "Pothos",
            imageUri = "uri-2",
            nextWateringTimeMillis = baseNow + dayMs,
            intervalMinutes = 60,
            description = "East window shelf\nWater gently",
            photoIntervalDays = 4,
            nextPhotoTimeMillis = baseNow - 1_000L,
        )
        val stored = listOf(
            PlantPhoto("a", "p1", "uri-1", "First cutting", baseNow - (10L * dayMs)),
            PlantPhoto("b", "p1", "uri-2", "", baseNow - (6L * dayMs)),
        )

        val summary = GrowthTimelineFormatter.buildTimelineSummary(plant, stored, baseNow)

        assertNotNull(summary.originPhoto)
        assertNotNull(summary.latestPhoto)
        assertEquals("uri-1", summary.originPhoto?.photo?.imageUri)
        assertEquals("uri-2", summary.latestPhoto?.photo?.imageUri)
        assertEquals(2, summary.totalSnapshots)
        assertEquals(11L, summary.currentDayNumber)
        assertEquals(PhotoCheckInStatus.DueNow, summary.checkInStatus)
        assertEquals("East window shelf", summary.featuredNote)
    }

    @Test
    fun validatePhotoIntervalDays_andSanitizeFreeformText_enforceBounds() {
        assertEquals(
            PhotoIntervalValidationResult.Valid(4),
            GrowthTimelineFormatter.validatePhotoIntervalDays("  ", blankDefaultsToDefault = true),
        )
        assertEquals(
            PhotoIntervalValidationResult.Invalid,
            GrowthTimelineFormatter.validatePhotoIntervalDays("", blankDefaultsToDefault = false),
        )
        assertEquals(
            PhotoIntervalValidationResult.Valid(0),
            GrowthTimelineFormatter.validatePhotoIntervalDays("0"),
        )
        assertEquals(
            PhotoIntervalValidationResult.Valid(365),
            GrowthTimelineFormatter.validatePhotoIntervalDays("365"),
        )
        assertEquals(
            PhotoIntervalValidationResult.Invalid,
            GrowthTimelineFormatter.validatePhotoIntervalDays("366"),
        )
        assertEquals(
            PhotoIntervalValidationResult.Invalid,
            GrowthTimelineFormatter.validatePhotoIntervalDays("4d"),
        )

        val sanitized = GrowthTimelineFormatter.sanitizeFreeformText("  Line 1\u0000\n\n\n\nLine 2  ", 100)
        assertEquals("Line 1\n\nLine 2", sanitized)
        assertTrue(GrowthTimelineFormatter.isCaptionWithinLimit("a".repeat(GrowthTimelineFormatter.MAX_CAPTION_LENGTH)))
        assertFalse(GrowthTimelineFormatter.isCaptionWithinLimit("a".repeat(GrowthTimelineFormatter.MAX_CAPTION_LENGTH + 1)))
        assertTrue(GrowthTimelineFormatter.isDescriptionWithinLimit("a".repeat(GrowthTimelineFormatter.MAX_DESCRIPTION_LENGTH)))
        assertFalse(GrowthTimelineFormatter.isDescriptionWithinLimit("a".repeat(GrowthTimelineFormatter.MAX_DESCRIPTION_LENGTH + 1)))
        assertEquals(0, GrowthTimelineFormatter.countWords("   \n\t  "))
        assertEquals(5, GrowthTimelineFormatter.countWords("Dec 28 — First new leaf!"))
    }
}
