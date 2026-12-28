package com.system.plantbuddy.domain.formatter

import com.system.plantbuddy.data.model.Plant
import com.system.plantbuddy.data.model.PlantPhoto

sealed interface PhotoIntervalValidationResult {
    data class Valid(val days: Int) : PhotoIntervalValidationResult
    data object Invalid : PhotoIntervalValidationResult
}

sealed interface PhotoCheckInStatus {
    data object Disabled : PhotoCheckInStatus
    data object NeedsFirstPhoto : PhotoCheckInStatus
    data object DueNow : PhotoCheckInStatus
    data class Upcoming(val days: Long, val hours: Long) : PhotoCheckInStatus
}

data class AnnotatedPlantPhoto(
    val photo: PlantPhoto,
    val dayNumber: Long,
    val isLatest: Boolean,
    val isOrigin: Boolean,
)

data class PlantTimelineSummary(
    val plant: Plant,
    val originPhoto: AnnotatedPlantPhoto?,
    val latestPhoto: AnnotatedPlantPhoto?,
    val totalSnapshots: Int,
    val currentDayNumber: Long,
    val checkInStatus: PhotoCheckInStatus,
    val featuredNote: String,
)

data class TimelineBundle(
    val summary: PlantTimelineSummary,
    val entriesNewestFirst: List<AnnotatedPlantPhoto>,
)

/**
 * Pure-Kotlin domain helpers for Plant Buddy's Growth Timeline & Photo Check-In journal.
 */
object GrowthTimelineFormatter {

    const val DEFAULT_PHOTO_INTERVAL_DAYS = 4
    const val MAX_PHOTO_INTERVAL_DAYS = 365
    const val MAX_DESCRIPTION_LENGTH = 5_000
    const val MAX_CAPTION_LENGTH = 1_000
    const val MILLIS_PER_HOUR = 3_600_000L
    const val MILLIS_PER_DAY = 86_400_000L
    const val SYNTHETIC_ORIGIN_PREFIX = "origin-"

    private val EXCESSIVE_NEWLINES_REGEX = Regex("\n{3,}")
    private val WORD_SPLIT_REGEX = Regex("\\s+")

    private fun cleanFreeformText(raw: String): String =
        raw.filter { ch -> (ch == '\n') || !ch.isISOControl() }
            .replace(EXCESSIVE_NEWLINES_REGEX, "\n\n")
            .trim()

    fun countWords(raw: String): Int {
        val cleaned = cleanFreeformText(raw)
        if (cleaned.isEmpty()) return 0
        return cleaned.split(WORD_SPLIT_REGEX).count { it.isNotEmpty() }
    }

    fun sanitizeFreeformText(raw: String, maxLength: Int): String {
        val cleaned = cleanFreeformText(raw)
        return if (maxLength >= 0 && cleaned.length > maxLength) {
            cleaned.take(maxLength).trimEnd()
        } else {
            cleaned
        }
    }

    fun sanitizeIfWithinLimit(raw: String, maxLength: Int): String? {
        if (maxLength < 0) return null
        val cleaned = cleanFreeformText(raw)
        return if (cleaned.length > maxLength) null else cleaned
    }

    fun isDescriptionWithinLimit(raw: String): Boolean =
        cleanFreeformText(raw).length <= MAX_DESCRIPTION_LENGTH

    fun isCaptionWithinLimit(raw: String): Boolean =
        cleanFreeformText(raw).length <= MAX_CAPTION_LENGTH

    fun validatePhotoIntervalDays(
        rawInput: String,
        blankDefaultsToDefault: Boolean = false,
    ): PhotoIntervalValidationResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return if (blankDefaultsToDefault) {
                PhotoIntervalValidationResult.Valid(DEFAULT_PHOTO_INTERVAL_DAYS)
            } else {
                PhotoIntervalValidationResult.Invalid
            }
        }
        if (!trimmed.all { ch -> ch.isDigit() }) {
            return PhotoIntervalValidationResult.Invalid
        }
        val parsed = trimmed.toIntOrNull() ?: return PhotoIntervalValidationResult.Invalid
        return if (parsed in 0..MAX_PHOTO_INTERVAL_DAYS) {
            PhotoIntervalValidationResult.Valid(parsed)
        } else {
            PhotoIntervalValidationResult.Invalid
        }
    }

    fun computeNextPhotoDeadline(nowMillis: Long, photoIntervalDays: Int): Long =
        if (photoIntervalDays <= 0) {
            0L
        } else {
            nowMillis + (photoIntervalDays.toLong() * MILLIS_PER_DAY)
        }

    fun computePhotoCheckInStatus(
        plant: Plant,
        hasTimelinePhotos: Boolean,
        nowMillis: Long,
    ): PhotoCheckInStatus {
        if (plant.photoIntervalDays <= 0) {
            return PhotoCheckInStatus.Disabled
        }
        if (plant.imageUri.isBlank() && !hasTimelinePhotos) {
            return PhotoCheckInStatus.NeedsFirstPhoto
        }
        val remainingMillis = plant.nextPhotoTimeMillis - nowMillis
        if ((plant.nextPhotoTimeMillis <= 0L) || (remainingMillis <= 0L)) {
            return PhotoCheckInStatus.DueNow
        }
        val totalHours = (remainingMillis + MILLIS_PER_HOUR - 1L) / MILLIS_PER_HOUR
        val days = totalHours / 24L
        val hours = totalHours % 24L
        return PhotoCheckInStatus.Upcoming(days = days, hours = hours)
    }

    /**
     * Annotates stored snapshots with Day 1..N milestones relative to the earliest snapshot,
     * returning entries ordered **newest-first** for vertical timeline display.
     */
    fun buildAnnotatedTimeline(
        plant: Plant,
        storedPhotos: List<PlantPhoto>,
        fallbackOriginTimeMillis: Long,
    ): List<AnnotatedPlantPhoto> {
        val effectivePhotos = if (storedPhotos.isNotEmpty()) {
            storedPhotos
        } else if (plant.imageUri.isNotBlank()) {
            listOf(
                PlantPhoto(
                    id = "$SYNTHETIC_ORIGIN_PREFIX${plant.id}",
                    plantId = plant.id,
                    imageUri = plant.imageUri,
                    caption = "",
                    takenAtMillis = plant.lastWateredTimeMillis ?: fallbackOriginTimeMillis,
                ),
            )
        } else {
            emptyList()
        }

        if (effectivePhotos.isEmpty()) return emptyList()

        val ascending = effectivePhotos.sortedWith(
            compareBy<PlantPhoto> { it.takenAtMillis }.thenBy { it.id },
        )
        val originMillis = ascending.first().takenAtMillis
        val originId = ascending.first().id
        val latestId = ascending.last().id

        return ascending.map { photo ->
            val elapsedDays = (photo.takenAtMillis - originMillis).coerceAtLeast(0L) / MILLIS_PER_DAY
            AnnotatedPlantPhoto(
                photo = photo,
                dayNumber = elapsedDays + 1L,
                isLatest = photo.id == latestId,
                isOrigin = photo.id == originId,
            )
        }.reversed()
    }

    fun buildTimelineBundle(
        plant: Plant,
        storedPhotos: List<PlantPhoto>,
        nowMillis: Long,
    ): TimelineBundle {
        val annotatedNewestFirst = buildAnnotatedTimeline(
            plant = plant,
            storedPhotos = storedPhotos,
            fallbackOriginTimeMillis = nowMillis,
        )
        val latest = annotatedNewestFirst.firstOrNull()
        val origin = annotatedNewestFirst.lastOrNull()
        val hasTimelinePhotos = storedPhotos.isNotEmpty() || plant.imageUri.isNotBlank()
        val status = computePhotoCheckInStatus(
            plant = plant,
            hasTimelinePhotos = hasTimelinePhotos,
            nowMillis = nowMillis,
        )

        val currentDay = if (origin != null) {
            val elapsedDays = (nowMillis - origin.photo.takenAtMillis).coerceAtLeast(0L) / MILLIS_PER_DAY
            maxOf(latest?.dayNumber ?: 1L, elapsedDays + 1L)
        } else {
            1L
        }

        val featuredNote = latest?.photo?.caption?.takeIf { it.isNotBlank() }
            ?: plant.description.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()

        val summary = PlantTimelineSummary(
            plant = plant,
            originPhoto = origin,
            latestPhoto = latest,
            totalSnapshots = annotatedNewestFirst.size,
            currentDayNumber = currentDay,
            checkInStatus = status,
            featuredNote = featuredNote,
        )
        return TimelineBundle(
            summary = summary,
            entriesNewestFirst = annotatedNewestFirst,
        )
    }

    fun buildTimelineSummary(
        plant: Plant,
        storedPhotos: List<PlantPhoto>,
        nowMillis: Long,
    ): PlantTimelineSummary = buildTimelineBundle(plant, storedPhotos, nowMillis).summary

    fun isSyntheticOriginId(photoId: String): Boolean =
        photoId.startsWith(SYNTHETIC_ORIGIN_PREFIX)
}
