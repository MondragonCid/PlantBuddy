package com.system.plantbuddy.ui

import android.content.res.Configuration
import android.graphics.Color
import android.view.View
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding

fun AppCompatActivity.isSystemNightMode(): Boolean {
    val nightModeFlags = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
    return nightModeFlags == Configuration.UI_MODE_NIGHT_YES
}

fun AppCompatActivity.configureEdgeToEdge(isDarkBackground: Boolean) {
    val effectiveDark = isDarkBackground || isSystemNightMode()
    val barStyle = if (effectiveDark) {
        SystemBarStyle.dark(Color.TRANSPARENT)
    } else {
        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
    }
    enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
}

fun View.applyEdgeToEdgePadding(includeIme: Boolean = false) {
    val initialLeft = paddingLeft
    val initialTop = paddingTop
    val initialRight = paddingRight
    val initialBottom = paddingBottom

    val baseTypes = WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
    val insetTypes = if (includeIme) {
        baseTypes or WindowInsetsCompat.Type.ime()
    } else {
        baseTypes
    }

    ViewCompat.setOnApplyWindowInsetsListener(this) { view, windowInsets ->
        val insets = windowInsets.getInsets(insetTypes)
        view.updatePadding(
            left = initialLeft + insets.left,
            top = initialTop + insets.top,
            right = initialRight + insets.right,
            bottom = initialBottom + insets.bottom,
        )
        windowInsets
    }
    ViewCompat.requestApplyInsets(this)
}

fun View.applyImeBottomPadding() {
    val initialBottom = paddingBottom
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, windowInsets ->
        val imeBottom = windowInsets.getInsets(WindowInsetsCompat.Type.ime()).bottom
        val navBottom = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
        val extraBottom = (imeBottom - navBottom).coerceAtLeast(0)
        view.updatePadding(bottom = initialBottom + extraBottom)
        windowInsets
    }
    ViewCompat.requestApplyInsets(this)
}

fun AppCompatActivity.hideKeyboard(anchorView: View) {
    WindowCompat.getInsetsController(window, anchorView).hide(WindowInsetsCompat.Type.ime())
}
