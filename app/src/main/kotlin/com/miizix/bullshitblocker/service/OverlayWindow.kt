package com.miizix.bullshitblocker.service

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.os.Build
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams

/**
 * Shows [view] on top of everything, edge to edge. Being an accessibility overlay, it needs no extra
 * permission.
 *
 * It never takes the focus, or it would receive the back action meant for the app underneath.
 * [letTouchesThrough] leaves that app usable: the view only hears that a touch started, through
 * [android.view.MotionEvent.ACTION_OUTSIDE].
 */
internal fun AccessibilityService.addOverlay(view: View, letTouchesThrough: Boolean) {
    var flags = LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN
    if (letTouchesThrough) {
        flags = flags or LayoutParams.FLAG_NOT_TOUCHABLE or LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
    }

    val params = LayoutParams(
        LayoutParams.MATCH_PARENT,
        LayoutParams.MATCH_PARENT,
        LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        flags,
        PixelFormat.TRANSLUCENT,
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        params.layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        params.fitInsetsTypes = 0
    }
    getSystemService(WindowManager::class.java).addView(view, params)
}

internal fun AccessibilityService.removeOverlay(view: View) {
    getSystemService(WindowManager::class.java).removeViewImmediate(view)
}
