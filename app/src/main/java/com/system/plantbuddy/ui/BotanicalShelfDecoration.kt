package com.system.plantbuddy.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.system.plantbuddy.R

/**
 * Draws architectural wooden botanical shelf ledges beneath every 2-column row
 * in a [RecyclerView] using adaptive Light (Sunlit Honey Oak) and Dark (Smoked Walnut) tokens.
 */
class BotanicalShelfDecoration(context: Context) : RecyclerView.ItemDecoration() {

    private val density = context.resources.displayMetrics.density

    private val topBevelHeight = 5f * density
    private val frontLipHeight = 10f * density
    private val bracketWidth = 14f * density
    private val bracketHeight = 7f * density
    private val bracketInset = 24f * density
    private val shadowHeight = 12f * density
    private val shelfOverlapPx = 3f * density
    private val shelfOverhangPx = 4f * density
    private val rowBottomSpacingPx = (26f * density).toInt()
    private val rowTopSpacingPx = (2f * density).toInt()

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
    private val rowBottoms = LinkedHashMap<Int, Float>()

    override fun getItemOffsets(
        outRect: Rect,
        view: View,
        parent: RecyclerView,
        state: RecyclerView.State,
    ) {
        outRect.top = rowTopSpacingPx
        outRect.bottom = rowBottomSpacingPx
    }

    override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        val childCount = parent.childCount
        if (childCount == 0 || parent.width <= 0) return

        rowBottoms.clear()
        for (i in 0 until childCount) {
            val child = parent.getChildAt(i)
            val adapterPos = parent.getChildAdapterPosition(child)
            val rowKey = if (adapterPos != RecyclerView.NO_POSITION) {
                adapterPos / SPAN_COUNT
            } else {
                -((child.top / (16 * density).toInt().coerceAtLeast(1)) + 1)
            }
            val childBottom = child.bottom + child.translationY
            val existing = rowBottoms[rowKey]
            if ((existing == null) || (childBottom > existing)) {
                rowBottoms[rowKey] = childBottom
            }
        }

        val minMargin = 10f * density
        val shelfLeft = (parent.paddingLeft - shelfOverhangPx).coerceAtLeast(minMargin)
        val shelfRight = (parent.width - parent.paddingRight + shelfOverhangPx)
            .coerceAtMost(parent.width - minMargin)
        if (shelfRight <= shelfLeft) return

        val topRadius = 5f * density
        val frontRadius = 5f * density
        val bracketRadius = 4f * density

        for (rowBottom in rowBottoms.values) {
            val topBevelTop = rowBottom - shelfOverlapPx
            val frontTop = topBevelTop + topBevelHeight - (1f * density)
            val frontBottom = frontTop + frontLipHeight

            // 1. Soft wall drop shadow underneath the plank
            shadowPaint.shader = LinearGradient(
                0f,
                frontBottom - (1f * density),
                0f,
                frontBottom + shadowHeight,
                shadowColor,
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP,
            )
            tempRect.set(
                shelfLeft + (6f * density),
                frontBottom - (1f * density),
                shelfRight - (6f * density),
                frontBottom + shadowHeight,
            )
            canvas.drawRoundRect(tempRect, frontRadius, frontRadius, shadowPaint)

            // 2. Two subtle wooden shelf brackets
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

            // 4. Front plank face with gentle vertical wood gradient + subtle edge hairline
            frontLipPaint.shader = LinearGradient(
                0f,
                frontTop,
                0f,
                frontBottom,
                woodFrontTopColor,
                woodFrontBottomColor,
                Shader.TileMode.CLAMP,
            )
            tempRect.set(shelfLeft, frontTop, shelfRight, frontBottom)
            canvas.drawRoundRect(tempRect, frontRadius, frontRadius, frontLipPaint)
            canvas.drawRoundRect(tempRect, frontRadius, frontRadius, edgeStrokePaint)
        }
    }

    companion object {
        private const val SPAN_COUNT = 2
    }
}
