package com.system.plantbuddy.feature.circles

import com.system.plantbuddy.data.mock.DatabaseMock
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.data.model.User
import com.system.plantbuddy.domain.validator.CircleChatValidator
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CircleChatPresenterTest {

    private class FakeChatCircleView : GardenCircleContract.View {
        var lastState: GardenCircleUiState? = null
        val notices = mutableListOf<Pair<GardenCircleNotice, String>>()
        val errors = mutableListOf<String>()
        var clearComposerCount = 0
        var scrollBottomCount = 0
        var closed = false
        var navigatedToLogin = false

        override fun render(state: GardenCircleUiState) {
            lastState = state
        }

        override fun showNotice(notice: GardenCircleNotice, detail: String) {
            notices.add(notice to detail)
        }

        override fun showError(message: String) {
            errors.add(message)
        }

        override fun navigateToLogin() {
            navigatedToLogin = true
        }

        override fun closeScreen() {
            closed = true
        }

        override fun clearChatComposerInput() {
            clearComposerCount += 1
        }

        override fun scrollChatToBottom() {
            scrollBottomCount += 1
        }
    }

    @Before
    fun setUp() {
        DatabaseMock.clear()
        DatabaseMock.registerUser(User("max@example.com", "Plant123!"))
    }

    @Test
    fun sendTagAndDeleteMessages_deduplicatesRealtimeAndEnforcesOwnership() = runTest {
        var now = 20_000_000_000L
        val sharedPlant = Plant("p-shared", "Monstera Deliciosa", "uri1", now + 60_000L, 60)
        val privatePlant = Plant("p-private", "Secret Orchid", "uri2", now + 60_000L, 60)
        DatabaseMock.addPlant(sharedPlant)
        DatabaseMock.addPlant(privatePlant)

        val circle = DatabaseMock.createCircle(
            name = "Sunday Growers",
            displayName = "Max",
            nowMillis = now,
            inviteCode = "K8M4P2",
        )
        DatabaseMock.setSharedPlants(circle.id, setOf(sharedPlant.id), now)

        val friendPlant = Plant("p-friend", "Fiddle Leaf Fig", "uri3", now + 60_000L, 60)
        DatabaseMock.addMockMemberAndSharedPlant(
            circleId = circle.id,
            friendUserId = "maya-id",
            friendDisplayName = "Maya",
            plant = friendPlant,
            nowMillis = now,
        )

        val view = FakeChatCircleView()
        val presenter = GardenCirclePresenter(
            view = view,
            scope = this,
            realtimeScope = backgroundScope,
            clock = { now },
        )
        presenter.loadCircle(circle.id)
        advanceUntilIdle()

        // Switch to Circle Chat tab.
        presenter.onTabSelected(CircleSectionTab.CHAT)
        assertEquals(CircleSectionTab.CHAT, view.lastState?.activeTab)

        // Cannot tag a private (unshared) plant.
        presenter.onTagPlantSelected(privatePlant.id)
        assertNull(view.lastState?.taggedPlantDraft)
        assertTrue(view.errors.any { it.contains("Share this plant", ignoreCase = true) })

        // Tag our shared Monstera and send with blank text -> uses default plant update body, no duplicate from Realtime.
        presenter.onTagPlantSelected(sharedPlant.id)
        assertEquals("Monstera Deliciosa", view.lastState?.taggedPlantDraft?.plantName)

        now += 1_000L
        presenter.onSendMessage("   ")
        advanceUntilIdle()
        // advanceUntilIdle() ignores backgroundScope work; runCurrent() lets the realtime collector process emitted events.
        runCurrent()

        val afterFirstSend = view.lastState!!.messages
        assertEquals(1, afterFirstSend.size)
        assertEquals(CircleChatValidator.DEFAULT_TAGGED_PLANT_BODY, afterFirstSend.single().body)
        assertEquals(sharedPlant.id, afterFirstSend.single().plantId)
        assertTrue(afterFirstSend.single().isMine)
        assertNull(view.lastState?.taggedPlantDraft)
        assertEquals(1, view.clearComposerCount)

        // Simulate a live incoming Realtime message from Maya.
        now += 2_000L
        val mayaMsg = DatabaseMock.sendCircleMessage(
            circleId = circle.id,
            body = "New leaf unfurled this morning!",
            plantId = friendPlant.id,
            plantName = friendPlant.name,
            nowMillis = now,
            senderUserId = "maya-id",
            senderDisplayNameOverride = "Maya",
        )
        advanceUntilIdle()
        runCurrent()

        val afterFriendRealtime = view.lastState!!.messages
        assertEquals(2, afterFriendRealtime.size)
        val receivedFromMaya = afterFriendRealtime.last()
        assertEquals(mayaMsg.id, receivedFromMaya.id)
        assertEquals("Maya", receivedFromMaya.senderDisplayName)
        assertFalse(receivedFromMaya.isMine)

        // Cannot delete Maya's message.
        val errorCountBefore = view.errors.size
        presenter.onDeleteMessage(mayaMsg.id)
        advanceUntilIdle()
        assertEquals(errorCountBefore + 1, view.errors.size)
        assertEquals(2, view.lastState!!.messages.size)

        // Can delete our own message.
        val myMessageId = afterFirstSend.single().id
        presenter.onDeleteMessage(myMessageId)
        advanceUntilIdle()
        runCurrent()
        assertEquals(listOf(mayaMsg.id), view.lastState!!.messages.map { it.id })
        assertTrue(view.notices.any { it.first == GardenCircleNotice.MESSAGE_DELETED })
    }
}
