package com.system.plantbuddy.feature.circles

import com.system.plantbuddy.data.model.CircleMember
import com.system.plantbuddy.data.model.GardenCircle
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.data.model.SharedCirclePlant

data class GardenCircleUiState(
    val isLoading: Boolean = true,
    val isMutating: Boolean = false,
    val circle: GardenCircle? = null,
    val members: List<CircleMember> = emptyList(),
    val selectedMemberUserId: String? = null,
    val visiblePlants: List<SharedCirclePlant> = emptyList(),
    val myPlants: List<Plant> = emptyList(),
    val mySharedPlantIds: Set<String> = emptySet(),
)

enum class GardenCircleNotice {
    RENAMED,
    SHARED_PLANTS_UPDATED,
    LEFT_CIRCLE,
    DELETED_CIRCLE,
}

interface GardenCircleContract {
    interface View {
        fun render(state: GardenCircleUiState)
        fun showNotice(notice: GardenCircleNotice, detail: String = "")
        fun showError(message: String)
        fun navigateToLogin()
        fun closeScreen()
    }

    interface Presenter {
        fun loadCircle(circleId: String)
        fun onMemberFilterSelected(userId: String?)
        fun onRenameCircle(rawName: String)
        fun onUpdateSharedPlants(selectedPlantIds: Set<String>)
        fun onLeaveOrDeleteConfirmed()
    }
}
