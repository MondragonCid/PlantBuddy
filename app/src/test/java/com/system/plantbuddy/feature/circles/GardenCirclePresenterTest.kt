package com.system.plantbuddy.feature.circles

import com.system.plantbuddy.data.mock.DatabaseMock
import com.system.plantbuddy.data.model.CircleFeedData
import com.system.plantbuddy.data.model.GardenCircle
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.data.model.User
import com.system.plantbuddy.data.repository.GardenCircleRepository
import com.system.plantbuddy.data.repository.SessionExpiredException
import com.system.plantbuddy.testutil.FakeGardenCircleView
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GardenCirclePresenterTest {

    @Before
    fun setUp() {
        DatabaseMock.clear()
        DatabaseMock.registerUser(User("owner@example.com", "Plant123!"))
    }

    @Test
    fun ownerCanRenameShareSelectivelyAndFilterByMember() = runTest {
        val now = 10_000_000_000L
        val myPlant1 = Plant("mp1", "Monstera", "uri1", now + 60_000L, 60)
        val myPlant2 = Plant("mp2", "Private Fern", "uri2", now + 60_000L, 60)
        DatabaseMock.addPlant(myPlant1)
        DatabaseMock.addPlant(myPlant2)

        val circle = DatabaseMock.createCircle(
            name = "Plant Squad",
            displayName = "Max",
            nowMillis = now,
            inviteCode = "K8M4P2",
        )
        val friendPlant = Plant("fp1", "Fiddle Leaf", "uri3", now + 60_000L, 60)
        DatabaseMock.addMockMemberAndSharedPlant(
            circleId = circle.id,
            friendUserId = "alex-id",
            friendDisplayName = "Alex",
            plant = friendPlant,
            nowMillis = now,
        )

        val view = FakeGardenCircleView()
        val presenter = GardenCirclePresenter(
            view = view,
            scope = this,
            realtimeScope = backgroundScope,
            clock = { now },
        )
        presenter.loadCircle(circle.id)
        advanceUntilIdle()

        // Only Alex's shared plant is in the circle so far; both of my plants remain private.
        assertEquals(listOf("fp1"), view.lastState?.visiblePlants?.map { it.plant.id })
        assertTrue(view.lastState?.mySharedPlantIds.orEmpty().isEmpty())

        // Share only mp1 (mp2 stays private).
        presenter.onUpdateSharedPlants(setOf("mp1"))
        advanceUntilIdle()
        assertEquals(setOf("mp1"), view.lastState?.mySharedPlantIds)
        assertEquals(setOf("fp1", "mp1"), view.lastState?.visiblePlants?.map { it.plant.id }?.toSet())

        // Filter to Alex's plants only.
        presenter.onMemberFilterSelected("alex-id")
        assertEquals(listOf("fp1"), view.lastState?.visiblePlants?.map { it.plant.id })

        // Owner renames the circle successfully.
        presenter.onRenameCircle("  Botanical Homies  ")
        advanceUntilIdle()
        assertEquals("Botanical Homies", view.lastState?.circle?.name)
        assertTrue(view.notices.any { it.first == GardenCircleNotice.RENAMED })
    }

    @Test
    fun nonOwnerCannotRenameCircle_andLeavingUnsharesOwnPlants() = runTest {
        val now = 10_000_000_000L
        val circle = DatabaseMock.createCircle(
            name = "Friends Garden",
            displayName = "Alex",
            nowMillis = now,
            ownerUserId = "alex-owner-id",
            inviteCode = "SUN72K",
        )
        DatabaseMock.joinCircleByCode("SUN72K", "Max", now)
        val myPlant = Plant("mp1", "Snake Plant", "", now + 60_000L, 60)
        DatabaseMock.addPlant(myPlant)
        DatabaseMock.setSharedPlants(circle.id, setOf("mp1"), now)

        val view = FakeGardenCircleView()
        val presenter = GardenCirclePresenter(
            view = view,
            scope = this,
            realtimeScope = backgroundScope,
            clock = { now },
        )
        presenter.loadCircle(circle.id)
        advanceUntilIdle()

        assertFalse(view.lastState!!.circle!!.isCurrentUserOwner)
        presenter.onRenameCircle("Hijacked Name")
        advanceUntilIdle()
        assertEquals("Friends Garden", view.lastState?.circle?.name)
        assertTrue(view.errors.any { it.contains("owner", ignoreCase = true) })

        presenter.onLeaveOrDeleteConfirmed()
        advanceUntilIdle()
        assertTrue(view.closed)
        assertTrue(view.notices.any { it.first == GardenCircleNotice.LEFT_CIRCLE })
        assertTrue(DatabaseMock.getMyCircles().isEmpty())
    }

    @Test
    fun loadCircle_invalidCircleIdShowsErrorAndClosesScreen() = runTest {
        val view = FakeGardenCircleView()
        val presenter = GardenCirclePresenter(
            view = view,
            scope = this,
            realtimeScope = backgroundScope,
        )

        presenter.loadCircle("../invalid")

        assertTrue(view.closed)
        assertEquals(listOf("Garden Circle could not be found."), view.errors)
    }

    @Test
    fun loadCircle_sessionExpiredNavigatesToLoginWithoutClosing() = runTest {
        val view = FakeGardenCircleView()
        val expiredCircleRepo = object : GardenCircleRepository {
            override suspend fun getMyCircles(): List<GardenCircle> = emptyList()
            override suspend fun createCircle(name: String, displayName: String, nowMillis: Long): GardenCircle =
                error("unused")
            override suspend fun joinCircleByCode(inviteCode: String, displayName: String, nowMillis: Long): GardenCircle =
                error("unused")
            override suspend fun renameCircle(circleId: String, newName: String): GardenCircle = error("unused")
            override suspend fun leaveCircle(circleId: String) = Unit
            override suspend fun deleteCircle(circleId: String) = Unit
            override suspend fun getCircleFeed(circleId: String, nowMillis: Long): CircleFeedData? =
                throw SessionExpiredException()
            override suspend fun setMySharedPlants(circleId: String, plantIds: Set<String>, nowMillis: Long) = Unit
        }
        val presenter = GardenCirclePresenter(
            view = view,
            scope = this,
            circleRepository = expiredCircleRepo,
            realtimeScope = backgroundScope,
        )

        presenter.loadCircle("circle-123")
        advanceUntilIdle()

        assertTrue(view.navigatedToLogin)
        assertFalse(view.closed)
    }

    @Test
    fun ownerDeletingCircle_deletesCircleAndClosesScreen() = runTest {
        val now = 10_000_000_000L
        val circle = DatabaseMock.createCircle(
            name = "My Circle",
            displayName = "Max",
            nowMillis = now,
            inviteCode = "K8M4P2",
        )
        val view = FakeGardenCircleView()
        val presenter = GardenCirclePresenter(
            view = view,
            scope = this,
            realtimeScope = backgroundScope,
            clock = { now },
        )

        presenter.loadCircle(circle.id)
        advanceUntilIdle()
        presenter.onLeaveOrDeleteConfirmed()
        advanceUntilIdle()

        assertTrue(view.closed)
        assertTrue(view.notices.any { it.first == GardenCircleNotice.DELETED_CIRCLE })
        assertTrue(DatabaseMock.getMyCircles().isEmpty())
    }
}
