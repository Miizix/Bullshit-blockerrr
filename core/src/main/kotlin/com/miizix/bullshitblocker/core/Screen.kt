package com.miizix.bullshitblocker.core

/** What the detector needs to know about the window in front, without depending on Android. */
interface Screen {
    val packageName: String
    val bounds: Bounds

    /** Nodes whose fully qualified resource name (`package:id/name`) is [viewId]. */
    fun nodesById(viewId: String): List<Node>

    /** Nodes whose text or content description contains [text], ignoring case. */
    fun nodesByText(text: String): List<Node>

    /** The nodes around [node], closest first. */
    fun ancestorsOf(node: Node): List<Node>

    /** The nodes inside [node] whose pixels come from something like a video player. */
    fun surfacesIn(node: Node): List<Node>
}

data class Node(
    val text: String? = null,
    val description: String? = null,
    val isVisible: Boolean = true,
    val isSelected: Boolean = false,
    val isFocused: Boolean = false,
    val isScrollable: Boolean = false,
    val bounds: Bounds = Bounds(0, 0, 0, 0),
)

data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val centerY: Int get() = top + height / 2

    operator fun contains(other: Bounds) =
        other.left >= left && other.top >= top && other.right <= right && other.bottom <= bottom
}
