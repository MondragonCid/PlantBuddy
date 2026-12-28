package com.system.plantbuddy.data.local

import com.system.plantbuddy.data.model.CircleMessage
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.data.model.PlantPhoto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalCachesTest {

    @Test
    fun localPlantJournalCache_noOpsSafelyAndMergesIdentityWhenUninitialized() {
        val p1 = Plant("p1", "Monstera", "uri1", 10_000L, 60, description = "Note 1", photoIntervalDays = 7)
        val p2 = Plant("p2", "Fern", "uri2", 20_000L, 120)
        val photo = PlantPhoto("ph1", "p1", "uri1", "Day 1", 5_000L)

        assertNull(LocalPlantJournalCache.getMeta("p1"))
        LocalPlantJournalCache.putMeta(p1)
        LocalPlantJournalCache.removeMeta("p1")
        assertTrue(LocalPlantJournalCache.getPhotosForPlant("p1").isEmpty())
        assertTrue(LocalPlantJournalCache.getAllPhotos().isEmpty())

        LocalPlantJournalCache.replacePhotosForPlant("p1", listOf(photo))
        LocalPlantJournalCache.replaceAllPhotos(listOf(photo))
        LocalPlantJournalCache.upsertPhoto(photo)
        LocalPlantJournalCache.deletePhoto("ph1")
        LocalPlantJournalCache.deletePhotosForPlant("p1")

        assertEquals(p1, LocalPlantJournalCache.mergeMetaIfMissing(p1, hasExplicitJournalFields = true))
        assertEquals(p2, LocalPlantJournalCache.mergeMetaIfMissing(p2, hasExplicitJournalFields = false))
        assertEquals(
            listOf(p1, p2),
            LocalPlantJournalCache.mergeAllMetaIfMissing(listOf(p1 to true, p2 to false)),
        )
    }

    @Test
    fun localGardenCircleCache_handlesUninitializedPrefsGracefully() {
        assertTrue(LocalGardenCircleCache.getMyCircles("u1").isEmpty())
        assertNull(LocalGardenCircleCache.getCircleFeed("c1", "u1", emptyList(), emptyMap(), 1_000L))

        val created = LocalGardenCircleCache.createCircle(
            name = "Sunday Growers",
            displayName = "  Max  ",
            userId = "u1",
            nowMillis = 1_000L,
            circleId = "c1",
            inviteCode = "k8m-4p2",
        )
        assertEquals("c1", created.id)
        assertEquals("K8M4P2", created.inviteCode)
        assertTrue(created.isCurrentUserOwner)
        assertEquals(1, created.memberCount)
        assertEquals(0, created.sharedPlantCount)

        LocalGardenCircleCache.leaveCircle("c1", "u1")
        LocalGardenCircleCache.deleteCircle("c1", "u1")
        LocalGardenCircleCache.setMySharedPlants("c1", setOf("p1"), "u1", 1_000L)
    }

    @Test(expected = IllegalArgumentException::class)
    fun localGardenCircleCache_joinCircleByCode_throwsWhenCircleNotFoundAndUninitialized() {
        LocalGardenCircleCache.joinCircleByCode("K8M4P2", "Max", "u1", 1_000L)
    }

    @Test(expected = IllegalArgumentException::class)
    fun localGardenCircleCache_renameCircle_throwsWhenCircleNotFoundAndUninitialized() {
        LocalGardenCircleCache.renameCircle("missing", "New Name", "u1")
    }

    @Test
    fun localCircleChatCache_noOpsSafelyWhenUninitialized() {
        val msg = CircleMessage(
            id = "m1",
            circleId = "c1",
            senderUserId = "u1",
            senderDisplayName = "Max",
            body = "Hello",
            createdAtMillis = 1_000L,
            isMine = true,
        )
        assertTrue(LocalCircleChatCache.getMessages("c1", "u1").isEmpty())
        LocalCircleChatCache.replaceMessagesForCircle("c1", listOf(msg))
        LocalCircleChatCache.upsertMessage(msg)
        LocalCircleChatCache.removeMessage("c1", "m1")
    }
}
