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
import androidx.core.net.toUri
import java.util.concurrent.Executors

object PlantImageLoader {

    private const val MIN_CACHE_KB = 4 * 1024
    private val cacheSizeKb = ((Runtime.getRuntime().maxMemory() / 1024L).toInt() / 8)
        .coerceAtLeast(MIN_CACHE_KB)

    private val cache = object : LruCache<String, Bitmap>(cacheSizeKb) {
        override fun sizeOf(key: String, bitmap: Bitmap): Int =
            (bitmap.byteCount / 1024).coerceAtLeast(1)
    }

    private val executor = Executors.newFixedThreadPool(2)
    private val mainHandler = Handler(Looper.getMainLooper())

    fun loadThumbnail(
        imageView: ImageView,
        uriString: String,
        targetSizePx: Int,
        @DrawableRes placeholderRes: Int = android.R.drawable.ic_menu_gallery,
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
            val bitmap = decodeSampledBitmap(appContext, uriString, safeTargetPx)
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

    private fun showBitmap(imageView: ImageView, bitmap: Bitmap) {
        imageView.scaleType = ImageView.ScaleType.CENTER_CROP
        imageView.setImageBitmap(bitmap)
    }

    private fun showPlaceholder(imageView: ImageView, @DrawableRes placeholderRes: Int) {
        imageView.scaleType = ImageView.ScaleType.CENTER_INSIDE
        imageView.setImageResource(placeholderRes)
    }

    private fun decodeSampledBitmap(
        context: Context,
        uriString: String,
        targetSizePx: Int,
    ): Bitmap? {
        return try {
            val uri = uriString.toUri()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val srcWidth = info.size.width
                    val srcHeight = info.size.height
                    if ((srcWidth > 0) && (srcHeight > 0)) {
                        val minEdge = minOf(srcWidth, srcHeight)
                        if (minEdge > targetSizePx) {
                            val scale = targetSizePx.toFloat() / minEdge.toFloat()
                            val maxEdge = targetSizePx * 2
                            val dstWidth = (srcWidth * scale).toInt().coerceIn(1, maxEdge)
                            val dstHeight = (srcHeight * scale).toInt().coerceIn(1, maxEdge)
                            decoder.setTargetSize(dstWidth, dstHeight)
                        }
                    }
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, bounds)
                }
                if ((bounds.outWidth <= 0) || (bounds.outHeight <= 0)) {
                    return null
                }
                val options = BitmapFactory.Options().apply {
                    inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, targetSizePx)
                }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, options)
                }
            }
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, reqSize: Int): Int {
        var inSampleSize = 1
        if ((height > reqSize) || (width > reqSize)) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while (((halfHeight / inSampleSize) >= reqSize) && ((halfWidth / inSampleSize) >= reqSize)) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }
}
