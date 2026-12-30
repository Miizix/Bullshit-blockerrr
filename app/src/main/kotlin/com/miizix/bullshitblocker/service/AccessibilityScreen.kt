package com.miizix.bullshitblocker.service

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.miizix.bullshitblocker.core.Bounds
import com.miizix.bullshitblocker.core.Node
import com.miizix.bullshitblocker.core.Screen
import java.util.IdentityHashMap

/** A [Screen] backed by the live window whose root is [root]. Each lookup is a call to the other app. */
class AccessibilityScreen(private val root: AccessibilityNodeInfo) : Screen {

    private val sources = IdentityHashMap<Node, AccessibilityNodeInfo>()

    override val packageName: String = root.packageName?.toString().orEmpty()

    override val bounds: Bounds = root.screenBounds()

    override fun nodesById(viewId: String): List<Node> =
        root.findAccessibilityNodeInfosByViewId(viewId).orEmpty().mapNotNull { it?.toNode() }

    override fun nodesByText(text: String): List<Node> =
        root.findAccessibilityNodeInfosByText(text).orEmpty().mapNotNull { it?.toNode() }

    /** Where a node returned by this screen is now, or null once it is no longer visible. */
    fun currentBounds(node: Node): Bounds? =
        sources[node]?.takeIf { it.refresh() && it.isVisibleToUser }?.screenBounds()

    private fun AccessibilityNodeInfo.toNode() = Node(
        text = text?.toString(),
        description = contentDescription?.toString(),
        isVisible = isVisibleToUser,
        isSelected = isSelected,
        isFocused = isFocused,
        bounds = screenBounds(),
    ).also { sources[it] = this }
}

internal fun AccessibilityNodeInfo.screenBounds(): Bounds {
    val rect = Rect().also(::getBoundsInScreen)
    return Bounds(rect.left, rect.top, rect.right, rect.bottom)
}
