package com.miizix.bullshitblocker.service

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.miizix.bullshitblocker.core.Bounds
import com.miizix.bullshitblocker.core.Node
import com.miizix.bullshitblocker.core.Screen

/** A [Screen] backed by the live window whose root is [root]. Each lookup is a call to the other app. */
class AccessibilityScreen(private val root: AccessibilityNodeInfo) : Screen {

    override val packageName: String = root.packageName?.toString().orEmpty()

    override val bounds: Bounds = root.screenBounds()

    override fun nodesById(viewId: String): List<Node> =
        root.findAccessibilityNodeInfosByViewId(viewId).orEmpty().mapNotNull { it?.toNode() }

    override fun nodesByText(text: String): List<Node> =
        root.findAccessibilityNodeInfosByText(text).orEmpty().mapNotNull { it?.toNode() }

    private fun AccessibilityNodeInfo.toNode() = Node(
        text = text?.toString(),
        description = contentDescription?.toString(),
        isVisible = isVisibleToUser,
        isSelected = isSelected,
        isFocused = isFocused,
        bounds = screenBounds(),
    )

    private fun AccessibilityNodeInfo.screenBounds(): Bounds {
        val rect = Rect().also(::getBoundsInScreen)
        return Bounds(rect.left, rect.top, rect.right, rect.bottom)
    }
}
