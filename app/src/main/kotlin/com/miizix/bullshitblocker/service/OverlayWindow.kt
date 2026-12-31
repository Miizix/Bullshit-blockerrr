package com.miizix.bullshitblocker.service

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import com.miizix.bullshitblocker.core.Bounds

/** What happens to the touches that land on an overlay. */
internal enum class Touches { TAKEN, THROUGH }

/**
 * Shows [view] on top of everything, edge to edge or within [bounds]. Being an accessibility overlay,
 * it needs no extra permission.
 *
 * It never takes the focus, or it would receive the back action meant for the app underneath. The view
 * hears that a touch it does not get has started, through [android.view.MotionEvent.ACTION_OUTSIDE].
 */
internal fun AccessibilityService.addOverlay(view: View, touches: Touches, bounds: Bounds? = null) {
    getSystemService(WindowManager::class.java).addView(view, overlayParams(touches, bounds))
}

/** Changes what was given to [addOverlay]. */
internal fun AccessibilityService.moveOverlay(view: View, touches: Touches, bounds: Bounds) {
    val current = view.layoutParams as LayoutParams
    val next = overlayParams(touches, bounds)
    if (current.x == next.x && current.y == next.y && current.width == next.width &&
        current.height == next.height && current.flags == next.flags
    ) {
        return
    }
    getSystemService(WindowManager::class.java).updateViewLayout(view, next)
}

internal fun AccessibilityService.removeOverlay(view: View) {
    getSystemService(WindowManager::class.java).removeViewImmediate(view)
}

@SuppressLint("RtlHardcoded") // Bounds are counted from the left, whatever the language.
private fun overlayParams(touches: Touches, bounds: Bounds?): LayoutParams {
    var flags = LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN or
        LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
    if (touches == Touches.THROUGH) flags = flags or LayoutParams.FLAG_NOT_TOUCHABLE
    // Otherwise, coordinates may start below the status bar.
    if (bounds != null) flags = flags or LayoutParams.FLAG_LAYOUT_NO_LIMITS

    return LayoutParams(
        bounds?.width ?: LayoutParams.MATCH_PARENT,
        bounds?.height ?: LayoutParams.MATCH_PARENT,
        LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        flags,
        PixelFormat.TRANSLUCENT,
    ).apply {
        if (bounds != null) {
            gravity = Gravity.TOP or Gravity.LEFT
            x = bounds.left
            y = bounds.top
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            fitInsetsTypes = 0
        }
    }
}
