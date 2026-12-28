package com.system.plantbuddy.feature.circles

import com.system.plantbuddy.data.model.CircleMember
import com.system.plantbuddy.data.model.CircleMessage
import com.system.plantbuddy.data.model.GardenCircle
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.data.model.SharedCirclePlant

enum class CircleSectionTab {
    PLANTS,
    CHAT,
}

data class TaggedPlantDraft(
    val plantId: String,
    val plantName: String,
)

data class GardenCircleUiState(
    val isLoading: Boolean = true,
    val isMutating: Boolean = false,
    val circle: GardenCircle? = null,
    val members: List<CircleMember> = emptyList(),
    val selectedMemberUserId: String? = null,
    val visiblePlants: List<SharedCirclePlant> = emptyList(),
    val allSharedPlants: List<SharedCirclePlant> = emptyList(),
    val myPlants: List<Plant> = emptyList(),
    val mySharedPlantIds: Set<String> = emptySet(),
    val activeTab: CircleSectionTab = CircleSectionTab.PLANTS,
    val messages: List<CircleMessage> = emptyList(),
    val taggedPlantDraft: TaggedPlantDraft? = null,
    val isSendingMessage: Boolean = false,
)

enum class GardenCircleNotice {
    RENAMED,
    SHARED_PLANTS_UPDATED,
    LEFT_CIRCLE,
    DELETED_CIRCLE,
    MESSAGE_DELETED,
}

interface GardenCircleContract {
    interface View {
        fun render(state: GardenCircleUiState)
        fun showNotice(notice: GardenCircleNotice, detail: String = "")
        fun showError(message: String)
        fun navigateToLogin()
        fun closeScreen()
        fun clearChatComposerInput() {}
        fun scrollChatToBottom() {}
    }

    interface Presenter {
        fun loadCircle(circleId: String)
        fun onTabSelected(tab: CircleSectionTab)
        fun onMemberFilterSelected(userId: String?)
        fun onRenameCircle(rawName: String)
        fun onUpdateSharedPlants(selectedPlantIds: Set<String>)
        fun onLeaveOrDeleteConfirmed()
        fun onTagPlantSelected(plantId: String?)
        fun onSendMessage(rawBody: String)
        fun onDeleteMessage(messageId: String)
        fun stopRealtimeUpdates()
    }
}
