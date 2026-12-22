package com.system.plantbuddy.feature.circles

import com.system.plantbuddy.data.GardenCircleRepository
import com.system.plantbuddy.data.MockGardenCircleRepository
import com.system.plantbuddy.data.MockPlantRepository
import com.system.plantbuddy.data.PlantRepository
import com.system.plantbuddy.data.SessionExpiredException
import com.system.plantbuddy.data.model.CircleFeedData
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.domain.CircleNameValidationResult
import com.system.plantbuddy.domain.GardenCircleValidator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class GardenCirclePresenter(
    private val view: GardenCircleContract.View,
    private val scope: CoroutineScope,
    private val circleRepository: GardenCircleRepository = MockGardenCircleRepository(),
    private val plantRepository: PlantRepository = MockPlantRepository(),
    private val clock: () -> Long = { System.currentTimeMillis() },
) : GardenCircleContract.Presenter {

    private var activeCircleId: String = ""
    private var feedData: CircleFeedData? = null
    private var myPlants: List<Plant> = emptyList()
    private var selectedMemberUserId: String? = null
    private var isLoading: Boolean = true
    private var isMutating: Boolean = false
    private var loadJob: Job? = null

    override fun loadCircle(circleId: String) {
        if (!GardenCircleValidator.isValidCircleId(circleId)) {
            view.showError("Garden Circle could not be found.")
            view.closeScreen()
            return
        }
        activeCircleId = circleId
        loadJob?.cancel()
        isLoading = true
        renderState()

        loadJob = scope.launch {
            try {
                val now = clock()
                val feed = circleRepository.getCircleFeed(circleId, nowMillis = now)
                if (feed == null) {
                    isLoading = false
                    view.showError("Garden Circle could not be found.")
                    view.closeScreen()
                    return@launch
                }
                val ownPlants = plantRepository.getPlants()
                feedData = feed
                myPlants = ownPlants
                if ((selectedMemberUserId != null) && feed.members.none { it.userId == selectedMemberUserId }) {
                    selectedMemberUserId = null
                }
                isLoading = false
                renderState()
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionExpiredException) {
                view.navigateToLogin()
            } catch (e: Exception) {
                isLoading = false
                renderState()
                view.showError(friendlyError(e, "Unable to load Garden Circle."))
            }
        }
    }

    override fun onMemberFilterSelected(userId: String?) {
        selectedMemberUserId = userId
        renderState()
    }

    override fun onRenameCircle(rawName: String) {
        val currentFeed = feedData ?: return
        if (isMutating) return
        if (!currentFeed.circle.isCurrentUserOwner) {
            view.showError("Only the circle owner can rename this circle.")
            return
        }
        val validName = when (val result = GardenCircleValidator.validateCircleName(rawName)) {
            is CircleNameValidationResult.Valid -> result.sanitizedName
            CircleNameValidationResult.Invalid -> {
                view.showError("Please enter a circle name (1–50 characters).")
                return
            }
        }
        if (validName == currentFeed.circle.name) return

        isMutating = true
        renderState()
        scope.launch {
            try {
                val updatedCircle = circleRepository.renameCircle(currentFeed.circle.id, validName)
                feedData = currentFeed.copy(
                    circle = currentFeed.circle.copy(name = updatedCircle.name),
                )
                isMutating = false
                renderState()
                view.showNotice(GardenCircleNotice.RENAMED, updatedCircle.name)
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionExpiredException) {
                view.navigateToLogin()
            } catch (e: Exception) {
                isMutating = false
                renderState()
                view.showError(friendlyError(e, "Unable to rename Garden Circle."))
            }
        }
    }

    override fun onUpdateSharedPlants(selectedPlantIds: Set<String>) {
        val currentFeed = feedData ?: return
        if (isMutating) return
        val allowedOwnIds = myPlants.mapTo(mutableSetOf()) { it.id }
        val filteredSelection = selectedPlantIds.intersect(allowedOwnIds)

        isMutating = true
        renderState()
        scope.launch {
            try {
                val now = clock()
                circleRepository.setMySharedPlants(
                    circleId = currentFeed.circle.id,
                    plantIds = filteredSelection,
                    nowMillis = now,
                )
                val refreshed = circleRepository.getCircleFeed(currentFeed.circle.id, nowMillis = now)
                if (refreshed != null) {
                    feedData = refreshed
                }
                isMutating = false
                renderState()
                view.showNotice(GardenCircleNotice.SHARED_PLANTS_UPDATED)
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionExpiredException) {
                view.navigateToLogin()
            } catch (e: Exception) {
                isMutating = false
                renderState()
                view.showError(friendlyError(e, "Unable to update shared plants."))
            }
        }
    }

    override fun onLeaveOrDeleteConfirmed() {
        val currentFeed = feedData ?: return
        if (isMutating) return
        val isOwner = currentFeed.circle.isCurrentUserOwner
        isMutating = true
        renderState()

        scope.launch {
            try {
                if (isOwner) {
                    circleRepository.deleteCircle(currentFeed.circle.id)
                    view.showNotice(GardenCircleNotice.DELETED_CIRCLE)
                } else {
                    circleRepository.leaveCircle(currentFeed.circle.id)
                    view.showNotice(GardenCircleNotice.LEFT_CIRCLE)
                }
                isMutating = false
                view.closeScreen()
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionExpiredException) {
                view.navigateToLogin()
            } catch (e: Exception) {
                isMutating = false
                renderState()
                view.showError(friendlyError(e, "Unable to update Garden Circle."))
            }
        }
    }

    private fun renderState() {
        val feed = feedData
        if (feed == null) {
            view.render(GardenCircleUiState(isLoading = isLoading, isMutating = isMutating))
            return
        }
        val visible = if (selectedMemberUserId == null) {
            feed.sharedPlants
        } else {
            feed.sharedPlants.filter { it.ownerUserId == selectedMemberUserId }
        }
        view.render(
            GardenCircleUiState(
                isLoading = isLoading,
                isMutating = isMutating,
                circle = feed.circle,
                members = feed.members,
                selectedMemberUserId = selectedMemberUserId,
                visiblePlants = visible,
                myPlants = myPlants,
                mySharedPlantIds = feed.mySharedPlantIds,
            ),
        )
    }

    private fun friendlyError(error: Exception, fallback: String): String =
        error.message?.lineSequence()?.firstOrNull()?.take(ERROR_MESSAGE_MAX_LENGTH)
            ?.takeIf { it.isNotBlank() } ?: fallback

    companion object {
        private const val ERROR_MESSAGE_MAX_LENGTH = 120
    }
}
