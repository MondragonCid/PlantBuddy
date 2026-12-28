package com.system.plantbuddy.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.content.ContextCompat
import com.system.plantbuddy.R

/**
 * Interactive Before / After photo comparator for Growth Timeline snapshots.
 * Renders [latestImageView] underneath and clips [beforeImageView] cleanly along
 * a draggable vertical split line with a centered circular grab handle.
 */
class BeforeAfterCompareView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    val latestImageView: ImageView = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        setBackgroundColor(ContextCompat.getColor(context, R.color.surface_plant_placeholder))
    }

    val beforeImageView: ImageView = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        setBackgroundColor(ContextCompat.getColor(context, R.color.surface_plant_placeholder))
    }

    private var splitFraction: Float = DEFAULT_SPLIT
    var onSplitChangedListener: ((Float) -> Unit)? = null

    private val density = resources.displayMetrics.density

    private val dividerShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(90, 0, 0, 0)
        strokeWidth = 4f * density
        style = Paint.Style.STROKE
    }

    private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        strokeWidth = 2f * density
        style = Paint.Style.STROKE
    }

    private val handleShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(85, 0, 0, 0)
        style = Paint.Style.FILL
    }

    private val handleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    private val handleStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.brand_green)
        strokeWidth = 2f * density
        style = Paint.Style.STROKE
    }

    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.brand_green)
        strokeWidth = 2f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        style = Paint.Style.STROKE
    }

    private val arrowPath = Path()

    init {
        val match = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        addView(latestImageView, match)
        addView(beforeImageView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    fun setSplitFraction(fraction: Float, notifyListener: Boolean = false) {
        val clamped = fraction.coerceIn(MIN_SPLIT, MAX_SPLIT)
        if (clamped == splitFraction) return
        splitFraction = clamped
        invalidate()
        if (notifyListener) {
            onSplitChangedListener?.invoke(clamped)
        }
    }

    fun getSplitFraction(): Float = splitFraction

    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        if (child === beforeImageView && width > 0 && height > 0) {
            val splitX = width * splitFraction
            val saveCount = canvas.save()
            canvas.clipRect(0f, 0f, splitX, height.toFloat())
            val result = super.drawChild(canvas, child, drawingTime)
            canvas.restoreToCount(saveCount)
            return result
        }
        return super.drawChild(canvas, child, drawingTime)
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (width <= 0 || height <= 0) return

        val splitX = width * splitFraction
        val centerY = height / 2f
        val handleRadius = HANDLE_RADIUS_DP * density

        canvas.drawLine(splitX, 0f, splitX, height.toFloat(), dividerShadowPaint)
        canvas.drawLine(splitX, 0f, splitX, height.toFloat(), dividerPaint)

        canvas.drawCircle(splitX, centerY + (2f * density), handleRadius + (1f * density), handleShadowPaint)
        canvas.drawCircle(splitX, centerY, handleRadius, handleFillPaint)
        canvas.drawCircle(splitX, centerY, handleRadius, handleStrokePaint)

        val arrowOffset = 4f * density
        val arrowSize = 4.5f * density
        arrowPath.reset()
        // Left chevron
        arrowPath.moveTo(splitX - arrowOffset, centerY - arrowSize)
        arrowPath.lineTo(splitX - arrowOffset - arrowSize, centerY)
        arrowPath.lineTo(splitX - arrowOffset, centerY + arrowSize)
        // Right chevron
        arrowPath.moveTo(splitX + arrowOffset, centerY - arrowSize)
        arrowPath.lineTo(splitX + arrowOffset + arrowSize, centerY)
        arrowPath.lineTo(splitX + arrowOffset, centerY + arrowSize)
        canvas.drawPath(arrowPath, arrowPaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (width <= 0) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                setSplitFraction(event.x / width.toFloat(), notifyListener = true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                setSplitFraction(event.x / width.toFloat(), notifyListener = true)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    companion object {
        const val MIN_SPLIT = 0.05f
        const val MAX_SPLIT = 0.95f
        private const val DEFAULT_SPLIT = 0.50f
        private const val HANDLE_RADIUS_DP = 19f
    }
}
