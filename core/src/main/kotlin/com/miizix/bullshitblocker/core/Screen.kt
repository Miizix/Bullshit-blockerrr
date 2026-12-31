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

    /** The nodes right inside [node], from top to bottom. */
    fun childrenOf(node: Node): List<Node>

    /**
     * The nodes that fill the window, from the outside in, and what is right inside them. Cheap even
     * for apps whose nodes cannot be looked up by id, as is the case with Compose.
     */
    fun outline(): List<Node>

    /** The nodes inside [node] whose pixels come from something like a video player. */
    fun surfacesIn(node: Node): List<Node>
}

data class Node(
    /** The name given to this node by its app, without its package. */
    val name: String? = null,
    val text: String? = null,
    val description: String? = null,
    val isVisible: Boolean = true,
    val isSelected: Boolean = false,
    val isFocused: Boolean = false,
    val isScrollable: Boolean = false,
    /** Whether there is something above what this node shows, that scrolling would reveal. */
    val canScrollBack: Boolean = false,
    val bounds: Bounds = Bounds(0, 0, 0, 0),
)

data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val centerY: Int get() = top + height / 2

    operator fun contains(other: Bounds) =
        other.left >= left && other.top >= top && other.right <= right && other.bottom <= bottom

    fun intersects(other: Bounds) =
        other.left < right && other.right > left && other.top < bottom && other.bottom > top

    fun fillsMostOf(window: Bounds) = window.width > 0 && window.height > 0 &&
        width >= window.width * MOST && height >= window.height * MOST

    private companion object {
        const val MOST = 0.6
    }
}
