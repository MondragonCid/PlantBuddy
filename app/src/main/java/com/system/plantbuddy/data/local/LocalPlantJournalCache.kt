package com.system.plantbuddy.data.local

import android.content.Context
import android.content.SharedPreferences
import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.data.model.PlantPhoto
import com.system.plantbuddy.data.model.SoilPreference
import com.system.plantbuddy.domain.formatter.GrowthTimelineFormatter
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class PlantJournalMeta(
    val description: String = "",
    val photoIntervalDays: Int = GrowthTimelineFormatter.DEFAULT_PHOTO_INTERVAL_DAYS,
    val nextPhotoTimeMillis: Long = 0L,
    val soilPreference: String = SoilPreference.DEFAULT_KEY,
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
    private var cachedMetaMap: MutableMap<String, PlantJournalMeta>? = null
    private var cachedPhotoMap: MutableMap<String, List<CachedPlantPhoto>>? = null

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
            getOrLoadMetaMapLocked(sp)[plantId]
        }
    }

    fun putMeta(plant: Plant) {
        synchronized(lock) {
            val sp = prefs ?: return@synchronized
            val map = getOrLoadMetaMapLocked(sp)
            val nextMeta = PlantJournalMeta(
                description = plant.description,
                photoIntervalDays = plant.photoIntervalDays,
                nextPhotoTimeMillis = plant.nextPhotoTimeMillis,
                soilPreference = plant.soilPreference.storageKey,
            )
            if (map[plant.id] == nextMeta) return@synchronized
            map[plant.id] = nextMeta
            sp.edit().putString(KEY_META_MAP, json.encodeToString(map)).apply()
        }
    }

    fun removeMeta(plantId: String) {
        synchronized(lock) {
            val sp = prefs ?: return@synchronized
            val map = getOrLoadMetaMapLocked(sp)
            if (map.remove(plantId) != null) {
                sp.edit().putString(KEY_META_MAP, json.encodeToString(map)).apply()
            }
        }
    }

    fun getPhotosForPlant(plantId: String): List<PlantPhoto> {
        return synchronized(lock) {
            val sp = prefs ?: return@synchronized emptyList()
            val map = getOrLoadPhotoMapLocked(sp)
            map[plantId].orEmpty()
                .map { it.toDomain() }
                .sortedWith(compareBy<PlantPhoto> { it.takenAtMillis }.thenBy { it.id })
        }
    }

    fun getAllPhotos(): List<PlantPhoto> {
        return synchronized(lock) {
            val sp = prefs ?: return@synchronized emptyList()
            val map = getOrLoadPhotoMapLocked(sp)
            map.values.flatten()
                .map { it.toDomain() }
                .sortedWith(compareBy<PlantPhoto> { it.takenAtMillis }.thenBy { it.id })
        }
    }

    fun replacePhotosForPlant(plantId: String, photos: List<PlantPhoto>) {
        synchronized(lock) {
            val sp = prefs ?: return@synchronized
            val map = getOrLoadPhotoMapLocked(sp)
            if (photos.isEmpty()) {
                if (map.remove(plantId) != null) {
                    sp.edit().putString(KEY_PHOTO_MAP, json.encodeToString(map)).apply()
                }
            } else {
                map[plantId] = photos.map { CachedPlantPhoto.fromDomain(it) }
                sp.edit().putString(KEY_PHOTO_MAP, json.encodeToString(map)).apply()
            }
        }
    }

    fun replaceAllPhotos(photos: List<PlantPhoto>) {
        synchronized(lock) {
            val sp = prefs ?: return@synchronized
            val grouped = photos.groupBy { it.plantId }
                .mapValues { (_, items) -> items.map { CachedPlantPhoto.fromDomain(it) } }
                .toMutableMap()
            cachedPhotoMap = grouped
            sp.edit().putString(KEY_PHOTO_MAP, json.encodeToString(grouped)).apply()
        }
    }

    fun upsertPhoto(photo: PlantPhoto) {
        synchronized(lock) {
            val sp = prefs ?: return@synchronized
            val map = getOrLoadPhotoMapLocked(sp)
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
            val map = getOrLoadPhotoMapLocked(sp)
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
            val map = getOrLoadPhotoMapLocked(sp)
            if (map.remove(plantId) != null) {
                sp.edit().putString(KEY_PHOTO_MAP, json.encodeToString(map)).apply()
            }
        }
    }

    fun mergeMetaIfMissing(
        plant: Plant,
        hasExplicitJournalFields: Boolean,
        hasExplicitSoilPreference: Boolean = hasExplicitJournalFields,
    ): Plant {
        return synchronized(lock) {
            val sp = prefs ?: return@synchronized plant
            val map = getOrLoadMetaMapLocked(sp)
            val cached = map[plant.id]
            val resolvedSoil = if (hasExplicitSoilPreference || cached == null) {
                plant.soilPreference
            } else {
                SoilPreference.fromStorageKey(cached.soilPreference)
            }
            val mergedPlant = if (hasExplicitJournalFields) {
                plant.copy(soilPreference = resolvedSoil)
            } else if (cached != null) {
                plant.copy(
                    description = cached.description,
                    photoIntervalDays = cached.photoIntervalDays,
                    nextPhotoTimeMillis = cached.nextPhotoTimeMillis,
                    soilPreference = resolvedSoil,
                )
            } else {
                plant
            }
            if (hasExplicitJournalFields || hasExplicitSoilPreference) {
                val nextMeta = PlantJournalMeta(
                    description = mergedPlant.description,
                    photoIntervalDays = mergedPlant.photoIntervalDays,
                    nextPhotoTimeMillis = mergedPlant.nextPhotoTimeMillis,
                    soilPreference = mergedPlant.soilPreference.storageKey,
                )
                if (map[plant.id] != nextMeta) {
                    map[plant.id] = nextMeta
                    sp.edit().putString(KEY_META_MAP, json.encodeToString(map)).apply()
                }
            }
            mergedPlant
        }
    }

    fun mergeAllMetaIfMissing(items: List<Pair<Plant, Boolean>>): List<Plant> =
        mergeAllPlantMeta(
            items.map { (plant, hasExplicitJournalFields) ->
                Triple(plant, hasExplicitJournalFields, hasExplicitJournalFields)
            },
        )

    fun mergeAllPlantMeta(items: List<Triple<Plant, Boolean, Boolean>>): List<Plant> {
        if (items.isEmpty()) return emptyList()
        return synchronized(lock) {
            val sp = prefs ?: return@synchronized items.map { it.first }
            val map = getOrLoadMetaMapLocked(sp)
            var dirty = false
            val merged = items.map { (plant, hasExplicitJournalFields, hasExplicitSoilPreference) ->
                val cached = map[plant.id]
                val resolvedSoil = if (hasExplicitSoilPreference || cached == null) {
                    plant.soilPreference
                } else {
                    SoilPreference.fromStorageKey(cached.soilPreference)
                }
                val mergedPlant = if (hasExplicitJournalFields) {
                    plant.copy(soilPreference = resolvedSoil)
                } else if (cached != null) {
                    plant.copy(
                        description = cached.description,
                        photoIntervalDays = cached.photoIntervalDays,
                        nextPhotoTimeMillis = cached.nextPhotoTimeMillis,
                        soilPreference = resolvedSoil,
                    )
                } else {
                    plant
                }
                if (hasExplicitJournalFields || hasExplicitSoilPreference) {
                    val nextMeta = PlantJournalMeta(
                        description = mergedPlant.description,
                        photoIntervalDays = mergedPlant.photoIntervalDays,
                        nextPhotoTimeMillis = mergedPlant.nextPhotoTimeMillis,
                        soilPreference = mergedPlant.soilPreference.storageKey,
                    )
                    if (map[plant.id] != nextMeta) {
                        map[plant.id] = nextMeta
                        dirty = true
                    }
                }
                mergedPlant
            }
            if (dirty) {
                sp.edit().putString(KEY_META_MAP, json.encodeToString(map)).apply()
            }
            merged
        }
    }

    private fun getOrLoadMetaMapLocked(sp: SharedPreferences): MutableMap<String, PlantJournalMeta> {
        cachedMetaMap?.let { return it }
        val decoded = decodeMetaMap(sp.getString(KEY_META_MAP, null)).toMutableMap()
        cachedMetaMap = decoded
        return decoded
    }

    private fun getOrLoadPhotoMapLocked(sp: SharedPreferences): MutableMap<String, List<CachedPlantPhoto>> {
        cachedPhotoMap?.let { return it }
        val decoded = decodePhotoMap(sp.getString(KEY_PHOTO_MAP, null)).toMutableMap()
        cachedPhotoMap = decoded
        return decoded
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
