package com.system.plantbuddy.data.supabase.repository

import com.system.plantbuddy.data.local.LocalPlantJournalCache
import com.system.plantbuddy.data.model.PlantPhoto
import com.system.plantbuddy.data.repository.PlantJournalRepository
import com.system.plantbuddy.data.repository.SessionExpiredException
import com.system.plantbuddy.data.supabase.SupabaseClientProvider
import com.system.plantbuddy.data.supabase.dto.PlantPhotoDto
import com.system.plantbuddy.domain.validator.PlantIntervalValidator
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Supabase-backed repository for Growth Timeline snapshots with automatic mirroring
 * and pre-migration fallback to [LocalPlantJournalCache].
 */
class SupabasePlantJournalRepository(
    private val client: SupabaseClient = SupabaseClientProvider.client,
) : PlantJournalRepository {

    private suspend fun requireUserId(): String {
        client.auth.awaitInitialization()
        return client.auth.currentUserOrNull()?.id
            ?: throw SessionExpiredException()
    }

    override suspend fun getPhotosForPlant(plantId: String): List<PlantPhoto> =
        withContext(Dispatchers.IO) {
            if (!PlantIntervalValidator.isValidPlantId(plantId)) return@withContext emptyList()
            val userId = requireUserId()
            try {
                val remote = client.from(TABLE_PLANT_PHOTOS)
                    .select {
                        filter {
                            eq("user_id", userId)
                            eq("plant_id", plantId)
                        }
                    }
                    .decodeList<PlantPhotoDto>()
                    .map { dto -> dto.toDomain() }
                    .sortedWith(compareBy<PlantPhoto> { it.takenAtMillis }.thenBy { it.id })
                LocalPlantJournalCache.replacePhotosForPlant(plantId, remote)
                remote
            } catch (e: CancellationException) {
                throw e
            } catch (e: SessionExpiredException) {
                throw e
            } catch (_: Exception) {
                LocalPlantJournalCache.getPhotosForPlant(plantId)
            }
        }

    /**
     * Fetches shared growth snapshots for a friend's plant via Supabase RLS without
     * polluting the current user's [LocalPlantJournalCache].
     */
    override suspend fun getSharedPhotosForPlant(plantId: String): List<PlantPhoto> =
        withContext(Dispatchers.IO) {
            if (!PlantIntervalValidator.isValidPlantId(plantId)) return@withContext emptyList()
            requireUserId()
            try {
                client.from(TABLE_PLANT_PHOTOS)
                    .select {
                        filter {
                            eq("plant_id", plantId)
                        }
                    }
                    .decodeList<PlantPhotoDto>()
                    .map { dto -> dto.toDomain() }
                    .sortedWith(compareBy<PlantPhoto> { it.takenAtMillis }.thenBy { it.id })
            } catch (e: CancellationException) {
                throw e
            } catch (e: SessionExpiredException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }

    override suspend fun getAllPhotos(): List<PlantPhoto> =
        withContext(Dispatchers.IO) {
            val userId = requireUserId()
            try {
                val remote = client.from(TABLE_PLANT_PHOTOS)
                    .select {
                        filter {
                            eq("user_id", userId)
                        }
                    }
                    .decodeList<PlantPhotoDto>()
                    .map { dto -> dto.toDomain() }
                    .sortedWith(compareBy<PlantPhoto> { it.takenAtMillis }.thenBy { it.id })
                LocalPlantJournalCache.replaceAllPhotos(remote)
                remote
            } catch (e: CancellationException) {
                throw e
            } catch (e: SessionExpiredException) {
                throw e
            } catch (_: Exception) {
                LocalPlantJournalCache.getAllPhotos()
            }
        }

    override suspend fun addPhoto(photo: PlantPhoto) {
        withContext(Dispatchers.IO) {
            val userId = requireUserId()
            LocalPlantJournalCache.upsertPhoto(photo)
            try {
                client.from(TABLE_PLANT_PHOTOS).insert(PlantPhotoDto.fromDomain(photo, userId))
            } catch (e: CancellationException) {
                throw e
            } catch (e: SessionExpiredException) {
                throw e
            } catch (e: Exception) {
                if (!SupabasePlantRepository.isSchemaMismatchError(e)) {
                    throw e
                }
            }
        }
    }

    override suspend fun deletePhoto(photoId: String) {
        withContext(Dispatchers.IO) {
            if (!PlantIntervalValidator.isValidPlantId(photoId)) return@withContext
            val userId = requireUserId()
            LocalPlantJournalCache.deletePhoto(photoId)
            try {
                client.from(TABLE_PLANT_PHOTOS).delete {
                    filter {
                        eq("id", photoId)
                        eq("user_id", userId)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SessionExpiredException) {
                throw e
            } catch (e: Exception) {
                if (!SupabasePlantRepository.isSchemaMismatchError(e)) {
                    throw e
                }
            }
        }
    }

    override suspend fun deletePhotosForPlant(plantId: String) {
        withContext(Dispatchers.IO) {
            if (!PlantIntervalValidator.isValidPlantId(plantId)) return@withContext
            val userId = requireUserId()
            LocalPlantJournalCache.deletePhotosForPlant(plantId)
            try {
                client.from(TABLE_PLANT_PHOTOS).delete {
                    filter {
                        eq("plant_id", plantId)
                        eq("user_id", userId)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SessionExpiredException) {
                throw e
            } catch (e: Exception) {
                if (!SupabasePlantRepository.isSchemaMismatchError(e)) {
                    throw e
                }
            }
        }
    }

    companion object {
        private const val TABLE_PLANT_PHOTOS = "plant_photos"
    }
}
