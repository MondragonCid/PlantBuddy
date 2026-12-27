package com.system.plantbuddy.feature.circles

import com.system.plantbuddy.data.model.CircleChatRealtimeEvent
import com.system.plantbuddy.data.model.CircleFeedData
import com.system.plantbuddy.data.model.CircleMessage
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.data.repository.CircleChatRepository
import com.system.plantbuddy.data.repository.GardenCircleRepository
import com.system.plantbuddy.data.repository.MockCircleChatRepository
import com.system.plantbuddy.data.repository.MockGardenCircleRepository
import com.system.plantbuddy.data.repository.MockPlantRepository
import com.system.plantbuddy.data.repository.PlantRepository
import com.system.plantbuddy.data.repository.SessionExpiredException
import com.system.plantbuddy.domain.validator.ChatMessageValidationResult
import com.system.plantbuddy.domain.validator.CircleChatValidator
import com.system.plantbuddy.domain.validator.CircleNameValidationResult
import com.system.plantbuddy.domain.validator.GardenCircleValidator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class GardenCirclePresenter(
    private val view: GardenCircleContract.View,
    private val scope: CoroutineScope,
    private val circleRepository: GardenCircleRepository = MockGardenCircleRepository(),
    private val plantRepository: PlantRepository = MockPlantRepository(),
    private val chatRepository: CircleChatRepository = MockCircleChatRepository(),
    private val realtimeScope: CoroutineScope = scope,
    private val clock: () -> Long = { System.currentTimeMillis() },
) : GardenCircleContract.Presenter {

    private var activeCircleId: String = ""
    private var feedData: CircleFeedData? = null
    private var myPlants: List<Plant> = emptyList()
    private var selectedMemberUserId: String? = null
    private var activeTab: CircleSectionTab = CircleSectionTab.PLANTS
    private var messages: List<CircleMessage> = emptyList()
    private var taggedPlantDraft: TaggedPlantDraft? = null
    private var isLoading: Boolean = true
    private var isMutating: Boolean = false
    private var isSendingMessage: Boolean = false
    private var loadJob: Job? = null
    private var realtimeJob: Job? = null
    private var observedCircleId: String = ""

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

        startRealtimeObserverIfNeeded(circleId)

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
                val loadedMessages = try {
                    chatRepository.getMessages(circleId)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SessionExpiredException) {
                    throw e
                } catch (_: Exception) {
                    messages
                }
                feedData = feed
                myPlants = ownPlants
                messages = mergeAndSortMessages(messages, loadedMessages)
                if ((selectedMemberUserId != null) && feed.members.none { it.userId == selectedMemberUserId }) {
                    selectedMemberUserId = null
                }
                taggedPlantDraft?.let { draft ->
                    if (draft.plantId !in feed.mySharedPlantIds) {
                        taggedPlantDraft = null
                    }
                }
                isLoading = false
                renderState()
                if (activeTab == CircleSectionTab.CHAT && messages.isNotEmpty()) {
                    view.scrollChatToBottom()
                }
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

    override fun onTabSelected(tab: CircleSectionTab) {
        if (activeTab == tab) return
        activeTab = tab
        renderState()
        if (tab == CircleSectionTab.CHAT && messages.isNotEmpty()) {
            view.scrollChatToBottom()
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
                    if (taggedPlantDraft != null && taggedPlantDraft!!.plantId !in refreshed.mySharedPlantIds) {
                        taggedPlantDraft = null
                    }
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
                stopRealtimeUpdates()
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

    override fun onTagPlantSelected(plantId: String?) {
        if (plantId.isNullOrBlank()) {
            taggedPlantDraft = null
            renderState()
            return
        }
        val currentFeed = feedData ?: return
        if (plantId !in currentFeed.mySharedPlantIds) {
            view.showError("Share this plant to the Circle shelf first before tagging it.")
            return
        }
        val plantName = currentFeed.sharedPlants
            .firstOrNull { it.plant.id == plantId }
            ?.plant?.name
            ?: myPlants.firstOrNull { it.id == plantId }?.name
            ?: return
        taggedPlantDraft = TaggedPlantDraft(plantId = plantId, plantName = plantName)
        renderState()
    }

    override fun onSendMessage(rawBody: String) {
        val currentFeed = feedData ?: return
        if (isSendingMessage) return

        val currentTag = taggedPlantDraft
        val sanitizedBody = when (
            val validation = CircleChatValidator.validateMessage(
                rawBody = rawBody,
                hasTaggedPlant = currentTag != null,
            )
        ) {
            is ChatMessageValidationResult.Valid -> validation.sanitizedBody
            ChatMessageValidationResult.Empty -> {
                view.showError("Write a message or tag a plant first.")
                return
            }
            ChatMessageValidationResult.TooLong -> {
                view.showError("Messages can be up to ${CircleChatValidator.MAX_MESSAGE_LENGTH} characters.")
                return
            }
        }

        isSendingMessage = true
        renderState()

        scope.launch {
            try {
                val created = chatRepository.sendMessage(
                    circleId = currentFeed.circle.id,
                    body = sanitizedBody,
                    plantId = currentTag?.plantId,
                    plantName = currentTag?.plantName.orEmpty(),
                    nowMillis = clock(),
                )
                messages = upsertMessage(messages, created)
                taggedPlantDraft = null
                isSendingMessage = false
                view.clearChatComposerInput()
                renderState()
                view.scrollChatToBottom()
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionExpiredException) {
                view.navigateToLogin()
            } catch (e: Exception) {
                isSendingMessage = false
                renderState()
                view.showError(friendlyError(e, "Unable to send message. Please try again."))
            }
        }
    }

    override fun onDeleteMessage(messageId: String) {
        val currentFeed = feedData ?: return
        val target = messages.firstOrNull { it.id == messageId } ?: return
        if (!target.isMine) {
            view.showError("You can only delete your own messages.")
            return
        }

        scope.launch {
            try {
                chatRepository.deleteMessage(currentFeed.circle.id, messageId)
                messages = messages.filterNot { it.id == messageId }
                renderState()
                view.showNotice(GardenCircleNotice.MESSAGE_DELETED)
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionExpiredException) {
                view.navigateToLogin()
            } catch (e: Exception) {
                view.showError(friendlyError(e, "Unable to delete message."))
            }
        }
    }

    override fun stopRealtimeUpdates() {
        realtimeJob?.cancel()
        realtimeJob = null
        observedCircleId = ""
    }

    private fun startRealtimeObserverIfNeeded(circleId: String) {
        if (realtimeJob?.isActive == true && observedCircleId == circleId) return
        realtimeJob?.cancel()
        observedCircleId = circleId
        realtimeJob = realtimeScope.launch {
            try {
                chatRepository.observeCircleMessages(circleId).collect { event ->
                    when (event) {
                        is CircleChatRealtimeEvent.MessageInserted -> {
                            val alreadyPresent = messages.any { it.id == event.message.id }
                            messages = upsertMessage(messages, event.message)
                            if (!alreadyPresent) {
                                renderState()
                                if (activeTab == CircleSectionTab.CHAT) {
                                    view.scrollChatToBottom()
                                }
                            }
                        }
                        is CircleChatRealtimeEvent.MessageDeleted -> {
                            val filtered = messages.filterNot { it.id == event.messageId }
                            if (filtered.size != messages.size) {
                                messages = filtered
                                renderState()
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Non-fatal; manual refresh on resume continues working.
            }
        }
    }

    private fun upsertMessage(
        current: List<CircleMessage>,
        incoming: CircleMessage,
    ): List<CircleMessage> =
        (current.filterNot { it.id == incoming.id } + incoming)
            .sortedWith(compareBy<CircleMessage> { it.createdAtMillis }.thenBy { it.id })

    private fun mergeAndSortMessages(
        existing: List<CircleMessage>,
        loaded: List<CircleMessage>,
    ): List<CircleMessage> {
        if (loaded.isEmpty()) return existing
        val byId = LinkedHashMap<String, CircleMessage>()
        existing.forEach { byId[it.id] = it }
        loaded.forEach { byId[it.id] = it }
        return byId.values.sortedWith(compareBy<CircleMessage> { it.createdAtMillis }.thenBy { it.id })
    }

    private fun renderState() {
        val feed = feedData
        if (feed == null) {
            view.render(
                GardenCircleUiState(
                    isLoading = isLoading,
                    isMutating = isMutating,
                    activeTab = activeTab,
                ),
            )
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
                allSharedPlants = feed.sharedPlants,
                myPlants = myPlants,
                mySharedPlantIds = feed.mySharedPlantIds,
                activeTab = activeTab,
                messages = messages,
                taggedPlantDraft = taggedPlantDraft,
                isSendingMessage = isSendingMessage,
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
