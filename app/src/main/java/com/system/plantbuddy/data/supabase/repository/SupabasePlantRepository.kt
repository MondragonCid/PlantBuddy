package com.system.plantbuddy.data.supabase.repository

import com.system.plantbuddy.data.local.LocalPlantJournalCache
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.data.repository.PlantRepository
import com.system.plantbuddy.data.repository.SessionExpiredException
import com.system.plantbuddy.data.supabase.SupabaseClientProvider
import com.system.plantbuddy.data.supabase.dto.LegacyPlantDto
import com.system.plantbuddy.data.supabase.dto.PlantDto
import com.system.plantbuddy.data.supabase.dto.PreSoilPlantDto
import com.system.plantbuddy.data.supabase.requireAuthenticatedUserId
import com.system.plantbuddy.domain.validator.PlantIntervalValidator
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SupabasePlantRepository(
    private val client: SupabaseClient = SupabaseClientProvider.client,
) : PlantRepository {

    override suspend fun getPlants(): List<Plant> = withContext(Dispatchers.IO) {
        val userId = client.requireAuthenticatedUserId()
        val dtos = client.from(TABLE_PLANTS)
            .select {
                filter {
                    eq("user_id", userId)
                }
            }
            .decodeList<PlantDto>()
        LocalPlantJournalCache.mergeAllPlantMeta(
            dtos.map { dto ->
                Triple(dto.toDomain(), dto.hasExplicitJournalFields(), dto.hasExplicitSoilPreference())
            },
        )
    }

    /**
     * Fetches a single plant scoped to both [plantId] and the authenticated user's ID.
     */
    override suspend fun getPlantById(plantId: String): Plant? = withContext(Dispatchers.IO) {
        if (!PlantIntervalValidator.isValidPlantId(plantId)) return@withContext null
        val userId = client.requireAuthenticatedUserId()
        val dto = client.from(TABLE_PLANTS)
            .select {
                filter {
                    eq("id", plantId)
                    eq("user_id", userId)
                }
            }
            .decodeSingleOrNull<PlantDto>()
            ?: return@withContext null
        LocalPlantJournalCache.mergeMetaIfMissing(
            plant = dto.toDomain(),
            hasExplicitJournalFields = dto.hasExplicitJournalFields(),
            hasExplicitSoilPreference = dto.hasExplicitSoilPreference(),
        )
    }

    /**
     * Fetches a shared plant strictly via Supabase RLS cross-member SELECT policy
     * without requiring ownership by the current user.
     */
    override suspend fun getSharedPlantById(plantId: String): Plant? = withContext(Dispatchers.IO) {
        if (!PlantIntervalValidator.isValidPlantId(plantId)) return@withContext null
        client.requireAuthenticatedUserId()
        client.from(TABLE_PLANTS)
            .select {
                filter {
                    eq("id", plantId)
                }
            }
            .decodeSingleOrNull<PlantDto>()
            ?.toDomain()
    }

    override suspend fun addPlant(plant: Plant) {
        withContext(Dispatchers.IO) {
            val userId = client.requireAuthenticatedUserId()
            val dto = PlantDto.fromDomain(plant, userId)
            try {
                client.from(TABLE_PLANTS).insert(dto)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SessionExpiredException) {
                throw e
            } catch (e: Exception) {
                if (isSchemaMismatchError(e)) {
                    try {
                        client.from(TABLE_PLANTS).insert(PreSoilPlantDto.fromDomain(plant, userId))
                    } catch (e2: CancellationException) {
                        throw e2
                    } catch (e2: SessionExpiredException) {
                        throw e2
                    } catch (e2: Exception) {
                        if (isSchemaMismatchError(e2)) {
                            client.from(TABLE_PLANTS).insert(LegacyPlantDto.fromDomain(plant, userId))
                        } else {
                            throw e2
                        }
                    }
                } else {
                    throw e
                }
            }
            LocalPlantJournalCache.putMeta(plant)
        }
    }

    override suspend fun updatePlant(plant: Plant) {
        withContext(Dispatchers.IO) {
            val userId = client.requireAuthenticatedUserId()
            val dto = PlantDto.fromDomain(plant, userId)
            try {
                client.from(TABLE_PLANTS).update(dto) {
                    filter {
                        eq("id", plant.id)
                        eq("user_id", userId)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SessionExpiredException) {
                throw e
            } catch (e: Exception) {
                if (isSchemaMismatchError(e)) {
                    try {
                        client.from(TABLE_PLANTS).update(PreSoilPlantDto.fromDomain(plant, userId)) {
                            filter {
                                eq("id", plant.id)
                                eq("user_id", userId)
                            }
                        }
                    } catch (e2: CancellationException) {
                        throw e2
                    } catch (e2: SessionExpiredException) {
                        throw e2
                    } catch (e2: Exception) {
                        if (isSchemaMismatchError(e2)) {
                            client.from(TABLE_PLANTS).update(LegacyPlantDto.fromDomain(plant, userId)) {
                                filter {
                                    eq("id", plant.id)
                                    eq("user_id", userId)
                                }
                            }
                        } else {
                            throw e2
                        }
                    }
                } else {
                    throw e
                }
            }
            LocalPlantJournalCache.putMeta(plant)
        }
    }

    override suspend fun deletePlant(plantId: String) {
        withContext(Dispatchers.IO) {
            if (!PlantIntervalValidator.isValidPlantId(plantId)) return@withContext
            val userId = client.requireAuthenticatedUserId()
            client.from(TABLE_PLANTS).delete {
                filter {
                    eq("id", plantId)
                    eq("user_id", userId)
                }
            }
            LocalPlantJournalCache.removeMeta(plantId)
            LocalPlantJournalCache.deletePhotosForPlant(plantId)
        }
    }

    companion object {
        private const val TABLE_PLANTS = "plants"

        internal fun isSchemaMismatchError(error: Exception): Boolean {
            val message = error.message?.lowercase().orEmpty()
            return message.contains("pgrst204") ||
                message.contains("pgrst205") ||
                message.contains("schema cache") ||
                message.contains("does not exist") ||
                (message.contains("column") && message.contains("plants")) ||
                message.contains("could not find the table")
        }
    }
}
