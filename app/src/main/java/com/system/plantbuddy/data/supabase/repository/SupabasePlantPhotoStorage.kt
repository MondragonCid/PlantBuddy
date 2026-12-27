package com.system.plantbuddy.data.supabase.repository

import com.system.plantbuddy.data.repository.PlantPhotoStorage
import com.system.plantbuddy.data.repository.SessionExpiredException
import com.system.plantbuddy.data.supabase.SupabaseClientProvider
import com.system.plantbuddy.domain.validator.PlantIntervalValidator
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

    /**
     * Uploads a validated JPEG image to `<userId>/<plantId>.jpg` inside the private bucket.
     */
    override suspend fun uploadPlantPhoto(plantId: String, jpegBytes: ByteArray): String =
        withContext(Dispatchers.IO) {
            require(PlantIntervalValidator.isValidPlantId(plantId)) {
                "Invalid plant identifier."
            }
            uploadValidatedObject(objectFileName = "$plantId.jpg", jpegBytes = jpegBytes)
        }

    /**
     * Uploads a timeline snapshot to `<userId>/<plantId>_<photoId>.jpg` (single-segment path
     * preserving bucket security invariants).
     */
    override suspend fun uploadTimelinePhoto(
        plantId: String,
        photoId: String,
        jpegBytes: ByteArray,
    ): String = withContext(Dispatchers.IO) {
        require(PlantIntervalValidator.isValidPlantId(plantId)) {
            "Invalid plant identifier."
        }
        require(PlantIntervalValidator.isValidPlantId(photoId)) {
            "Invalid photo identifier."
        }
        uploadValidatedObject(objectFileName = "${plantId}_${photoId}.jpg", jpegBytes = jpegBytes)
    }

    private suspend fun uploadValidatedObject(
        objectFileName: String,
        jpegBytes: ByteArray,
    ): String {
        require(jpegBytes.isNotEmpty() && (jpegBytes.size <= PlantPhotoStorage.MAX_PHOTO_UPLOAD_BYTES)) {
            "Photo payload is outside the allowed size range."
        }
        client.auth.awaitInitialization()
        val userId = client.auth.currentUserOrNull()?.id
            ?: throw SessionExpiredException()
        val objectPath = "$userId/$objectFileName"
        client.storage
            .from(SupabaseClientProvider.PLANT_PHOTOS_BUCKET)
            .upload(objectPath, jpegBytes) {
                upsert = true
                contentType = ContentType.Image.JPEG
            }
        return "${SupabaseClientProvider.STORAGE_URI_PREFIX}${SupabaseClientProvider.PLANT_PHOTOS_BUCKET}/$objectPath"
    }

    /**
     * Downloads an authenticated photo only after verifying bucket membership and path safety.
     */
    override suspend fun downloadPlantPhoto(storageRef: String): ByteArray? =
        withContext(Dispatchers.IO) {
            val ref = parseValidatedStorageRef(storageRef) ?: return@withContext null
            try {
                client.auth.awaitInitialization()
                client.storage.from(ref.bucket).downloadAuthenticated(ref.path)
            } catch (_: Exception) {
                null
            }
        }

    /**
     * Best-effort delete restricted strictly to objects owned by the authenticated user's folder.
     */
    override suspend fun deletePlantPhoto(storageRef: String) {
        withContext(Dispatchers.IO) {
            parseValidatedStorageRef(storageRef) ?: return@withContext
            try {
                client.auth.awaitInitialization()
                val userId = client.auth.currentUserOrNull()?.id ?: return@withContext
                val verifiedRef = parseValidatedStorageRef(
                    storageRef = storageRef,
                    expectedOwnerUserId = userId,
                ) ?: return@withContext
                client.storage.from(verifiedRef.bucket).delete(verifiedRef.path)
            } catch (_: Exception) {
                // Best-effort cleanup of deleted or replaced plant photo.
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

        /**
         * Validates bucket membership, rejects path traversal or control characters,
         * and optionally enforces user-folder ownership (`<userId>/<filename>`).
         */
        fun parseValidatedStorageRef(
            storageRef: String,
            expectedOwnerUserId: String? = null,
        ): StorageObjectRef? {
            val ref = parseStorageRef(storageRef) ?: return null
            if (ref.bucket != SupabaseClientProvider.PLANT_PHOTOS_BUCKET) return null
            if (!isSafeObjectPath(ref.path)) return null
            if (expectedOwnerUserId != null) {
                if (expectedOwnerUserId.isBlank()) return null
                val requiredPrefix = "$expectedOwnerUserId/"
                if (!ref.path.startsWith(requiredPrefix)) return null
                val objectFileName = ref.path.removePrefix(requiredPrefix)
                if (objectFileName.isBlank() || objectFileName.contains('/')) return null
            }
            return ref
        }

        fun isSafeObjectPath(path: String): Boolean {
            if (path.isBlank()) return false
            if (path.startsWith('/') || path.startsWith('\\') || path.endsWith('/')) return false
            if (path.contains('\\') || path.contains("..") || path.contains("//")) return false
            return path.none { ch -> ch.isISOControl() }
        }
    }
}
