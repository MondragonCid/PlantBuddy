package com.system.plantbuddy.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.system.plantbuddy.R

/**
 * Stationary full-width architectural wooden shelf plank drawn underneath horizontal
 * member plant carousels. Uses the exact same adaptive Light (Sunlit Honey Oak) and
 * Dark (Smoked Walnut) tokens and geometry as [BotanicalShelfDecoration].
 */
class WoodenShelfPlankView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density

    private val topBevelHeight = 5f * density
    private val frontLipHeight = 10f * density
    private val bracketWidth = 14f * density
    private val bracketHeight = 7f * density
    private val bracketInset = 24f * density
    private val shadowHeight = 12f * density
    private val defaultHeightPx = (28f * density).toInt()

    private val woodTopColor = ContextCompat.getColor(context, R.color.shelf_wood_top)
    private val woodFrontTopColor = ContextCompat.getColor(context, R.color.shelf_wood_front)
    private val woodFrontBottomColor = ContextCompat.getColor(context, R.color.shelf_wood_front_bottom)
    private val woodEdgeColor = ContextCompat.getColor(context, R.color.shelf_wood_edge)
    private val bracketColor = ContextCompat.getColor(context, R.color.shelf_bracket)
    private val shadowColor = ContextCompat.getColor(context, R.color.shelf_shadow)

    private val topBevelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = woodTopColor
        style = Paint.Style.FILL
    }

    private val frontLipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val edgeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = woodEdgeColor
        strokeWidth = 1f * density
        style = Paint.Style.STROKE
    }

    private val bracketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = bracketColor
        style = Paint.Style.FILL
    }

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val tempRect = RectF()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = resolveSize(defaultHeightPx, heightMeasureSpec)
        setMeasuredDimension(width, height)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val frontTop = topBevelHeight - (1f * density)
        val frontBottom = frontTop + frontLipHeight

        shadowPaint.shader = LinearGradient(
            0f,
            frontBottom - (1f * density),
            0f,
            frontBottom + shadowHeight,
            shadowColor,
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP,
        )
        frontLipPaint.shader = LinearGradient(
            0f,
            frontTop,
            0f,
            frontBottom,
            woodFrontTopColor,
            woodFrontBottomColor,
            Shader.TileMode.CLAMP,
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val shelfLeft = paddingLeft.toFloat()
        val shelfRight = (width - paddingRight).toFloat()
        if (shelfRight <= shelfLeft) return

        val topBevelTop = 0f
        val frontTop = topBevelTop + topBevelHeight - (1f * density)
        val frontBottom = frontTop + frontLipHeight
        val topRadius = 5f * density
        val frontRadius = 5f * density
        val bracketRadius = 4f * density

        // 1. Soft wall drop shadow underneath the plank
        tempRect.set(
            shelfLeft + (6f * density),
            frontBottom - (1f * density),
            shelfRight - (6f * density),
            frontBottom + shadowHeight,
        )
        canvas.drawRoundRect(tempRect, frontRadius, frontRadius, shadowPaint)

        // 2. Twin wooden shelf brackets
        val leftBracketStart = shelfLeft + bracketInset
        tempRect.set(
            leftBracketStart,
            frontBottom - (2f * density),
            leftBracketStart + bracketWidth,
            frontBottom + bracketHeight,
        )
        canvas.drawRoundRect(tempRect, bracketRadius, bracketRadius, bracketPaint)

        val rightBracketEnd = shelfRight - bracketInset
        tempRect.set(
            rightBracketEnd - bracketWidth,
            frontBottom - (2f * density),
            rightBracketEnd,
            frontBottom + bracketHeight,
        )
        canvas.drawRoundRect(tempRect, bracketRadius, bracketRadius, bracketPaint)

        // 3. Beveled top surface of the shelf plank
        tempRect.set(
            shelfLeft + (2f * density),
            topBevelTop,
            shelfRight - (2f * density),
            frontTop + (2f * density),
        )
        canvas.drawRoundRect(tempRect, topRadius, topRadius, topBevelPaint)

        // 4. Front plank face with vertical wood gradient + subtle edge hairline
        tempRect.set(shelfLeft, frontTop, shelfRight, frontBottom)
        canvas.drawRoundRect(tempRect, frontRadius, frontRadius, frontLipPaint)
        canvas.drawRoundRect(tempRect, frontRadius, frontRadius, edgeStrokePaint)
    }
}
