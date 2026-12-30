package com.miizix.bullshitblocker.service

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.os.Build
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.TextView
import com.miizix.bullshitblocker.R
import com.miizix.bullshitblocker.core.Platform
import com.miizix.bullshitblocker.ui.nameRes

/**
 * Covers the screen while the app underneath leaves its short videos, so that not a single one gets
 * watched, and tells the user why.
 *
 * Being an accessibility overlay, it needs no extra permission. To be used on the main thread only.
 */
class BlockOverlay(private val service: AccessibilityService) {
    private val windowManager = service.getSystemService(WindowManager::class.java)
    private var view: View? = null

    fun show(platform: Platform) {
        val view = view ?: add()
        view.findViewById<TextView>(R.id.title).text =
            service.getString(R.string.overlay_title, service.getString(platform.nameRes))
    }

    fun setCount(count: Int) {
        view?.findViewById<TextView>(R.id.count)?.text =
            service.getString(R.string.overlay_count, count)
    }

    fun hide() {
        view?.let(windowManager::removeViewImmediate)
        view = null
    }

    private fun add(): View {
        val newView = LayoutInflater.from(service).inflate(R.layout.block_overlay, null)
        val params = LayoutParams(
            LayoutParams.MATCH_PARENT,
            LayoutParams.MATCH_PARENT,
            LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // Not focusable, or it would receive the back action meant for the app underneath.
            LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            params.fitInsetsTypes = 0
        }
        windowManager.addView(newView, params)
        view = newView
        return newView
    }
}
