package com.system.plantbuddy.ui.glass

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.system.plantbuddy.R

/**
 * Living botanical ambient light canvas behind Liquid Glass panels.
 * Automatically adapts between Sunlit Dew Glass (Light) and Smoked Botanical Glass (Dark)
 * using adaptive day/night color tokens so translucent surfaces refract rich organic depth.
 */
class AmbientBotanicalMeshView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val orb1Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val orb2Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val orb3Paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var orb1X = 0f
    private var orb1Y = 0f
    private var orb1Radius = 1f

    private var orb2X = 0f
    private var orb2Y = 0f
    private var orb2Radius = 1f

    private var orb3X = 0f
    private var orb3Y = 0f
    private var orb3Radius = 1f

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return

        val bgTop = ContextCompat.getColor(context, R.color.mesh_bg_top)
        val bgMid = ContextCompat.getColor(context, R.color.mesh_bg_mid)
        val bgBottom = ContextCompat.getColor(context, R.color.mesh_bg_bottom)
        basePaint.shader = LinearGradient(
            0f,
            0f,
            w * 0.35f,
            h.toFloat(),
            intArrayOf(bgTop, bgMid, bgBottom),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )

        val orb1Color = ContextCompat.getColor(context, R.color.mesh_orb_1)
        val orb2Color = ContextCompat.getColor(context, R.color.mesh_orb_2)
        val orb3Color = ContextCompat.getColor(context, R.color.mesh_orb_3)

        orb1X = w * 0.14f
        orb1Y = h * 0.08f
        orb1Radius = maxOf(w, h) * 0.48f
        orb1Paint.shader = RadialGradient(
            orb1X,
            orb1Y,
            orb1Radius,
            intArrayOf(orb1Color, withZeroAlpha(orb1Color)),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )

        orb2X = w * 0.94f
        orb2Y = h * 0.42f
        orb2Radius = maxOf(w, h) * 0.44f
        orb2Paint.shader = RadialGradient(
            orb2X,
            orb2Y,
            orb2Radius,
            intArrayOf(orb2Color, withZeroAlpha(orb2Color)),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )

        orb3X = w * 0.20f
        orb3Y = h * 0.92f
        orb3Radius = maxOf(w, h) * 0.52f
        orb3Paint.shader = RadialGradient(
            orb3X,
            orb3Y,
            orb3Radius,
            intArrayOf(orb3Color, withZeroAlpha(orb3Color)),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.drawRect(0f, 0f, w, h, basePaint)
        canvas.drawCircle(orb1X, orb1Y, orb1Radius, orb1Paint)
        canvas.drawCircle(orb2X, orb2Y, orb2Radius, orb2Paint)
        canvas.drawCircle(orb3X, orb3Y, orb3Radius, orb3Paint)
    }

    private fun withZeroAlpha(color: Int): Int =
        Color.argb(0, Color.red(color), Color.green(color), Color.blue(color))
}
