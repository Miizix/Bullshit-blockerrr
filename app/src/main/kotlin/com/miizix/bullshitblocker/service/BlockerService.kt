package com.miizix.bullshitblocker.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import com.miizix.bullshitblocker.BlockerApp
import com.miizix.bullshitblocker.MainActivity
import com.miizix.bullshitblocker.core.Detection
import com.miizix.bullshitblocker.core.Exit
import com.miizix.bullshitblocker.core.ExitPolicy
import com.miizix.bullshitblocker.core.Node
import com.miizix.bullshitblocker.core.Platform
import com.miizix.bullshitblocker.core.ShortVideoDetector
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Watches the apps the user chose to block and leaves short videos as soon as they show up.
 *
 * The accessibility API is the only one that can tell Reels from the rest of Instagram: usage stats
 * and VPNs only see whole apps.
 */
class BlockerService : AccessibilityService() {
    private val store by lazy { (application as BlockerApp).store }
    private val overlay by lazy { BlockOverlay(this) }
    private val feedCover by lazy { FeedCover(this) }
    private val exitPolicy = ExitPolicy()

    /** Conflated: apps send events in bursts, and only what is on screen now matters. */
    private val inspectionRequests = Channel<Unit>(Channel.CONFLATED)

    @Volatile private var blocked = emptySet<Platform>()
    private var scope: CoroutineScope? = null
    private var hideOverlay: Job? = null
    private var recheck: Job? = null

    override fun onServiceConnected() {
        scope?.cancel()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { scope ->
            scope.launch {
                store.blockedPlatforms.collect { platforms ->
                    blocked = platforms
                    watch(ShortVideoDetector.packagesToWatch(platforms))
                    inspectionRequests.trySend(Unit)
                }
            }
            // Off the main thread: reading the screen blocks until the other app answers.
            scope.launch(Dispatchers.Default) {
                watchScreen()
            }
            scope.launch {
                // Not collectLatest: publishing the report changes the state, which would cancel us.
                ScreenAnalysis.state.collect { if (it == ScreenAnalysis.State.Waiting) analyzeScreen() }
            }
        }
        _isRunning.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        inspectionRequests.trySend(Unit)
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        _isRunning.value = false
        scope?.cancel()
        scope = null
        overlay.hide()
        feedCover.show(emptyList())
        return false
    }

    private fun watch(packages: Set<String>) {
        val info = serviceInfo ?: return
        // Android takes an empty list as "every app", so fall back to watching only ourselves.
        info.packageNames = packages.ifEmpty { setOf(packageName) }.toTypedArray()
        serviceInfo = info
    }

    private suspend fun watchScreen() {
        while (true) {
            inspectionRequests.receive()
            var feed = inspectScreen()
            // Covers have to follow the feed as it scrolls, and to go away with it. Apps report
            // neither well enough, so keep looking. Other apps' events don't even reach us.
            while (feed != null) {
                delay(FOLLOW_MS)
                feed = if (inspectionRequests.tryReceive().isSuccess) inspectScreen() else follow(feed)
            }
        }
    }

    private class Feed(val screen: AccessibilityScreen, val videos: List<Node>)

    /** Leaves short videos, or covers those that play inside a feed and returns that feed. */
    private suspend fun inspectScreen(): Feed? {
        val screen = rootInActiveWindow?.let(::AccessibilityScreen)
        val detection = screen?.let { ShortVideoDetector.detect(it, blocked) }
        val videos = if (screen == null || detection != null) {
            emptyList()
        } else {
            ShortVideoDetector.feedVideos(screen, blocked)
        }
        withContext(Dispatchers.Main) { feedCover.show(videos.map { it.bounds }) }
        detection?.let { onDetection(it) }
        return if (screen == null || videos.isEmpty()) null else Feed(screen, videos)
    }

    /** Much cheaper than [inspectScreen] for the app being watched: it only looks at known videos. */
    private suspend fun follow(feed: Feed): Feed? {
        val bounds = if (rootInActiveWindow?.packageName == feed.screen.packageName) {
            feed.videos.mapNotNull(feed.screen::currentBounds).filter { it.height > 0 }
        } else {
            emptyList()
        }
        withContext(Dispatchers.Main) { feedCover.show(bounds) }
        return feed.takeIf { bounds.isNotEmpty() }
    }

    private suspend fun onDetection(detection: Detection) {
        val decision = exitPolicy.onDetection(detection, SystemClock.uptimeMillis())

        withContext(Dispatchers.Main) {
            decision.exit?.let { leave(detection, it) }
            if (decision.isNewBlock) recordBlock(detection.platform)
            recheck?.cancel()
            recheck = scope?.launch {
                delay(decision.recheckInMs)
                inspectionRequests.trySend(Unit)
            }
        }
    }

    private fun leave(detection: Detection, exit: Exit) {
        overlay.show(detection.platform)
        performGlobalAction(
            when (exit) {
                Exit.BACK -> GLOBAL_ACTION_BACK
                Exit.HOME -> GLOBAL_ACTION_HOME
            },
        )
        hideOverlay?.cancel()
        hideOverlay = scope?.launch {
            delay(OVERLAY_MS)
            overlay.fadeOut()
        }
    }

    private fun recordBlock(platform: Platform) {
        scope?.launch {
            val today = LocalDate.now()
            overlay.setCount(platform, store.recordBlock(today).countOn(today))
        }
    }

    private suspend fun analyzeScreen() {
        delay(ScreenAnalysis.DELAY_MS)
        // The app may still be opening.
        withTimeoutOrNull(5_000) { while (rootInActiveWindow == null) delay(250) }
        withContext(Dispatchers.Default) { ScreenAnalysis.complete(rootInActiveWindow) }
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    companion object {
        /**
         * Long enough to read the phrase, and longer than [ExitPolicy.REACTION_MS] so that the
         * screen stays covered between attempts.
         */
        private const val OVERLAY_MS = 3_000L

        /** How often covers catch up with the feed. */
        private const val FOLLOW_MS = 32L

        private val _isRunning = MutableStateFlow(false)

        /** Whether the user has turned the service on and Android has started it. */
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()
    }
}
