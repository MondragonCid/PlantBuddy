package com.system.plantbuddy.ui.glass

import android.annotation.SuppressLint
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator
import com.system.plantbuddy.data.AppPreferences

/**
 * Lightweight iOS-inspired tactile press physics for Liquid Glass controls and cards.
 * Pure visual/haptic enhancement — never interferes with click listeners or presenter logic.
 */
object GlassMotion {

    private const val PRESSED_SCALE = 0.975f
    private const val DOWN_DURATION_MS = 100L
    private const val UP_DURATION_MS = 200L
    private val bounceInterpolator = OvershootInterpolator(1.05f)

    @SuppressLint("ClickableViewAccessibility")
    fun attachSpringPress(view: View, withHaptic: Boolean = true) {
        view.setOnTouchListener { target, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (withHaptic && AppPreferences.isHapticsEnabled(target.context)) {
                        target.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                    target.animate()
                        .scaleX(PRESSED_SCALE)
                        .scaleY(PRESSED_SCALE)
                        .setDuration(DOWN_DURATION_MS)
                        .start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    target.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(UP_DURATION_MS)
                        .setInterpolator(bounceInterpolator)
                        .start()
                }
            }
            false
        }
    }
}
