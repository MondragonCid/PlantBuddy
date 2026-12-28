package com.system.plantbuddy.data.mock

import com.system.plantbuddy.data.model.CircleChatRealtimeEvent
import com.system.plantbuddy.data.model.CircleFeedData
import com.system.plantbuddy.data.model.CircleMember
import com.system.plantbuddy.data.model.CircleMessage
import com.system.plantbuddy.data.model.GardenCircle
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.data.model.PlantPhoto
import com.system.plantbuddy.data.model.SharedCirclePlant
import com.system.plantbuddy.data.model.User
import com.system.plantbuddy.domain.validator.CircleChatValidator
import com.system.plantbuddy.domain.validator.GardenCircleValidator
import com.system.plantbuddy.domain.formatter.GrowthTimelineFormatter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import java.util.UUID

object DatabaseMock {
    private val userList = mutableListOf<User>()
    private val plantList = mutableListOf<Plant>()
    private val plantPhotoList = mutableListOf<PlantPhoto>()
    private val circleList = mutableListOf<StoredCircle>()
    private val circleMembers = mutableListOf<CircleMember>()
    private val circlePlantLinks = mutableListOf<StoredCirclePlantLink>()
    private val circleMessages = mutableListOf<StoredCircleMessage>()
    private val circleChatEvents = MutableSharedFlow<Pair<String, CircleChatRealtimeEvent>>(extraBufferCapacity = 32)
    private var activeSession: Boolean = false
    private var currentUserEmail: String = ""

    private data class StoredCircleMessage(
        val id: String,
        val circleId: String,
        val senderUserId: String,
        val senderDisplayName: String,
        val body: String,
        val plantId: String?,
        val plantName: String,
        val createdAtMillis: Long,
    )

    private data class StoredCircle(
        val id: String,
        val name: String,
        val inviteCode: String,
        val ownerUserId: String,
        val createdAtMillis: Long,
    )

    private data class StoredCirclePlantLink(
        val circleId: String,
        val plantId: String,
        val ownerUserId: String,
        val sharedAtMillis: Long,
    )

    fun registerUser(newUser: User): Boolean {
        val normalizedEmail = normalizeEmail(newUser.email)
        if (userList.any { (email) -> email == normalizedEmail }) {
            return false
        }
        userList.add(newUser.copy(email = normalizedEmail))
        currentUserEmail = normalizedEmail
        activeSession = true
        return true
    }

    fun validateLogin(email: String, password: String): Boolean {
        val normalizedEmail = normalizeEmail(email)
        val matched = userList.any { (storedEmail, storedPassword) ->
            (storedEmail == normalizedEmail) && (storedPassword == password)
        }
        if (matched) {
            currentUserEmail = normalizedEmail
            activeSession = true
        }
        return matched
    }

    fun startProviderSession() {
        activeSession = true
    }

    fun hasActiveSession(): Boolean = activeSession

    fun getCurrentUserId(): String = currentUserEmail.ifBlank { "local-user" }

    fun getCurrentUserEmail(): String? = currentUserEmail.ifBlank { null }

    fun getSuggestedDisplayName(): String =
        GardenCircleValidator.deriveDisplayNameFromEmail(currentUserEmail)

    fun signOut() {
        activeSession = false
        currentUserEmail = ""
    }

    fun addPlant(plant: Plant) {
        plantList.add(plant)
    }

    fun updatePlant(updatedPlant: Plant) {
        val index = plantList.indexOfFirst { it.id == updatedPlant.id }
        if (index != -1) {
            plantList[index] = updatedPlant
        }
    }

    fun getPlants(): List<Plant> = plantList.toList()

    fun getPlantById(plantId: String): Plant? =
        plantList.firstOrNull { item -> item.id == plantId }

    fun deletePlant(plantId: String) {
        plantList.removeAll { it.id == plantId }
        deletePhotosForPlant(plantId)
        circlePlantLinks.removeAll { it.plantId == plantId }
    }

    fun getPhotosForPlant(plantId: String): List<PlantPhoto> =
        plantPhotoList
            .filter { photo -> photo.plantId == plantId }
            .sortedWith(compareBy<PlantPhoto> { it.takenAtMillis }.thenBy { it.id })

    fun getAllPhotos(): List<PlantPhoto> =
        plantPhotoList.sortedWith(compareBy<PlantPhoto> { it.takenAtMillis }.thenBy { it.id })

    fun addPlantPhoto(photo: PlantPhoto) {
        plantPhotoList.removeAll { existing -> existing.id == photo.id }
        plantPhotoList.add(photo)
    }

    fun deletePlantPhoto(photoId: String) {
        plantPhotoList.removeAll { photo -> photo.id == photoId }
    }   

    fun deletePhotosForPlant(plantId: String) {
        plantPhotoList.removeAll { photo -> photo.plantId == plantId }
    }

    fun getMyCircles(userId: String = getCurrentUserId()): List<GardenCircle> {
        val memberCircleIds = circleMembers
            .filter { it.userId == userId }
            .mapTo(mutableSetOf()) { it.circleId }
        return circleList
            .filter { it.id in memberCircleIds }
            .sortedByDescending { it.createdAtMillis }
            .map { toGardenCircle(it, userId) }
    }

    fun createCircle(
        name: String,
        displayName: String,
        nowMillis: Long,
        ownerUserId: String = getCurrentUserId(),
        inviteCode: String = GardenCircleValidator.generateInviteCode(),
    ): GardenCircle {
        val circle = StoredCircle(
            id = UUID.randomUUID().toString(),
            name = name,
            inviteCode = GardenCircleValidator.normalizeInviteCode(inviteCode),
            ownerUserId = ownerUserId,
            createdAtMillis = nowMillis,
        )
        circleList.add(circle)
        circleMembers.add(
            CircleMember(
                circleId = circle.id,
                userId = ownerUserId,
                displayName = GardenCircleValidator.sanitizeDisplayName(displayName),
                isOwner = true,
                joinedAtMillis = nowMillis,
            ),
        )
        return toGardenCircle(circle, ownerUserId)
    }

    fun joinCircleByCode(
        inviteCode: String,
        displayName: String,
        nowMillis: Long,
        userId: String = getCurrentUserId(),
    ): GardenCircle {
        val normalized = GardenCircleValidator.normalizeInviteCode(inviteCode)
        val circle = circleList.firstOrNull { it.inviteCode.equals(normalized, ignoreCase = true) }
            ?: throw IllegalArgumentException("Invalid invite code.")
        val sanitizedName = GardenCircleValidator.sanitizeDisplayName(displayName)
        val existingIdx = circleMembers.indexOfFirst { it.circleId == circle.id && it.userId == userId }
        if (existingIdx == -1) {
            circleMembers.add(
                CircleMember(
                    circleId = circle.id,
                    userId = userId,
                    displayName = sanitizedName,
                    isOwner = circle.ownerUserId == userId,
                    joinedAtMillis = nowMillis,
                ),
            )
        } else {
            circleMembers[existingIdx] = circleMembers[existingIdx].copy(displayName = sanitizedName)
        }
        return toGardenCircle(circle, userId)
    }

    fun renameCircle(
        circleId: String,
        newName: String,
        userId: String = getCurrentUserId(),
    ): GardenCircle {
        val idx = circleList.indexOfFirst { it.id == circleId }
        if (idx == -1) throw IllegalArgumentException("Circle not found.")
        val current = circleList[idx]
        if (current.ownerUserId != userId) {
            throw IllegalStateException("Only the circle owner can rename this circle.")
        }
        val updated = current.copy(name = newName)
        circleList[idx] = updated
        return toGardenCircle(updated, userId)
    }

    fun leaveCircle(circleId: String, userId: String = getCurrentUserId()) {
        circlePlantLinks.removeAll { it.circleId == circleId && it.ownerUserId == userId }
        circleMembers.removeAll { it.circleId == circleId && it.userId == userId && !it.isOwner }
    }

    fun deleteCircle(circleId: String, userId: String = getCurrentUserId()) {
        val circle = circleList.firstOrNull { it.id == circleId } ?: return
        if (circle.ownerUserId != userId) {
            throw IllegalStateException("Only the circle owner can delete this circle.")
        }
        circleList.removeAll { it.id == circleId }
        circleMembers.removeAll { it.circleId == circleId }
        circlePlantLinks.removeAll { it.circleId == circleId }
        circleMessages.removeAll { it.circleId == circleId }
    }

    fun setSharedPlants(
        circleId: String,
        plantIds: Set<String>,
        nowMillis: Long,
        userId: String = getCurrentUserId(),
    ) {
        circlePlantLinks.removeAll { it.circleId == circleId && it.ownerUserId == userId }
        plantIds.forEach { plantId ->
            if (plantList.any { it.id == plantId }) {
                circlePlantLinks.add(
                    StoredCirclePlantLink(
                        circleId = circleId,
                        plantId = plantId,
                        ownerUserId = userId,
                        sharedAtMillis = nowMillis,
                    ),
                )
            }
        }
    }

    fun getCircleFeed(
        circleId: String,
        nowMillis: Long,
        userId: String = getCurrentUserId(),
    ): CircleFeedData? {
        val circle = circleList.firstOrNull { it.id == circleId } ?: return null
        val members = circleMembers
            .filter { it.circleId == circleId }
            .sortedWith(compareByDescending<CircleMember> { it.isOwner }.thenBy { it.displayName.lowercase() })
        val nameByUser = members.associate { it.userId to it.displayName }
        val links = circlePlantLinks.filter { it.circleId == circleId }
        val sharedPlants = links.mapNotNull { link ->
            val plant = getPlantById(link.plantId) ?: return@mapNotNull null
            val photos = getPhotosForPlant(plant.id)
            SharedCirclePlant(
                circleId = circleId,
                plant = plant,
                ownerUserId = link.ownerUserId,
                ownerDisplayName = nameByUser[link.ownerUserId] ?: GardenCircleValidator.DEFAULT_DISPLAY_NAME,
                isOwnedByCurrentUser = link.ownerUserId == userId,
                timelineSummary = GrowthTimelineFormatter.buildTimelineSummary(plant, photos, nowMillis),
            )
        }.sortedWith(compareBy<SharedCirclePlant> { it.isOwnedByCurrentUser }.thenBy { it.plant.name.lowercase() })
        val mySharedIds = links.filter { it.ownerUserId == userId }.mapTo(mutableSetOf()) { it.plantId }
        return CircleFeedData(
            circle = toGardenCircle(circle, userId),
            members = members,
            sharedPlants = sharedPlants,
            mySharedPlantIds = mySharedIds,
        )
    }

    fun addMockMemberAndSharedPlant(
        circleId: String,
        friendUserId: String,
        friendDisplayName: String,
        plant: Plant,
        nowMillis: Long,
    ) {
        if (circleMembers.none { it.circleId == circleId && it.userId == friendUserId }) {
            circleMembers.add(
                CircleMember(
                    circleId = circleId,
                    userId = friendUserId,
                    displayName = friendDisplayName,
                    isOwner = false,
                    joinedAtMillis = nowMillis,
                ),
            )
        }
        if (plantList.none { it.id == plant.id }) {
            plantList.add(plant)
        }
        circlePlantLinks.removeAll { it.circleId == circleId && it.plantId == plant.id }
        circlePlantLinks.add(
            StoredCirclePlantLink(
                circleId = circleId,
                plantId = plant.id,
                ownerUserId = friendUserId,
                sharedAtMillis = nowMillis,
            ),
        )
    }

    fun getCircleMessages(
        circleId: String,
        limit: Int = 100,
        userId: String = getCurrentUserId(),
    ): List<CircleMessage> =
        circleMessages
            .filter { it.circleId == circleId }
            .sortedWith(compareBy<StoredCircleMessage> { it.createdAtMillis }.thenBy { it.id })
            .takeLast(limit.coerceAtLeast(1))
            .map { it.toDomain(userId) }

    fun sendCircleMessage(
        circleId: String,
        body: String,
        plantId: String? = null,
        plantName: String = "",
        nowMillis: Long = System.currentTimeMillis(),
        senderUserId: String = getCurrentUserId(),
        senderDisplayNameOverride: String? = null,
    ): CircleMessage {
        if (circleList.none { it.id == circleId }) {
            throw IllegalArgumentException("Garden Circle could not be found.")
        }
        val member = circleMembers.firstOrNull { it.circleId == circleId && it.userId == senderUserId }
        val resolvedName = senderDisplayNameOverride?.takeIf { it.isNotBlank() }
            ?: member?.displayName
            ?: getSuggestedDisplayName()
        val stored = StoredCircleMessage(
            id = UUID.randomUUID().toString(),
            circleId = circleId,
            senderUserId = senderUserId,
            senderDisplayName = GardenCircleValidator.sanitizeDisplayName(resolvedName),
            body = body,
            plantId = plantId?.trim()?.takeIf { it.isNotBlank() },
            plantName = CircleChatValidator.sanitizePlantName(plantName),
            createdAtMillis = nowMillis,
        )
        circleMessages.add(stored)
        val domainForCurrent = stored.toDomain(getCurrentUserId())
        circleChatEvents.tryEmit(circleId to CircleChatRealtimeEvent.MessageInserted(domainForCurrent))
        return stored.toDomain(senderUserId)
    }

    fun deleteCircleMessage(
        circleId: String,
        messageId: String,
        requesterUserId: String = getCurrentUserId(),
    ) {
        val target = circleMessages.firstOrNull { it.id == messageId && it.circleId == circleId } ?: return
        if (target.senderUserId != requesterUserId) {
            throw IllegalStateException("You can only delete your own messages.")
        }
        circleMessages.removeAll { it.id == messageId }
        circleChatEvents.tryEmit(circleId to CircleChatRealtimeEvent.MessageDeleted(messageId))
    }

    fun observeCircleMessages(circleId: String): Flow<CircleChatRealtimeEvent> =
        circleChatEvents
            .filter { (targetCircleId, _) -> targetCircleId == circleId }
            .map { (_, event) ->
                when (event) {
                    is CircleChatRealtimeEvent.MessageInserted -> {
                        val currentUser = getCurrentUserId()
                        event.copy(
                            message = event.message.copy(isMine = event.message.senderUserId == currentUser),
                        )
                    }
                    is CircleChatRealtimeEvent.MessageDeleted -> event
                }
            }

    fun clear() {
        userList.clear()
        plantList.clear()
        plantPhotoList.clear()
        circleList.clear()
        circleMembers.clear()
        circlePlantLinks.clear()
        circleMessages.clear()
        activeSession = false
        currentUserEmail = ""
    }

    private fun StoredCircleMessage.toDomain(currentUserId: String): CircleMessage = CircleMessage(
        id = id,
        circleId = circleId,
        senderUserId = senderUserId,
        senderDisplayName = senderDisplayName,
        body = body,
        plantId = plantId,
        plantName = plantName,
        createdAtMillis = createdAtMillis,
        isMine = senderUserId == currentUserId,
    )

    private fun toGardenCircle(circle: StoredCircle, userId: String): GardenCircle = GardenCircle(
        id = circle.id,
        name = circle.name,
        inviteCode = circle.inviteCode,
        ownerUserId = circle.ownerUserId,
        isCurrentUserOwner = circle.ownerUserId == userId,
        memberCount = circleMembers.count { it.circleId == circle.id },
        sharedPlantCount = circlePlantLinks.count { it.circleId == circle.id },
        createdAtMillis = circle.createdAtMillis,
    )

    private fun normalizeEmail(email: String): String = email.trim().lowercase()
}
