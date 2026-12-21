package com.system.plantbuddy.data.supabase

import com.system.plantbuddy.data.PlantPhotoStorage
import com.system.plantbuddy.data.SessionExpiredException
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SupabasePlantPhotoStorage(
    private val client: SupabaseClient = SupabaseClientProvider.client,
) : PlantPhotoStorage {

    override val isCloudStorage: Boolean = true

    override suspend fun uploadPlantPhoto(plantId: String, jpegBytes: ByteArray): String =
        withContext(Dispatchers.IO) {
            client.auth.awaitInitialization()
            val userId = client.auth.currentUserOrNull()?.id
                ?: throw SessionExpiredException()
            val objectPath = "$userId/$plantId.jpg"
            client.storage
                .from(SupabaseClientProvider.PLANT_PHOTOS_BUCKET)
                .upload(objectPath, jpegBytes) {
                    upsert = true
                    contentType = ContentType.Image.JPEG
                }
            "${SupabaseClientProvider.STORAGE_URI_PREFIX}${SupabaseClientProvider.PLANT_PHOTOS_BUCKET}/$objectPath"
        }

    override suspend fun downloadPlantPhoto(storageRef: String): ByteArray? =
        withContext(Dispatchers.IO) {
            val ref = parseStorageRef(storageRef) ?: return@withContext null
            try {
                client.auth.awaitInitialization()
                client.storage.from(ref.bucket).downloadAuthenticated(ref.path)
            } catch (_: Exception) {
                null
            }
        }

    override suspend fun deletePlantPhoto(storageRef: String) {
        withContext(Dispatchers.IO) {
            val ref = parseStorageRef(storageRef) ?: return@withContext
            try {
                client.auth.awaitInitialization()
                client.storage.from(ref.bucket).delete(ref.path)
            } catch (_: Exception) {
                // Best-effort cleanup of deleted plant's photo.
            }
        }
    }

    data class StorageObjectRef(
        val bucket: String,
        val path: String,
    )

    companion object {
        fun parseStorageRef(storageRef: String): StorageObjectRef? {
            if (!storageRef.startsWith(SupabaseClientProvider.STORAGE_URI_PREFIX)) return null
            val remainder = storageRef.removePrefix(SupabaseClientProvider.STORAGE_URI_PREFIX)
            val slashIndex = remainder.indexOf('/')
            if ((slashIndex <= 0) || (slashIndex >= remainder.lastIndex)) return null
            return StorageObjectRef(
                bucket = remainder.substring(0, slashIndex),
                path = remainder.substring(slashIndex + 1),
            )
        }
    }
}
