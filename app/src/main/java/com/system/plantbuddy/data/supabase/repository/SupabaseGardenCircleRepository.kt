package com.system.plantbuddy.data.supabase.repository

import com.system.plantbuddy.data.local.LocalGardenCircleCache
import com.system.plantbuddy.data.local.LocalPlantJournalCache
import com.system.plantbuddy.data.model.CircleFeedData
import com.system.plantbuddy.data.model.CircleMember
import com.system.plantbuddy.data.model.GardenCircle
import com.system.plantbuddy.data.model.PlantPhoto
import com.system.plantbuddy.data.model.SharedCirclePlant
import com.system.plantbuddy.data.repository.GardenCircleRepository
import com.system.plantbuddy.data.repository.SessionExpiredException
import com.system.plantbuddy.data.supabase.SupabaseClientProvider
import com.system.plantbuddy.data.supabase.dto.CircleMemberDto
import com.system.plantbuddy.data.supabase.dto.CirclePlantLinkDto
import com.system.plantbuddy.data.supabase.dto.GardenCircleDto
import com.system.plantbuddy.data.supabase.dto.PlantDto
import com.system.plantbuddy.data.supabase.dto.PlantPhotoDto
import com.system.plantbuddy.data.supabase.dto.RenameCircleUpdateDto
import com.system.plantbuddy.domain.formatter.GrowthTimelineFormatter
import com.system.plantbuddy.domain.validator.GardenCircleValidator
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.UUID

/**
 * Supabase-backed repository for Shared Garden Circles using SECURITY DEFINER RPCs
 * (`create_garden_circle`, `join_garden_circle`, `leave_garden_circle`) and strict RLS.
 * Falls back gracefully to [LocalGardenCircleCache] if the SQL migration has not yet been applied.
 */
class SupabaseGardenCircleRepository(
    private val client: SupabaseClient = SupabaseClientProvider.client,
) : GardenCircleRepository {

    private suspend fun requireUserId(): String {
        client.auth.awaitInitialization()
        return client.auth.currentUserOrNull()?.id ?: throw SessionExpiredException()
    }

    override suspend fun getMyCircles(): List<GardenCircle> = withContext(Dispatchers.IO) {
        val userId = requireUserId()
        try {
            val myMemberships = client.from(TABLE_MEMBERS)
                .select {
                    filter {
                        eq("user_id", userId)
                    }
                }
                .decodeList<CircleMemberDto>()
            val circleIds = myMemberships.map { it.circleId }.distinct()
            if (circleIds.isEmpty()) {
                return@withContext emptyList()
            }

            val circles = client.from(TABLE_CIRCLES)
                .select {
                    filter {
                        isIn("id", circleIds)
                    }
                }
                .decodeList<GardenCircleDto>()
            val allMembers = client.from(TABLE_MEMBERS)
                .select {
                    filter {
                        isIn("circle_id", circleIds)
                    }
                }
                .decodeList<CircleMemberDto>()
            val allLinks = client.from(TABLE_CIRCLE_PLANTS)
                .select {
                    filter {
                        isIn("circle_id", circleIds)
                    }
                }
                .decodeList<CirclePlantLinkDto>()

            val membersByCircle = allMembers.groupBy { it.circleId }
            val linksByCircle = allLinks.groupBy { it.circleId }

            circles
                .sortedByDescending { it.createdAtMillis }
                .map { dto ->
                    dto.toDomain(
                        currentUserId = userId,
                        memberCount = membersByCircle[dto.id]?.size ?: 1,
                        sharedPlantCount = linksByCircle[dto.id]?.size ?: 0,
                    )
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SessionExpiredException) {
            throw e
        } catch (e: Exception) {
            if (isCircleSchemaMissing(e)) {
                LocalGardenCircleCache.getMyCircles(userId)
            } else {
                throw e
            }
        }
    }

    override suspend fun createCircle(
        name: String,
        displayName: String,
        nowMillis: Long,
    ): GardenCircle = withContext(Dispatchers.IO) {
        val userId = requireUserId()
        val circleId = UUID.randomUUID().toString()
        val sanitizedDisplay = GardenCircleValidator.sanitizeDisplayName(displayName)
        var lastError: Exception? = null

        repeat(MAX_CODE_RETRIES) {
            val inviteCode = GardenCircleValidator.generateInviteCode()
            try {
                val created = client.postgrest.rpc(
                    function = RPC_CREATE_CIRCLE,
                    parameters = buildJsonObject {
                        put("p_circle_id", circleId)
                        put("p_name", name)
                        put("p_invite_code", inviteCode)
                        put("p_display_name", sanitizedDisplay)
                        put("p_now_millis", nowMillis)
                    },
                ).decodeSingle<GardenCircleDto>()
                return@withContext created.toDomain(
                    currentUserId = userId,
                    memberCount = 1,
                    sharedPlantCount = 0,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: SessionExpiredException) {
                throw e
            } catch (e: Exception) {
                if (isCircleSchemaMissing(e)) {
                    return@withContext LocalGardenCircleCache.createCircle(
                        name = name,
                        displayName = sanitizedDisplay,
                        userId = userId,
                        nowMillis = nowMillis,
                        circleId = circleId,
                        inviteCode = inviteCode,
                    )
                }
                val isDuplicateCode = e.message?.contains("duplicate", ignoreCase = true) == true ||
                    e.message?.contains("23505", ignoreCase = true) == true
                if (!isDuplicateCode) throw e
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("Could not generate a unique invite code.")
    }

    override suspend fun joinCircleByCode(
        inviteCode: String,
        displayName: String,
        nowMillis: Long,
    ): GardenCircle = withContext(Dispatchers.IO) {
        val userId = requireUserId()
        val normalized = GardenCircleValidator.normalizeInviteCode(inviteCode)
        val sanitizedDisplay = GardenCircleValidator.sanitizeDisplayName(displayName)
        try {
            val joined = client.postgrest.rpc(
                function = RPC_JOIN_CIRCLE,
                parameters = buildJsonObject {
                    put("p_invite_code", normalized)
                    put("p_display_name", sanitizedDisplay)
                    put("p_now_millis", nowMillis)
                },
            ).decodeSingle<GardenCircleDto>()
            joined.toDomain(currentUserId = userId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SessionExpiredException) {
            throw e
        } catch (e: Exception) {
            if (isCircleSchemaMissing(e)) {
                LocalGardenCircleCache.joinCircleByCode(
                    inviteCode = normalized,
                    displayName = sanitizedDisplay,
                    userId = userId,
                    nowMillis = nowMillis,
                )
            } else {
                val msg = e.message.orEmpty()
                if (msg.contains("Invalid invite code", ignoreCase = true)) {
                    throw IllegalArgumentException("No Garden Circle found for code $normalized.")
                }
                throw e
            }
        }
    }

    override suspend fun renameCircle(circleId: String, newName: String): GardenCircle =
        withContext(Dispatchers.IO) {
            require(GardenCircleValidator.isValidCircleId(circleId)) { "Invalid circle identifier." }
            val userId = requireUserId()
            try {
                client.from(TABLE_CIRCLES)
                    .update(RenameCircleUpdateDto(name = newName)) {
                        filter {
                            eq("id", circleId)
                            eq("owner_user_id", userId)
                        }
                    }
                val updated = client.from(TABLE_CIRCLES)
                    .select {
                        filter {
                            eq("id", circleId)
                        }
                    }
                    .decodeSingle<GardenCircleDto>()
                updated.toDomain(currentUserId = userId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SessionExpiredException) {
                throw e
            } catch (e: Exception) {
                if (isCircleSchemaMissing(e)) {
                    LocalGardenCircleCache.renameCircle(circleId = circleId, newName = newName, userId = userId)
                } else {
                    throw e
                }
            }
        }

    override suspend fun leaveCircle(circleId: String) {
        withContext(Dispatchers.IO) {
            if (!GardenCircleValidator.isValidCircleId(circleId)) return@withContext
            val userId = requireUserId()
            try {
                client.postgrest.rpc(
                    function = RPC_LEAVE_CIRCLE,
                    parameters = buildJsonObject {
                        put("p_circle_id", circleId)
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: SessionExpiredException) {
                throw e
            } catch (e: Exception) {
                if (isCircleSchemaMissing(e)) {
                    LocalGardenCircleCache.leaveCircle(circleId = circleId, userId = userId)
                } else {
                    throw e
                }
            }
        }
    }

    override suspend fun deleteCircle(circleId: String) {
        withContext(Dispatchers.IO) {
            if (!GardenCircleValidator.isValidCircleId(circleId)) return@withContext
            val userId = requireUserId()
            try {
                client.from(TABLE_CIRCLES).delete {
                    filter {
                        eq("id", circleId)
                        eq("owner_user_id", userId)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SessionExpiredException) {
                throw e
            } catch (e: Exception) {
                if (isCircleSchemaMissing(e)) {
                    LocalGardenCircleCache.deleteCircle(circleId = circleId, userId = userId)
                } else {
                    throw e
                }
            }
        }
    }

    override suspend fun getCircleFeed(circleId: String, nowMillis: Long): CircleFeedData? =
        withContext(Dispatchers.IO) {
            if (!GardenCircleValidator.isValidCircleId(circleId)) return@withContext null
            val userId = requireUserId()
            try {
                val circleDto = client.from(TABLE_CIRCLES)
                    .select {
                        filter {
                            eq("id", circleId)
                        }
                    }
                    .decodeSingleOrNull<GardenCircleDto>()
                    ?: return@withContext null

                val members = client.from(TABLE_MEMBERS)
                    .select {
                        filter {
                            eq("circle_id", circleId)
                        }
                    }
                    .decodeList<CircleMemberDto>()
                    .map { it.toDomain() }
                    .sortedWith(compareByDescending<CircleMember> { it.isOwner }.thenBy { it.displayName.lowercase() })

                val links = client.from(TABLE_CIRCLE_PLANTS)
                    .select {
                        filter {
                            eq("circle_id", circleId)
                        }
                    }
                    .decodeList<CirclePlantLinkDto>()

                val plantIds = links.map { it.plantId }.distinct()
                val plantDtos = if (plantIds.isNotEmpty()) {
                    client.from(TABLE_PLANTS)
                        .select {
                            filter {
                                isIn("id", plantIds)
                            }
                        }
                        .decodeList<PlantDto>()
                } else {
                    emptyList()
                }
                val photosByPlant: Map<String, List<PlantPhoto>> = if (plantIds.isNotEmpty()) {
                    try {
                        client.from(TABLE_PLANT_PHOTOS)
                            .select {
                                filter {
                                    isIn("plant_id", plantIds)
                                }
                            }
                            .decodeList<PlantPhotoDto>()
                            .map { it.toDomain() }
                            .groupBy { it.plantId }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: SessionExpiredException) {
                        throw e
                    } catch (_: Exception) {
                        emptyMap()
                    }
                } else {
                    emptyMap()
                }

                val nameByUser = members.associate { it.userId to it.displayName }
                val plantsById = plantDtos.associate { dto ->
                    val domain = if (dto.userId == userId) {
                        LocalPlantJournalCache.mergeMetaIfMissing(
                            plant = dto.toDomain(),
                            hasExplicitJournalFields = dto.hasExplicitJournalFields(),
                        )
                    } else {
                        dto.toDomain()
                    }
                    dto.id to domain
                }

                val sharedPlants = links.mapNotNull { link ->
                    val plant = plantsById[link.plantId] ?: return@mapNotNull null
                    val photos = photosByPlant[plant.id].orEmpty().ifEmpty {
                        if (link.ownerUserId == userId) {
                            LocalPlantJournalCache.getPhotosForPlant(plant.id)
                        } else {
                            emptyList()
                        }
                    }
                    SharedCirclePlant(
                        circleId = circleId,
                        plant = plant,
                        ownerUserId = link.ownerUserId,
                        ownerDisplayName = nameByUser[link.ownerUserId] ?: GardenCircleValidator.DEFAULT_DISPLAY_NAME,
                        isOwnedByCurrentUser = link.ownerUserId == userId,
                        timelineSummary = GrowthTimelineFormatter.buildTimelineSummary(plant, photos, nowMillis),
                    )
                }.sortedWith(compareBy<SharedCirclePlant> { it.isOwnedByCurrentUser }.thenBy { it.plant.name.lowercase() })

                val mySharedIds = links
                    .filter { it.ownerUserId == userId }
                    .mapTo(mutableSetOf()) { it.plantId }

                CircleFeedData(
                    circle = circleDto.toDomain(
                        currentUserId = userId,
                        memberCount = members.size,
                        sharedPlantCount = sharedPlants.size,
                    ),
                    members = members,
                    sharedPlants = sharedPlants,
                    mySharedPlantIds = mySharedIds,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: SessionExpiredException) {
                throw e
            } catch (e: Exception) {
                if (isCircleSchemaMissing(e)) {
                    val myPlants = SupabasePlantRepository(client).getPlants()
                    val myPhotos = LocalPlantJournalCache.getAllPhotos().groupBy { it.plantId }
                    LocalGardenCircleCache.getCircleFeed(
                        circleId = circleId,
                        userId = userId,
                        myPlants = myPlants,
                        myPhotosByPlant = myPhotos,
                        nowMillis = nowMillis,
                    )
                } else {
                    throw e
                }
            }
        }

    override suspend fun setMySharedPlants(
        circleId: String,
        plantIds: Set<String>,
        nowMillis: Long,
    ) {
        withContext(Dispatchers.IO) {
            if (!GardenCircleValidator.isValidCircleId(circleId)) return@withContext
            val userId = requireUserId()
            try {
                val existing = client.from(TABLE_CIRCLE_PLANTS)
                    .select {
                        filter {
                            eq("circle_id", circleId)
                            eq("owner_user_id", userId)
                        }
                    }
                    .decodeList<CirclePlantLinkDto>()
                    .mapTo(mutableSetOf()) { it.plantId }

                val toRemove = existing - plantIds
                val toAdd = plantIds - existing

                toRemove.forEach { plantId ->
                    client.from(TABLE_CIRCLE_PLANTS).delete {
                        filter {
                            eq("circle_id", circleId)
                            eq("plant_id", plantId)
                            eq("owner_user_id", userId)
                        }
                    }
                }
                toAdd.forEach { plantId ->
                    client.from(TABLE_CIRCLE_PLANTS).insert(
                        CirclePlantLinkDto(
                            circleId = circleId,
                            plantId = plantId,
                            ownerUserId = userId,
                            sharedAtMillis = nowMillis,
                        ),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SessionExpiredException) {
                throw e
            } catch (e: Exception) {
                if (isCircleSchemaMissing(e)) {
                    LocalGardenCircleCache.setMySharedPlants(
                        circleId = circleId,
                        plantIds = plantIds,
                        userId = userId,
                        nowMillis = nowMillis,
                    )
                } else {
                    throw e
                }
            }
        }
    }

    companion object {
        private const val TABLE_CIRCLES = "garden_circles"
        private const val TABLE_MEMBERS = "garden_circle_members"
        private const val TABLE_CIRCLE_PLANTS = "garden_circle_plants"
        private const val TABLE_PLANTS = "plants"
        private const val TABLE_PLANT_PHOTOS = "plant_photos"
        private const val RPC_CREATE_CIRCLE = "create_garden_circle"
        private const val RPC_JOIN_CIRCLE = "join_garden_circle"
        private const val RPC_LEAVE_CIRCLE = "leave_garden_circle"
        private const val MAX_CODE_RETRIES = 5

        private fun isCircleSchemaMissing(error: Exception): Boolean {
            val message = error.message?.lowercase().orEmpty()
            return SupabasePlantRepository.isSchemaMismatchError(error) ||
                message.contains("pgrst202") ||
                message.contains("42p01") ||
                message.contains("42883") ||
                message.contains("could not find the function")
        }
    }
}
