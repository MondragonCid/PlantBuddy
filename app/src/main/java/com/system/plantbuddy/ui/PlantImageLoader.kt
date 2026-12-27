package com.system.plantbuddy.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.core.net.toUri
import com.system.plantbuddy.R
import com.system.plantbuddy.data.RepositoryProvider
import com.system.plantbuddy.data.repository.PlantPhotoStorage
import com.system.plantbuddy.data.supabase.SupabaseClientProvider
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import kotlin.math.roundToInt

object PlantImageLoader {

    const val MAX_PHOTO_UPLOAD_BYTES = PlantPhotoStorage.MAX_PHOTO_UPLOAD_BYTES

    private const val MIN_CACHE_KB = 4 * 1024
    private const val UPLOAD_MAX_EDGE_PX = 1024
    private const val UPLOAD_JPEG_QUALITY = 85
    private const val HTTP_TIMEOUT_MS = 10_000
    private val FALLBACK_JPEG_QUALITIES = intArrayOf(70, 55)

    private val cacheSizeKb = ((Runtime.getRuntime().maxMemory() / 1024L).toInt() / 8)
        .coerceAtLeast(MIN_CACHE_KB)

    private val cache = object : LruCache<String, Bitmap>(cacheSizeKb) {
        override fun sizeOf(key: String, bitmap: Bitmap): Int =
            (bitmap.byteCount / 1024).coerceAtLeast(1)
    }

    private val executor = Executors.newFixedThreadPool(2)
    private val mainHandler = Handler(Looper.getMainLooper())

    fun clearCache() {
        cache.evictAll()
    }

    /**
     * Evicts all cached thumbnail bitmaps associated with [uriString] across all target sizes.
     */
    fun evictUri(uriString: String) {
        if (uriString.isBlank()) return
        val keyPrefix = "$uriString#"
        val matchingKeys = cache.snapshot().keys.filter { key ->
            (key == uriString) || key.startsWith(keyPrefix)
        }
        matchingKeys.forEach { key ->
            cache.remove(key)
        }
    }

    fun loadThumbnail(
        imageView: ImageView,
        uriString: String,
        targetSizePx: Int,
        @DrawableRes placeholderRes: Int = R.drawable.ic_plant_placeholder,
    ) {
        imageView.tag = uriString

        if (uriString.isBlank()) {
            showPlaceholder(imageView, placeholderRes)
            return
        }

        val safeTargetPx = targetSizePx.coerceAtLeast(1)
        val cacheKey = "$uriString#$safeTargetPx"
        cache[cacheKey]?.let { cached ->
            showBitmap(imageView, cached)
            return
        }

        showPlaceholder(imageView, placeholderRes)
        val appContext = imageView.context.applicationContext

        executor.execute {
            val bitmap = loadBitmapFromAnySource(appContext, uriString, safeTargetPx)
            if (bitmap != null) {
                cache.put(cacheKey, bitmap)
            }
            mainHandler.post {
                if (imageView.tag == uriString) {
                    if (bitmap != null) {
                        showBitmap(imageView, bitmap)
                    } else {
                        showPlaceholder(imageView, placeholderRes)
                    }
                }
            }
        }
    }

    fun compressForUpload(
        context: Context,
        uriString: String,
        maxEdgePx: Int = UPLOAD_MAX_EDGE_PX,
        jpegQuality: Int = UPLOAD_JPEG_QUALITY,
        maxBytes: Int = MAX_PHOTO_UPLOAD_BYTES,
    ): ByteArray? {
        if (uriString.isBlank() || (maxBytes <= 0)) return null
        val bitmap = decodeLocalUriBitmap(
            context = context.applicationContext,
            uriString = uriString,
            targetSizePx = maxEdgePx,
            requireSoftware = true,
            fitWithinMaxEdge = true,
        ) ?: return null
        return try {
            val qualities = buildList {
                add(jpegQuality)
                FALLBACK_JPEG_QUALITIES.forEach { fallback ->
                    if (fallback < jpegQuality) {
                        add(fallback)
                    }
                }
            }
            for (quality in qualities) {
                val encoded = ByteArrayOutputStream().use { out ->
                    val compressed = bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                    if (!compressed) return@use null
                    out.toByteArray().takeIf { it.isNotEmpty() }
                } ?: continue
                if (encoded.size <= maxBytes) {
                    return encoded
                }
            }
            null
        } catch (_: Exception) {
            null
        } finally {
            bitmap.recycle()
        }
    }

    private fun loadBitmapFromAnySource(
        context: Context,
        uriString: String,
        targetSizePx: Int,
    ): Bitmap? = when {
        uriString.startsWith(SupabaseClientProvider.STORAGE_URI_PREFIX) -> {
            val bytes = try {
                runBlocking {
                    RepositoryProvider.plantPhotoStorage().downloadPlantPhoto(uriString)
                }
            } catch (_: Exception) {
                null
            }
            bytes?.let {
                decodeByteArrayBitmap(
                    bytes = it,
                    targetSizePx = targetSizePx,
                    requireSoftware = false,
                    fitWithinMaxEdge = false,
                )
            }
        }
        uriString.startsWith("http://") || uriString.startsWith("https://") -> {
            val bytes = downloadHttpBytes(uriString)
            bytes?.let {
                decodeByteArrayBitmap(
                    bytes = it,
                    targetSizePx = targetSizePx,
                    requireSoftware = false,
                    fitWithinMaxEdge = false,
                )
            }
        }
        else -> decodeLocalUriBitmap(
            context = context,
            uriString = uriString,
            targetSizePx = targetSizePx,
            requireSoftware = false,
            fitWithinMaxEdge = false,
        )
    }

    private fun downloadHttpBytes(urlString: String): ByteArray? {
        return try {
            val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = HTTP_TIMEOUT_MS
                readTimeout = HTTP_TIMEOUT_MS
                instanceFollowRedirects = true
            }
            try {
                if (connection.responseCode in 200..299) {
                    connection.inputStream.use { it.readBytes() }
                } else {
                    null
                }
            } finally {
                connection.disconnect()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeByteArrayBitmap(
        bytes: ByteArray,
        targetSizePx: Int,
        requireSoftware: Boolean,
        fitWithinMaxEdge: Boolean,
    ): Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    configureDecoder(
                        decoder = decoder,
                        srcWidth = info.size.width,
                        srcHeight = info.size.height,
                        targetSizePx = targetSizePx,
                        requireSoftware = requireSoftware,
                        fitWithinMaxEdge = fitWithinMaxEdge,
                    )
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if ((bounds.outWidth <= 0) || (bounds.outHeight <= 0)) return null
                val options = BitmapFactory.Options().apply {
                    inSampleSize = calculateInSampleSize(
                        width = bounds.outWidth,
                        height = bounds.outHeight,
                        reqSize = targetSizePx,
                        fitWithinMaxEdge = fitWithinMaxEdge,
                    )
                }
                val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                if (fitWithinMaxEdge && (decoded != null)) {
                    scaleDownWithinMaxEdge(decoded, targetSizePx)
                } else {
                    decoded
                }
            }
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    private fun decodeLocalUriBitmap(
        context: Context,
        uriString: String,
        targetSizePx: Int,
        requireSoftware: Boolean,
        fitWithinMaxEdge: Boolean,
    ): Bitmap? {
        return try {
            val uri = uriString.toUri()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    configureDecoder(
                        decoder = decoder,
                        srcWidth = info.size.width,
                        srcHeight = info.size.height,
                        targetSizePx = targetSizePx,
                        requireSoftware = requireSoftware,
                        fitWithinMaxEdge = fitWithinMaxEdge,
                    )
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, bounds)
                }
                if ((bounds.outWidth <= 0) || (bounds.outHeight <= 0)) return null
                val options = BitmapFactory.Options().apply {
                    inSampleSize = calculateInSampleSize(
                        width = bounds.outWidth,
                        height = bounds.outHeight,
                        reqSize = targetSizePx,
                        fitWithinMaxEdge = fitWithinMaxEdge,
                    )
                }
                val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, options)
                }
                if (fitWithinMaxEdge && (decoded != null)) {
                    scaleDownWithinMaxEdge(decoded, targetSizePx)
                } else {
                    decoded
                }
            }
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun configureDecoder(
        decoder: ImageDecoder,
        srcWidth: Int,
        srcHeight: Int,
        targetSizePx: Int,
        requireSoftware: Boolean,
        fitWithinMaxEdge: Boolean,
    ) {
        if (requireSoftware) {
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        if ((srcWidth <= 0) || (srcHeight <= 0)) return

        val scale = if (fitWithinMaxEdge) {
            val longestEdge = maxOf(srcWidth, srcHeight)
            if (longestEdge > targetSizePx) targetSizePx.toFloat() / longestEdge.toFloat() else 1f
        } else {
            val shortestEdge = minOf(srcWidth, srcHeight)
            val longestEdge = maxOf(srcWidth, srcHeight)
            val maxAllowedEdge = targetSizePx * 4
            minOf(
                if (shortestEdge > targetSizePx) targetSizePx.toFloat() / shortestEdge.toFloat() else 1f,
                if (longestEdge > maxAllowedEdge) maxAllowedEdge.toFloat() / longestEdge.toFloat() else 1f,
            )
        }

        if (scale < 1f) {
            val dstWidth = (srcWidth * scale).roundToInt().coerceAtLeast(1)
            val dstHeight = (srcHeight * scale).roundToInt().coerceAtLeast(1)
            decoder.setTargetSize(dstWidth, dstHeight)
        }
    }

    private fun scaleDownWithinMaxEdge(bitmap: Bitmap, maxEdgePx: Int): Bitmap {
        val longestEdge = maxOf(bitmap.width, bitmap.height)
        if ((longestEdge <= maxEdgePx) || (longestEdge <= 0)) return bitmap
        val scale = maxEdgePx.toFloat() / longestEdge.toFloat()
        val dstWidth = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val dstHeight = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, dstWidth, dstHeight, true)
        if (scaled !== bitmap) {
            bitmap.recycle()
        }
        return scaled
    }

    private fun showBitmap(imageView: ImageView, bitmap: Bitmap) {
        imageView.scaleType = ImageView.ScaleType.CENTER_CROP
        imageView.setImageBitmap(bitmap)
    }

    private fun showPlaceholder(imageView: ImageView, @DrawableRes placeholderRes: Int) {
        imageView.scaleType = ImageView.ScaleType.CENTER_INSIDE
        imageView.setImageResource(placeholderRes)
    }

    private fun calculateInSampleSize(
        width: Int,
        height: Int,
        reqSize: Int,
        fitWithinMaxEdge: Boolean,
    ): Int {
        var inSampleSize = 1
        if (fitWithinMaxEdge) {
            val longestEdge = maxOf(width, height)
            while ((longestEdge / (inSampleSize * 2)) >= reqSize) {
                inSampleSize *= 2
            }
        } else if ((height > reqSize) || (width > reqSize)) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while (((halfHeight / inSampleSize) >= reqSize) && ((halfWidth / inSampleSize) >= reqSize)) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }
}
