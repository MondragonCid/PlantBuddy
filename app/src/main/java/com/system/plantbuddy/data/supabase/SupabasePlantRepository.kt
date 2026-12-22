package com.system.plantbuddy.data.supabase

import com.system.plantbuddy.data.PlantRepository
import com.system.plantbuddy.data.SessionExpiredException
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.domain.PlantIntervalValidator
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SupabasePlantRepository(
    private val client: SupabaseClient = SupabaseClientProvider.client,
) : PlantRepository {

    private suspend fun requireUserId(): String {
        client.auth.awaitInitialization()
        return client.auth.currentUserOrNull()?.id
            ?: throw SessionExpiredException()
    }

    override suspend fun getPlants(): List<Plant> = withContext(Dispatchers.IO) {
        val userId = requireUserId()
        client.from(TABLE_PLANTS)
            .select {
                filter {
                    eq("user_id", userId)
                }
            }
            .decodeList<PlantDto>()
            .map { dto -> dto.toDomain() }
    }

    /**
     * Fetches a single plant scoped to both [plantId] and the authenticated user's ID.
     */
    override suspend fun getPlantById(plantId: String): Plant? = withContext(Dispatchers.IO) {
        if (!PlantIntervalValidator.isValidPlantId(plantId)) return@withContext null
        val userId = requireUserId()
        client.from(TABLE_PLANTS)
            .select {
                filter {
                    eq("id", plantId)
                    eq("user_id", userId)
                }
            }
            .decodeSingleOrNull<PlantDto>()
            ?.toDomain()
    }

    override suspend fun addPlant(plant: Plant) {
        withContext(Dispatchers.IO) {
            val dto = PlantDto.fromDomain(plant, requireUserId())
            client.from(TABLE_PLANTS).insert(dto)
        }
    }

    override suspend fun updatePlant(plant: Plant) {
        withContext(Dispatchers.IO) {
            val userId = requireUserId()
            val dto = PlantDto.fromDomain(plant, userId)
            client.from(TABLE_PLANTS).update(dto) {
                filter {
                    eq("id", plant.id)
                    eq("user_id", userId)
                }
            }
        }
    }

    override suspend fun deletePlant(plantId: String) {
        withContext(Dispatchers.IO) {
            if (!PlantIntervalValidator.isValidPlantId(plantId)) return@withContext
            val userId = requireUserId()
            client.from(TABLE_PLANTS).delete {
                filter {
                    eq("id", plantId)
                    eq("user_id", userId)
                }
            }
        }
    }

    companion object {
        private const val TABLE_PLANTS = "plants"
    }
}
