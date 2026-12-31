package com.miizix.bullshitblocker.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.miizix.bullshitblocker.core.Bounds

/** A window of an app that is at least partly on screen. */
class AppWindow(
    val id: Int,
    private val bounds: Bounds,
    /** Whether back gestures go to this window. */
    val isActive: Boolean,
    /** Whether another app can be used next to it, in split screen or in a floating window. */
    val sharesScreen: Boolean,
    /** Where other windows are in front of this one. */
    val hiddenBy: List<Bounds>,
    private val findRoot: () -> AccessibilityNodeInfo?,
) {
    val isHidden: Boolean get() = hiddenBy.any { bounds in it }
    val root: AccessibilityNodeInfo? get() = findRoot()
}

/** The windows of apps, from front to back. Cheap: Android caches them until they change. */
internal fun AccessibilityService.appWindows(): List<AppWindow> {
    val screen = resources.displayMetrics.let { it.widthPixels.toLong() * it.heightPixels }
    val inFront = mutableListOf<Bounds>()
    val apps = mutableListOf<AppWindow>()

    windows.sortedByDescending { it.layer }.forEach { window ->
        val bounds = Rect().also(window::getBoundsInScreen).toBounds()
        val area = bounds.width.toLong() * bounds.height
        if (window.type == AccessibilityWindowInfo.TYPE_APPLICATION && !window.isInPictureInPictureMode) {
            apps += AppWindow(
                window.id,
                bounds,
                isActive = window.isActive,
                sharesScreen = area < screen * MAX_SHARED_SIZE,
                hiddenBy = inFront.toList(),
                findRoot = window::getRoot,
            )
        }
        val hidesApps = when (window.type) {
            AccessibilityWindowInfo.TYPE_APPLICATION, AccessibilityWindowInfo.TYPE_INPUT_METHOD -> true
            // The notification shade does, but the status and navigation bars are see-through. Once
            // closed, it may still be listed as large as it was.
            AccessibilityWindowInfo.TYPE_SYSTEM -> area > screen * MIN_SHADE_SIZE && (window.isActive || window.isFocused)
            else -> false
        }
        if (hidesApps) inFront += bounds
    }
    return apps
}

/** The window the user is in, if it is so new that Android does not list it yet. */
internal fun AccessibilityService.unlistedWindow(): AppWindow? {
    val root = rootInActiveWindow?.takeIf { root -> windows.none { it.id == root.windowId } } ?: return null
    return AppWindow(root.windowId, root.screenBounds(), isActive = true, sharesScreen = false, hiddenBy = emptyList()) { root }
}

private const val MAX_SHARED_SIZE = 0.8
private const val MIN_SHADE_SIZE = 0.25
