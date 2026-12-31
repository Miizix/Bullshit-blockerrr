package com.miizix.bullshitblocker.service

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import com.miizix.bullshitblocker.core.HomeFeedPolicy
import com.miizix.bullshitblocker.core.Platform
import com.miizix.bullshitblocker.core.ScrollBack
import com.miizix.bullshitblocker.core.ShortVideoDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Keeps the home feed of an app behind a screen of ours. That screen does not move, and the feed
 * cannot be scrolled through it: unlike [FeedGuard], there is nothing to chase.
 *
 * [look] recognises the page, [follow] notices that it is gone or was scrolled, without waiting for
 * the next look. [requestLook] asks for one.
 */
class HomeGuard(private val service: AccessibilityService, private val requestLook: () -> Unit) {

    /** [list] is for [follow] alone. [mayScroll] is false when it wrongly claims that it was scrolled. */
    private class LiveHome(val windowId: Int, val list: AccessibilityNodeInfo, val mayScroll: Boolean)

    private val cover = HomeCover(service, ::onTouchOutside)
    private val policy = HomeFeedPolicy()
    private val live = MutableStateFlow<LiveHome?>(null)
    private val wakeUps = Channel<Unit>(Channel.CONFLATED)
    @Volatile private var touchedAt = -ALERT_MS

    val isActive: Boolean get() = live.value != null

    /** Whether the user has just touched the rest of the app, which is likely to open another page. */
    val isAlert: Boolean get() = isActive && SystemClock.uptimeMillis() - touchedAt < ALERT_MS

    fun isIn(window: AppWindow) = live.value?.windowId == window.id

    /** See [HomeCover.isSuspended]. */
    fun suspend(isSuspended: Boolean) {
        cover.isSuspended = isSuspended
    }

    /** Hides the feed if [screen], read from [window], is a home page. Returns false if it is not. */
    suspend fun look(window: AppWindow, screen: AccessibilityScreen, blocked: Set<Platform>): Boolean {
        val home = ShortVideoDetector.homeFeed(screen, blocked) ?: return false
        val list = screen.sourceOf(home.list) ?: return false
        val decision = policy.onLook(home.stories, home.list.canScrollBack, SystemClock.uptimeMillis())

        live.value = LiveHome(window.id, list.copy(), mayScroll = !(home.list.canScrollBack && decision.showStories))
        withContext(Dispatchers.Main) {
            if (decision.showStories) cover.show(home.area, home.stories) else cover.showWithoutStories(home.area)
            cover.setInFront(window.hiddenBy)
        }
        when (decision.scrollBack) {
            ScrollBack.ONE_PAGE -> list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
            ScrollBack.HOME_TAB -> screen.sourceOf(home.tab)?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            null -> Unit
        }
        return true
    }

    /** To be called over and over, for as long as the service runs. */
    suspend fun follow() {
        val home = live.filterNotNull().first()
        val window = service.appWindows().find { it.id == home.windowId }
            ?: service.unlistedWindow()?.takeIf { it.id == home.windowId }
        when {
            window == null -> clear()
            window.isHidden -> withContext(Dispatchers.Main) { cover.setInFront(window.hiddenBy) }
            !home.list.refresh() || !home.list.isVisibleToUser -> {
                clear()
                requestLook()
            }
            else -> {
                val wasScrolled = home.mayScroll && home.list.canScrollBack
                withContext(Dispatchers.Main) {
                    cover.setInFront(window.hiddenBy)
                    if (wasScrolled) cover.hideStories()
                }
                if (wasScrolled) requestLook()
            }
        }
        withTimeoutOrNull(if (isAlert) PAUSE_WHEN_ALERT_MS else PAUSE_MS) { wakeUps.receive() }
    }

    /** Another page took over. */
    suspend fun clear() {
        if (!isActive) return
        live.value = null
        policy.reset()
        withContext(Dispatchers.Main) { cover.hide() }
    }

    /** Same as [clear], when the service stops. */
    fun close() {
        live.value = null
        policy.reset()
        cover.hide()
    }

    private fun onTouchOutside() {
        touchedAt = SystemClock.uptimeMillis()
        wakeUps.trySend(Unit)
        requestLook()
    }

    private companion object {
        /** A touch interrupts this. */
        const val PAUSE_MS = 100L
        const val PAUSE_WHEN_ALERT_MS = 16L

        /** Time for a page to open, or for the feed to come to rest. */
        const val ALERT_MS = 1_500L
    }
}
