package com.miizix.bullshitblocker.service

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import com.miizix.bullshitblocker.core.Bounds
import com.miizix.bullshitblocker.core.CoverPlanner
import com.miizix.bullshitblocker.core.Feed
import com.miizix.bullshitblocker.core.Platform
import com.miizix.bullshitblocker.core.ShortVideoDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Keeps the videos of a feed hidden, with three things going on at once:
 *  - [scan] and [rescan] look for videos, which takes several frames;
 *  - [follow] keeps reading how far the feed has scrolled, which takes about one;
 *  - [FeedCover] draws on every frame, from what [CoverPlanner] makes of the other two.
 *
 * [requestScan] is called whenever there may be something new to look for.
 */
class FeedGuard(private val service: AccessibilityService, private val requestScan: () -> Unit) {

    /** The nodes are for [follow] alone. */
    private class LiveFeed(
        val windowId: Int,
        val list: AccessibilityNodeInfo?,
        val landmark: AccessibilityNodeInfo?,
        val area: Bounds,
    )

    private val planner = CoverPlanner(service.resources.displayMetrics.density)
    private val cover = FeedCover(service, planner, ::onTouch)
    private val live = MutableStateFlow<LiveFeed?>(null)
    private val wakeUps = Channel<Unit>(Channel.CONFLATED)

    // Only used by scans, one at a time.
    private var knownList: AccessibilityNodeInfo? = null
    private var surfaces = emptyList<AccessibilityNodeInfo>()
    private var surfacesFoundAt = 0L
    private var fullScanAt = 0L

    // Only used by follow().
    private var anchor: FeedAnchor? = null
    private var anchoredList: AccessibilityNodeInfo? = null
    private var lastDistance = 0
    private var hiddenBy = emptyList<Bounds>()

    val isActive: Boolean get() = live.value != null
    val isMoving: Boolean get() = isActive && !planner.isStill(System.nanoTime())

    /** See [FeedCover.isSuspended]. */
    fun suspend(isSuspended: Boolean) {
        cover.isSuspended = isSuspended
    }

    fun isIn(window: AppWindow) = live.value?.windowId == window.id

    /** Looks for a feed in [window], whose content has been loading into [screen] since [start]. */
    suspend fun scan(window: AppWindow, screen: AccessibilityScreen, blocked: Set<Platform>, start: Long): Boolean {
        val known = knownList?.takeIf { isIn(window) && it.refresh() && it.isVisibleToUser }
        val lookForSurfaces = !isMoving || start - surfacesFoundAt > SURFACES_WHILE_MOVING
        if (lookForSurfaces) {
            // Otherwise, recycled views would be taken for what they used to be.
            if (known != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) service.clearCachedSubtree(known)
        } else {
            screen.surfaces = surfaces
        }

        val feed = ShortVideoDetector.feed(screen, blocked, known?.let(screen::nodeFor)) ?: return false
        if (lookForSurfaces) {
            surfaces = screen.surfaces.orEmpty()
            surfacesFoundAt = start
        }
        fullScanAt = System.nanoTime()
        publish(feed, screen, window, start)
        return true
    }

    /**
     * Looks for videos in the feed already known, skipping everything else. Returns false when a
     * proper [scan] is due instead.
     */
    suspend fun rescan(blocked: Set<Platform>): Boolean {
        val start = System.nanoTime()
        val live = live.value ?: return false
        val list = knownList ?: return false
        // Only while it scrolls: a touch may also open something else.
        if (!planner.isScrolling(start) || start - fullScanAt > FULL_SCAN_WHILE_MOVING) return false
        if (!list.refresh() || !list.isVisibleToUser) return false

        val screen = AccessibilityScreen(list)
        screen.surfaces = surfaces
        screen.load(ShortVideoDetector.lookupsInFeed(screen.packageName, blocked), andNothingElse = true)
        val feed = ShortVideoDetector.feed(screen, blocked, screen.nodeFor(list)) ?: return false
        planner.onScan(start, System.nanoTime(), live.area, feed.videos, isComplete = true)
        withContext(Dispatchers.Main) { cover.update() }
        return true
    }

    private suspend fun publish(feed: Feed, screen: AccessibilityScreen, window: AppWindow, start: Long) {
        planner.onScan(start, System.nanoTime(), feed.area, feed.videos, isComplete = feed.list != null)
        knownList = feed.list?.let(screen::sourceOf)
        live.value = LiveFeed(
            window.id,
            knownList?.copy(),
            feed.landmark?.let(screen::sourceOf)?.copy(),
            feed.area,
        )
        withContext(Dispatchers.Main) { cover.show(window.hiddenBy) }
    }

    /** Uncovers everything: the feed is gone. */
    suspend fun clear() {
        if (!isActive) return
        live.value = null
        planner.clear()
        withContext(Dispatchers.Main) { cover.hide() }
    }

    /** Same as [clear], when the service stops. */
    fun close() {
        live.value = null
        planner.clear()
        cover.hide()
    }

    private fun onTouch() {
        planner.onTouch(System.nanoTime())
        cover.update()
        wakeUps.trySend(Unit)
        requestScan()
    }

    /** Follows the feed as it scrolls. To be called over and over, for as long as the service runs. */
    suspend fun follow() {
        val feed = live.filterNotNull().first()
        val window = service.appWindows().find { it.id == feed.windowId }
            ?: service.unlistedWindow()?.takeIf { it.id == feed.windowId }
            ?: return clear()

        // Covers must not hide the notification shade, the keyboard or the other half of the screen.
        if (window.hiddenBy != hiddenBy) {
            hiddenBy = window.hiddenBy
            withContext(Dispatchers.Main) { if (isActive) cover.show(window.hiddenBy) }
        }
        if (!window.isHidden && !followOnce(feed)) {
            // Another page took its place. If not, the next scan will bring it back.
            clear()
            requestScan()
            return
        }
        if (isMoving) delay(PAUSE_MS) else withTimeoutOrNull(REST_MS) { wakeUps.receive() }
    }

    /** Returns false if the feed is no longer there. */
    private fun followOnce(feed: LiveFeed): Boolean {
        if (feed.list != anchoredList) anchor = null
        val current = anchor
        val distance = current?.let(::measure)
        if (distance != null && (distance == 0 || !current.isLeaving(distance))) return true

        val next = (if (feed.list != null) FeedAnchor.inside(feed.list, lastDistance) else null)
            ?: feed.landmark?.let { FeedAnchor.on(it, feed.area) }
            ?: return false
        when {
            // How far the feed moved while the next one was being picked would be lost otherwise.
            distance != null -> measure(current)
            current != null -> planner.onLost(System.nanoTime())
        }
        anchor = next
        anchoredList = feed.list
        if (distance == null) requestScan()
        return true
    }

    private fun measure(anchor: FeedAnchor): Int? {
        val askedAt = System.nanoTime()
        val distance = anchor.measure() ?: return null
        planner.onScroll(cover.lastFrameBefore(System.nanoTime()), distance, askedAt)
        if (distance != 0) {
            lastDistance = distance
            requestScan()
        }
        return distance
    }

    private companion object {
        /** Lets the app breathe between two questions. */
        const val PAUSE_MS = 4L

        /** A touch interrupts this. */
        const val REST_MS = 80L

        // While the feed moves, in nanoseconds.
        const val FULL_SCAN_WHILE_MOVING = 1_000_000_000L
        const val SURFACES_WHILE_MOVING = 500_000_000L
    }
}
