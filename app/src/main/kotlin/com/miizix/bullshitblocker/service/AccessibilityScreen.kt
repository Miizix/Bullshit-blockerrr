package com.miizix.bullshitblocker.service

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.miizix.bullshitblocker.core.Bounds
import com.miizix.bullshitblocker.core.Lookups
import com.miizix.bullshitblocker.core.Node
import com.miizix.bullshitblocker.core.Screen
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * A [Screen] backed by the live window, or part of a window, whose root is [root].
 *
 * Each lookup is a call to the other app, answered on its main thread. That thread is busy while the
 * app scrolls, so asking one question at a time costs up to a frame each. [load] asks them together.
 */
class AccessibilityScreen(private val root: AccessibilityNodeInfo) : Screen {

    private val sources = Collections.synchronizedMap(IdentityHashMap<Node, AccessibilityNodeInfo>())
    private val foundById = ConcurrentHashMap<String, List<Node>>()
    private val foundByText = ConcurrentHashMap<String, List<Node>>()
    private var hasEverything = false

    override val packageName: String = root.packageName?.toString().orEmpty()

    override val bounds: Bounds = root.screenBounds()

    /** Looks all of this up at once. With [andNothingElse], other lookups will find nothing. */
    fun load(lookups: Lookups, andNothingElse: Boolean = false) {
        inParallel(lookups.ids.map { { nodesById(it) } } + lookups.texts.map { { nodesByText(it) } })
        hasEverything = andNothingElse
    }

    override fun nodesById(viewId: String): List<Node> = foundById[viewId]
        ?: if (hasEverything) {
            emptyList()
        } else {
            root.findAccessibilityNodeInfosByViewId(viewId).toNodes().also { foundById[viewId] = it }
        }

    override fun nodesByText(text: String): List<Node> = foundByText[text]
        ?: if (hasEverything) {
            emptyList()
        } else {
            root.findAccessibilityNodeInfosByText(text).toNodes().also { foundByText[text] = it }
        }

    override fun ancestorsOf(node: Node): List<Node> =
        generateSequence(sources[node]?.parent) { it.parent }.take(MAX_DEPTH).map(::nodeFor).toList()

    override fun childrenOf(node: Node): List<Node> =
        sources[node]?.children().orEmpty().map(::nodeFor).sortedBy { it.bounds.top }

    override fun outline(): List<Node> = buildList {
        fun visit(parent: AccessibilityNodeInfo, depth: Int) {
            parent.children().forEach { child ->
                val node = nodeFor(child).also(::add)
                if (node.isVisible && node.bounds.fillsMostOf(bounds) && depth < MAX_DEPTH) visit(child, depth + 1)
            }
        }
        visit(root, 0)
    }

    /** What [surfacesIn] found. When set beforehand, it does not look any further. */
    var surfaces: List<AccessibilityNodeInfo>? = null

    override fun surfacesIn(node: Node): List<Node> {
        val surfaces = surfaces ?: sources[node]?.let(::findSurfaces).orEmpty().also { surfaces = it }
        // They may have been found in a cache: ask where they are now.
        return surfaces.filter { it.refresh() }.map(::nodeFor)
    }

    /** What [node], returned by this screen, stands for. */
    fun sourceOf(node: Node): AccessibilityNodeInfo? = sources[node]

    /** The opposite of [sourceOf]. */
    fun nodeFor(source: AccessibilityNodeInfo) = Node(
        name = source.viewIdResourceName?.substringAfterLast('/'),
        text = source.text?.toString(),
        description = source.contentDescription?.toString(),
        isVisible = source.isVisibleToUser,
        isSelected = source.isSelected,
        isFocused = source.isFocused,
        isScrollable = source.isScrollable,
        canScrollBack = source.canScrollBack,
        bounds = source.screenBounds(),
    ).also { sources[it] = source }

    private fun List<AccessibilityNodeInfo?>?.toNodes() = orEmpty().filterNotNull().map(::nodeFor)

    private fun findSurfaces(list: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        fun MutableList<AccessibilityNodeInfo>.addSurfacesOf(node: AccessibilityNodeInfo, depth: Int) {
            if (!node.isVisibleToUser || depth > MAX_DEPTH) return
            if (node.isSurface) add(node)
            node.children().forEach { addSurfacesOf(it, depth + 1) }
        }
        return inParallel(list.children().map { post -> { buildList { addSurfacesOf(post, 0) } } }).flatten()
    }

    private companion object {
        const val MAX_DEPTH = 40

        val readers = Executors.newFixedThreadPool(6) { Thread(it, "screen-reader").apply { isDaemon = true } }

        fun <T> inParallel(questions: List<() -> T>): List<T> =
            questions.map { readers.submit(Callable { it() }) }.map { it.getOrThrow() }

        fun <T> Future<T>.getOrThrow(): T = try {
            get()
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        }
    }
}

/** Whether this view shows pixels that something else draws, which in a feed means a video is playing. */
internal val AccessibilityNodeInfo.isSurface: Boolean
    get() = className == "android.view.TextureView" || className == "android.view.SurfaceView"

internal val AccessibilityNodeInfo.canScrollBack: Boolean
    get() = AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD in actionList

/** A copy for another thread to use: refreshing a node while someone else reads it is not safe. */
@Suppress("DEPRECATION") // Its replacement requires Android 11.
internal fun AccessibilityNodeInfo.copy(): AccessibilityNodeInfo = AccessibilityNodeInfo.obtain(this)

internal fun AccessibilityNodeInfo.children(): List<AccessibilityNodeInfo> =
    (0 until childCount).mapNotNull(::getChild)

internal fun AccessibilityNodeInfo.screenBounds(): Bounds {
    val rect = Rect().also(::getBoundsInScreen)
    return rect.toBounds()
}

internal fun Rect.toBounds() = Bounds(left, top, right, bottom)
