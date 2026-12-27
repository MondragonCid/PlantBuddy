package com.system.plantbuddy.data.local

import android.content.Context
import android.content.SharedPreferences
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.data.model.PlantPhoto
import com.system.plantbuddy.domain.formatter.GrowthTimelineFormatter
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class PlantJournalMeta(
    val description: String = "",
    val photoIntervalDays: Int = GrowthTimelineFormatter.DEFAULT_PHOTO_INTERVAL_DAYS,
    val nextPhotoTimeMillis: Long = 0L,
)

@Serializable
private data class CachedPlantPhoto(
    val id: String,
    val plantId: String,
    val imageUri: String,
    val caption: String = "",
    val takenAtMillis: Long,
) {
    fun toDomain(): PlantPhoto = PlantPhoto(
        id = id,
        plantId = plantId,
        imageUri = imageUri,
        caption = caption,
        takenAtMillis = takenAtMillis,
    )

    companion object {
        fun fromDomain(photo: PlantPhoto): CachedPlantPhoto = CachedPlantPhoto(
            id = photo.id,
            plantId = photo.plantId,
            imageUri = photo.imageUri,
            caption = photo.caption,
            takenAtMillis = photo.takenAtMillis,
        )
    }
}

/**
 * Thread-safe local mirror & fallback cache for plant descriptions, photo check-in rhythms,
 * and Growth Timeline snapshots when Supabase is unmigrated or temporarily unavailable.
 * No-ops safely when uninitialized (e.g. inside pure JVM unit tests).
 */
object LocalPlantJournalCache {

    private const val PREFS_NAME = "plant_journal_local_cache"
    private const val KEY_META_MAP = "meta_map_json"
    private const val KEY_PHOTO_MAP = "photo_map_json"

    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(lock) {
            if (prefs == null) {
                prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            }
        }
    }

    fun getMeta(plantId: String): PlantJournalMeta? {
        return synchronized(lock) {
            val sp = prefs ?: return@synchronized null
            val map = decodeMetaMap(sp.getString(KEY_META_MAP, null))
            map[plantId]
        }
    }

    fun putMeta(plant: Plant) {
        synchronized(lock) {
            val sp = prefs ?: return@synchronized
            val map = decodeMetaMap(sp.getString(KEY_META_MAP, null)).toMutableMap()
            map[plant.id] = PlantJournalMeta(
                description = plant.description,
                photoIntervalDays = plant.photoIntervalDays,
                nextPhotoTimeMillis = plant.nextPhotoTimeMillis,
            )
            sp.edit().putString(KEY_META_MAP, json.encodeToString(map)).apply()
        }
    }

    fun removeMeta(plantId: String) {
        synchronized(lock) {
            val sp = prefs ?: return@synchronized
            val map = decodeMetaMap(sp.getString(KEY_META_MAP, null)).toMutableMap()
            if (map.remove(plantId) != null) {
                sp.edit().putString(KEY_META_MAP, json.encodeToString(map)).apply()
            }
        }
    }

    fun getPhotosForPlant(plantId: String): List<PlantPhoto> {
        return synchronized(lock) {
            val sp = prefs ?: return@synchronized emptyList()
            val map = decodePhotoMap(sp.getString(KEY_PHOTO_MAP, null))
            map[plantId].orEmpty()
                .map { it.toDomain() }
                .sortedWith(compareBy<PlantPhoto> { it.takenAtMillis }.thenBy { it.id })
        }
    }

    fun getAllPhotos(): List<PlantPhoto> {
        return synchronized(lock) {
            val sp = prefs ?: return@synchronized emptyList()
            val map = decodePhotoMap(sp.getString(KEY_PHOTO_MAP, null))
            map.values.flatten()
                .map { it.toDomain() }
                .sortedWith(compareBy<PlantPhoto> { it.takenAtMillis }.thenBy { it.id })
        }
    }

    fun replacePhotosForPlant(plantId: String, photos: List<PlantPhoto>) {
        synchronized(lock) {
            val sp = prefs ?: return@synchronized
            val map = decodePhotoMap(sp.getString(KEY_PHOTO_MAP, null)).toMutableMap()
            if (photos.isEmpty()) {
                map.remove(plantId)
            } else {
                map[plantId] = photos.map { CachedPlantPhoto.fromDomain(it) }
            }
            sp.edit().putString(KEY_PHOTO_MAP, json.encodeToString(map)).apply()
        }
    }

    fun replaceAllPhotos(photos: List<PlantPhoto>) {
        synchronized(lock) {
            val sp = prefs ?: return@synchronized
            val grouped = photos.groupBy { it.plantId }
                .mapValues { (_, items) -> items.map { CachedPlantPhoto.fromDomain(it) } }
            sp.edit().putString(KEY_PHOTO_MAP, json.encodeToString(grouped)).apply()
        }
    }

    fun upsertPhoto(photo: PlantPhoto) {
        synchronized(lock) {
            val sp = prefs ?: return@synchronized
            val map = decodePhotoMap(sp.getString(KEY_PHOTO_MAP, null)).toMutableMap()
            val current = map[photo.plantId].orEmpty().toMutableList()
            current.removeAll { it.id == photo.id }
            current.add(CachedPlantPhoto.fromDomain(photo))
            map[photo.plantId] = current
            sp.edit().putString(KEY_PHOTO_MAP, json.encodeToString(map)).apply()
        }
    }

    fun deletePhoto(photoId: String) {
        synchronized(lock) {
            val sp = prefs ?: return@synchronized
            val map = decodePhotoMap(sp.getString(KEY_PHOTO_MAP, null)).toMutableMap()
            var changed = false
            val iterator = map.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                val updated = entry.value.filterNot { it.id == photoId }
                if (updated.size != entry.value.size) {
                    changed = true
                    if (updated.isEmpty()) {
                        iterator.remove()
                    } else {
                        entry.setValue(updated)
                    }
                }
            }
            if (changed) {
                sp.edit().putString(KEY_PHOTO_MAP, json.encodeToString(map)).apply()
            }
        }
    }

    fun deletePhotosForPlant(plantId: String) {
        synchronized(lock) {
            val sp = prefs ?: return@synchronized
            val map = decodePhotoMap(sp.getString(KEY_PHOTO_MAP, null)).toMutableMap()
            if (map.remove(plantId) != null) {
                sp.edit().putString(KEY_PHOTO_MAP, json.encodeToString(map)).apply()
            }
        }
    }

    fun mergeMetaIfMissing(plant: Plant, hasExplicitJournalFields: Boolean): Plant {
        if (hasExplicitJournalFields) {
            putMeta(plant)
            return plant
        }
        val cached = getMeta(plant.id) ?: return plant
        return plant.copy(
            description = cached.description,
            photoIntervalDays = cached.photoIntervalDays,
            nextPhotoTimeMillis = cached.nextPhotoTimeMillis,
        )
    }

    private fun decodeMetaMap(raw: String?): Map<String, PlantJournalMeta> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            json.decodeFromString<Map<String, PlantJournalMeta>>(raw)
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun decodePhotoMap(raw: String?): Map<String, List<CachedPlantPhoto>> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            json.decodeFromString<Map<String, List<CachedPlantPhoto>>>(raw)
        } catch (_: Exception) {
            emptyMap()
        }
    }
}
