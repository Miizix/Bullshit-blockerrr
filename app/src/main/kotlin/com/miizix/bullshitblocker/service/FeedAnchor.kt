package com.miizix.bullshitblocker.service

import android.view.accessibility.AccessibilityNodeInfo
import com.miizix.bullshitblocker.core.Bounds
import kotlin.math.abs

/**
 * A view of a feed whose position tells how far the feed has scrolled. Following a single one costs
 * a single call to the app, however many videos there are.
 *
 * Android only reports the part of a view that is within the [area] of its list, so an edge is only
 * worth something while it is strictly inside.
 */
class FeedAnchor private constructor(
    private val node: AccessibilityNodeInfo,
    private val area: Bounds,
    private var last: Bounds,
) {
    /** How far the feed has moved up since the last call, in pixels, or null if this view is no longer of use. */
    fun measure(): Int? {
        if (!node.refresh() || !node.isVisibleToUser) return null
        val now = node.screenBounds()
        val before = last
        last = now
        val distance = when {
            before.top.isInside() && now.top.isInside() -> before.top - now.top
            before.bottom.isInside() && now.bottom.isInside() -> before.bottom - now.bottom
            else -> return null
        }
        // Lists recycle their views: this one has most likely been moved to another post.
        return distance.takeIf { abs(it) < area.height / 2 }
    }

    /** Whether this view is about to scroll out of sight, given the last distance it covered. */
    fun isLeaving(distance: Int): Boolean {
        val edge = if (last.top.isInside()) last.top else last.bottom
        return if (distance > 0) edge < area.top + area.height / 4 else edge > area.bottom - area.height / 4
    }

    private fun Int.isInside() = isInside(area)

    companion object {
        fun on(node: AccessibilityNodeInfo, area: Bounds): FeedAnchor? {
            if (!node.refresh() || !node.isVisibleToUser) return null
            val bounds = node.screenBounds()
            if (bounds.height == 0 || !bounds.top.isInside(area) && !bounds.bottom.isInside(area)) return null
            return FeedAnchor(node, area, bounds)
        }

        /** Picks the view of [list] that will stay the longest, given the last distance covered. */
        fun inside(list: AccessibilityNodeInfo, distance: Int): FeedAnchor? =
            if (list.refresh()) inside(list, list.screenBounds(), distance, depth = 0) else null

        private fun inside(parent: AccessibilityNodeInfo, area: Bounds, distance: Int, depth: Int): FeedAnchor? {
            val indices = 0 until parent.childCount
            for (i in if (distance > 0) indices.reversed() else indices) {
                val child = parent.getChild(i) ?: continue
                on(child, area)?.let { return it }
                // Taller than the screen: look inside.
                if (child.isVisibleToUser && depth < MAX_DEPTH) {
                    inside(child, area, distance, depth + 1)?.let { return it }
                }
            }
            return null
        }

        private fun Int.isInside(area: Bounds) = this > area.top && this < area.bottom

        private const val MAX_DEPTH = 6
    }
}
