package com.system.plantbuddy.data.local

import android.content.Context
import android.content.SharedPreferences
import com.system.plantbuddy.data.model.CircleFeedData
import com.system.plantbuddy.data.model.CircleMember
import com.system.plantbuddy.data.model.GardenCircle
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.data.model.PlantPhoto
import com.system.plantbuddy.data.model.SharedCirclePlant
import com.system.plantbuddy.domain.validator.GardenCircleValidator
import com.system.plantbuddy.domain.formatter.GrowthTimelineFormatter
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
private data class CachedCircle(
    val id: String,
    val name: String,
    val inviteCode: String,
    val ownerUserId: String,
    val createdAtMillis: Long,
)

@Serializable
private data class CachedCircleMember(
    val circleId: String,
    val userId: String,
    val displayName: String,
    val isOwner: Boolean,
    val joinedAtMillis: Long,
)

@Serializable
private data class CachedCirclePlantLink(
    val circleId: String,
    val plantId: String,
    val ownerUserId: String,
    val sharedAtMillis: Long,
)

@Serializable
private data class CachedCircleState(
    val circles: List<CachedCircle> = emptyList(),
    val members: List<CachedCircleMember> = emptyList(),
    val plantLinks: List<CachedCirclePlantLink> = emptyList(),
)

/**
 * Thread-safe local cache & pre-migration fallback for Shared Garden Circles.
 * Lets users create, rename, and share plants inside Circles even before
 * `20261222_shared_garden_circles.sql` is executed in Supabase.
 */
object LocalGardenCircleCache {

    private const val PREFS_NAME = "garden_circles_local_cache"
    private const val KEY_STATE = "circle_state_json"

    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var prefs: SharedPreferences? = null
    private var cachedState: CachedCircleState? = null

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(lock) {
            if (prefs == null) {
                prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            }
        }
    }

    fun getMyCircles(userId: String): List<GardenCircle> {
        return synchronized(lock) {
            val state = loadState()
            val memberIds = state.members
                .filter { it.userId == userId }
                .mapTo(mutableSetOf()) { it.circleId }
            state.circles
                .filter { it.id in memberIds }
                .sortedByDescending { it.createdAtMillis }
                .map { circle -> toDomainCircle(circle, state, userId) }
        }
    }

    fun createCircle(
        name: String,
        displayName: String,
        userId: String,
        nowMillis: Long,
        circleId: String = UUID.randomUUID().toString(),
        inviteCode: String = GardenCircleValidator.generateInviteCode(),
    ): GardenCircle {
        return synchronized(lock) {
            val state = loadState()
            val created = CachedCircle(
                id = circleId,
                name = name,
                inviteCode = GardenCircleValidator.normalizeInviteCode(inviteCode),
                ownerUserId = userId,
                createdAtMillis = nowMillis,
            )
            val member = CachedCircleMember(
                circleId = created.id,
                userId = userId,
                displayName = GardenCircleValidator.sanitizeDisplayName(displayName),
                isOwner = true,
                joinedAtMillis = nowMillis,
            )
            val next = state.copy(
                circles = state.circles.filterNot { it.id == created.id } + created,
                members = state.members.filterNot { it.circleId == created.id && it.userId == userId } + member,
            )
            saveState(next)
            toDomainCircle(created, next, userId)
        }
    }

    fun joinCircleByCode(
        inviteCode: String,
        displayName: String,
        userId: String,
        nowMillis: Long,
    ): GardenCircle {
        return synchronized(lock) {
            val normalized = GardenCircleValidator.normalizeInviteCode(inviteCode)
            val state = loadState()
            val circle = state.circles.firstOrNull { it.inviteCode.equals(normalized, ignoreCase = true) }
                ?: throw IllegalArgumentException("Circle not found for code $normalized. Run the Supabase Circles migration to join friends online.")
            val member = CachedCircleMember(
                circleId = circle.id,
                userId = userId,
                displayName = GardenCircleValidator.sanitizeDisplayName(displayName),
                isOwner = circle.ownerUserId == userId,
                joinedAtMillis = nowMillis,
            )
            val next = state.copy(
                members = state.members.filterNot { it.circleId == circle.id && it.userId == userId } + member,
            )
            saveState(next)
            toDomainCircle(circle, next, userId)
        }
    }

    fun renameCircle(circleId: String, newName: String, userId: String): GardenCircle {
        return synchronized(lock) {
            val state = loadState()
            val existing = state.circles.firstOrNull { it.id == circleId }
                ?: throw IllegalArgumentException("Circle not found.")
            if (existing.ownerUserId != userId) {
                throw IllegalStateException("Only the circle owner can rename this circle.")
            }
            val updated = existing.copy(name = newName)
            val next = state.copy(
                circles = state.circles.map { if (it.id == circleId) updated else it },
            )
            saveState(next)
            toDomainCircle(updated, next, userId)
        }
    }

    fun leaveCircle(circleId: String, userId: String) {
        synchronized(lock) {
            val state = loadState()
            val next = state.copy(
                members = state.members.filterNot { it.circleId == circleId && it.userId == userId && !it.isOwner },
                plantLinks = state.plantLinks.filterNot { it.circleId == circleId && it.ownerUserId == userId },
            )
            saveState(next)
        }
    }

    fun deleteCircle(circleId: String, userId: String) {
        synchronized(lock) {
            val state = loadState()
            val target = state.circles.firstOrNull { it.id == circleId } ?: return@synchronized
            if (target.ownerUserId != userId) {
                throw IllegalStateException("Only the circle owner can delete this circle.")
            }
            val next = state.copy(
                circles = state.circles.filterNot { it.id == circleId },
                members = state.members.filterNot { it.circleId == circleId },
                plantLinks = state.plantLinks.filterNot { it.circleId == circleId },
            )
            saveState(next)
        }
    }

    fun setMySharedPlants(circleId: String, plantIds: Set<String>, userId: String, nowMillis: Long) {
        synchronized(lock) {
            val state = loadState()
            val retained = state.plantLinks.filterNot { it.circleId == circleId && it.ownerUserId == userId }
            val added = plantIds.map { plantId ->
                CachedCirclePlantLink(
                    circleId = circleId,
                    plantId = plantId,
                    ownerUserId = userId,
                    sharedAtMillis = nowMillis,
                )
            }
            saveState(state.copy(plantLinks = retained + added))
        }
    }

    fun getCircleFeed(
        circleId: String,
        userId: String,
        myPlants: List<Plant>,
        myPhotosByPlant: Map<String, List<PlantPhoto>>,
        nowMillis: Long,
    ): CircleFeedData? {
        return synchronized(lock) {
            val state = loadState()
            val circle = state.circles.firstOrNull { it.id == circleId } ?: return@synchronized null
            val members = state.members
                .filter { it.circleId == circleId }
                .map {
                    CircleMember(
                        circleId = it.circleId,
                        userId = it.userId,
                        displayName = it.displayName,
                        isOwner = it.isOwner,
                        joinedAtMillis = it.joinedAtMillis,
                    )
                }
                .sortedWith(compareByDescending<CircleMember> { it.isOwner }.thenBy { it.displayName.lowercase() })
            val nameByUser = members.associate { it.userId to it.displayName }
            val plantsById = myPlants.associateBy { it.id }
            val links = state.plantLinks.filter { it.circleId == circleId }
            val sharedPlants = links.mapNotNull { link ->
                val plant = plantsById[link.plantId] ?: return@mapNotNull null
                val photos = myPhotosByPlant[plant.id].orEmpty()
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
            CircleFeedData(
                circle = toDomainCircle(circle, state, userId),
                members = members,
                sharedPlants = sharedPlants,
                mySharedPlantIds = mySharedIds,
            )
        }
    }

    private fun toDomainCircle(
        circle: CachedCircle,
        state: CachedCircleState,
        userId: String,
    ): GardenCircle = GardenCircle(
        id = circle.id,
        name = circle.name,
        inviteCode = circle.inviteCode,
        ownerUserId = circle.ownerUserId,
        isCurrentUserOwner = circle.ownerUserId == userId,
        memberCount = state.members.count { it.circleId == circle.id },
        sharedPlantCount = state.plantLinks.count { it.circleId == circle.id },
        createdAtMillis = circle.createdAtMillis,
    )

    private fun loadState(): CachedCircleState {
        val sp = prefs ?: return CachedCircleState()
        cachedState?.let { return it }
        val raw = sp.getString(KEY_STATE, null)
        val decoded = if (raw.isNullOrBlank()) {
            CachedCircleState()
        } else {
            try {
                json.decodeFromString<CachedCircleState>(raw)
            } catch (_: Exception) {
                CachedCircleState()
            }
        }
        cachedState = decoded
        return decoded
    }

    private fun saveState(state: CachedCircleState) {
        val sp = prefs ?: return
        cachedState = state
        sp.edit().putString(KEY_STATE, json.encodeToString(state)).apply()
    }
}
