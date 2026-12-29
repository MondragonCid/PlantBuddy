package com.system.plantbuddy.data.supabase.dto

import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.data.model.PlantPhoto
import com.system.plantbuddy.data.model.SoilPreference
import com.system.plantbuddy.data.supabase.repository.SupabasePlantRepository
import com.system.plantbuddy.domain.formatter.GrowthTimelineFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SupabaseDtoMappingTest {

    @Test
    fun plantDto_roundTripsDomainAndDetectsExplicitJournalFields() {
        val plant = Plant(
            id = "p-1",
            name = "Monstera",
            imageUri = "supabase-storage://plant-photos/u1/p1.jpg",
            nextWateringTimeMillis = 123_456L,
            intervalMinutes = 90,
            lastWateredTimeMillis = 100_000L,
            previousDeadlineMillis = 90_000L,
            description = "Bright indirect light",
            photoIntervalDays = 7,
            nextPhotoTimeMillis = 500_000L,
            soilPreference = SoilPreference.SLIGHTLY_MOIST,
        )
        val dto = PlantDto.fromDomain(plant, userId = "u1")

        assertEquals("u1", dto.userId)
        assertEquals("moist", dto.soilPreference)
        assertTrue(dto.hasExplicitSoilPreference())
        assertEquals(plant, dto.toDomain())
        assertTrue(dto.hasExplicitJournalFields())

        val defaultDto = PlantDto(
            id = "p-2",
            userId = "u1",
            name = "Aloe",
            nextWateringTimeMillis = 100L,
            intervalMinutes = 60,
            photoIntervalDays = GrowthTimelineFormatter.DEFAULT_PHOTO_INTERVAL_DAYS,
        )
        assertFalse(defaultDto.hasExplicitJournalFields())
        assertFalse(defaultDto.hasExplicitSoilPreference())
        assertEquals(SoilPreference.TOP_TWO_INCHES_DRY, defaultDto.toDomain().soilPreference)
        assertTrue(defaultDto.copy(description = "Has note").hasExplicitJournalFields())
        assertTrue(defaultDto.copy(nextPhotoTimeMillis = 1L).hasExplicitJournalFields())
        assertTrue(defaultDto.copy(photoIntervalDays = 14).hasExplicitJournalFields())

        val preSoil = PreSoilPlantDto.fromDomain(plant, userId = "u1")
        assertEquals("Bright indirect light", preSoil.description)
        assertEquals(7, preSoil.photoIntervalDays)
        assertEquals(500_000L, preSoil.nextPhotoTimeMillis)
    }

    @Test
    fun legacyPlantDto_preservesCoreFieldsFromDomain() {
        val plant = Plant(
            id = "p-legacy",
            name = "Fern",
            imageUri = "uri",
            nextWateringTimeMillis = 200L,
            intervalMinutes = 45,
            lastWateredTimeMillis = 150L,
            previousDeadlineMillis = 100L,
            description = "Ignored in legacy",
        )
        val legacy = LegacyPlantDto.fromDomain(plant, userId = "u1")

        assertEquals("p-legacy", legacy.id)
        assertEquals("u1", legacy.userId)
        assertEquals("Fern", legacy.name)
        assertEquals("uri", legacy.imageUri)
        assertEquals(200L, legacy.nextWateringTimeMillis)
        assertEquals(45, legacy.intervalMinutes)
        assertEquals(150L, legacy.lastWateredTimeMillis)
        assertEquals(100L, legacy.previousDeadlineMillis)
    }

    @Test
    fun plantPhotoDto_roundTripsDomain() {
        val photo = PlantPhoto(
            id = "ph-1",
            plantId = "p-1",
            imageUri = "supabase-storage://plant-photos/u1/ph1.jpg",
            caption = "New leaf",
            takenAtMillis = 999_000L,
        )
        val dto = PlantPhotoDto.fromDomain(photo, userId = "u1")

        assertEquals("u1", dto.userId)
        assertEquals(photo, dto.toDomain())
    }

    @Test
    fun gardenCircleAndMemberDtos_mapOwnershipAndCounts() {
        val circleDto = GardenCircleDto(
            id = "c-1",
            name = "Sunday Growers",
            inviteCode = "K8M4P2",
            ownerUserId = "owner-1",
            createdAtMillis = 5_000L,
        )
        val asOwner = circleDto.toDomain(currentUserId = "owner-1", memberCount = 3, sharedPlantCount = 5)
        assertTrue(asOwner.isCurrentUserOwner)
        assertEquals(3, asOwner.memberCount)
        assertEquals(5, asOwner.sharedPlantCount)

        val asMember = circleDto.toDomain(currentUserId = "member-2")
        assertFalse(asMember.isCurrentUserOwner)

        val ownerMember = CircleMemberDto("c-1", "owner-1", "Max", role = "OWNER", joinedAtMillis = 5_000L).toDomain()
        val normalMember = CircleMemberDto("c-1", "member-2", "Alex", role = "member", joinedAtMillis = 6_000L).toDomain()
        assertTrue(ownerMember.isOwner)
        assertFalse(normalMember.isOwner)
    }

    @Test
    fun circleMessageDto_mapsIsMineFlag() {
        val dto = CircleMessageDto(
            id = "m-1",
            circleId = "c-1",
            senderUserId = "u-1",
            senderDisplayName = "Max",
            body = "Watered today",
            plantId = "p-1",
            plantName = "Monstera",
            createdAtMillis = 7_000L,
        )
        assertTrue(dto.toDomain(currentUserId = "u-1").isMine)
        assertFalse(dto.toDomain(currentUserId = "u-2").isMine)
    }

    @Test
    fun isSchemaMismatchError_detectsPostgresMissingSchemaErrorsOnly() {
        assertTrue(SupabasePlantRepository.isSchemaMismatchError(RuntimeException("PGRST204: column not found")))
        assertTrue(SupabasePlantRepository.isSchemaMismatchError(RuntimeException("PGRST205: table missing")))
        assertTrue(SupabasePlantRepository.isSchemaMismatchError(RuntimeException("Could not find the table 'public.plants'")))
        assertTrue(SupabasePlantRepository.isSchemaMismatchError(RuntimeException("column description of relation plants does not exist")))
        assertFalse(SupabasePlantRepository.isSchemaMismatchError(RuntimeException("Connection timed out")))
    }
}
