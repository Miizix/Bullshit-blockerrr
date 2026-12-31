package com.miizix.bullshitblocker.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import com.miizix.bullshitblocker.BlockerApp
import com.miizix.bullshitblocker.MainActivity
import com.miizix.bullshitblocker.core.Detection
import com.miizix.bullshitblocker.core.Exit
import com.miizix.bullshitblocker.core.ExitPolicy
import com.miizix.bullshitblocker.core.Platform
import com.miizix.bullshitblocker.core.ShortVideoDetector
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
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
    private val feedGuard by lazy { FeedGuard(this, requestScan = { inspectionRequests.trySend(Unit) }) }
    private val homeGuard by lazy { HomeGuard(this, requestLook = { inspectionRequests.trySend(Unit) }) }
    private val exitPolicy = ExitPolicy()

    /** Conflated: apps send events in bursts, and only what is on screen now matters. */
    private val inspectionRequests = Channel<Unit>(Channel.CONFLATED)

    @Volatile private var blocked = emptySet<Platform>()
    @Volatile private var watchedPackages = emptySet<String>()
    private var scope: CoroutineScope? = null
    private var hideOverlay: Job? = null
    private var recheck: Job? = null

    /** How many more times to look at the screen if nothing happens. */
    private var checksLeft = 0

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
            scope.launch(Dispatchers.Default) { keepDoing { watchScreen() } }
            scope.launch(Dispatchers.Default) { keepDoing { feedGuard.follow() } }
            scope.launch(Dispatchers.Default) { keepDoing { homeGuard.follow() } }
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
        feedGuard.close()
        homeGuard.close()
        return false
    }

    private fun watch(packages: Set<String>) {
        watchedPackages = packages
        val info = serviceInfo ?: return
        // Android takes an empty list as "every app", so fall back to watching only ourselves.
        info.packageNames = packages.ifEmpty { setOf(packageName) }.toTypedArray()
        serviceInfo = info
    }

    /**
     * The screen of another app can change under our feet at any time, in ways that make Android throw.
     * Better to miss one look at it than to crash, which would leave the user without protection.
     */
    private suspend fun keepDoing(action: suspend () -> Unit) {
        while (true) {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: RuntimeException) {
                Log.w(TAG, "Could not read the screen", e)
                delay(PAUSE_MS)
            }
        }
    }

    private suspend fun watchScreen() {
        val news = when {
            homeGuard.isAlert -> withTimeoutOrNull(PAUSE_WHEN_ALERT_MS) { inspectionRequests.receive() }
            // Videos may start in a feed without a word from its app.
            feedGuard.isActive || homeGuard.isActive -> withTimeoutOrNull(FEED_CHECK_MS) { inspectionRequests.receive() }
            // Events come first, what they are about comes later: a window that shows up again is
            // announced before Android lists it.
            checksLeft > 0 -> withTimeoutOrNull(EXTRA_CHECK_MS) { inspectionRequests.receive() }
            else -> inspectionRequests.receive()
        }
        checksLeft = if (news != null) EXTRA_CHECKS else checksLeft - 1
        if (!feedGuard.rescan(blocked)) inspectScreen()
        delay(
            when {
                feedGuard.isMoving -> PAUSE_WHILE_MOVING_MS
                homeGuard.isAlert -> PAUSE_WHEN_ALERT_MS
                feedGuard.isActive || homeGuard.isActive -> PAUSE_IN_FEED_AT_REST_MS
                else -> PAUSE_MS
            },
        )
    }

    /** Leaves short videos, and hides home feeds and the videos of others. */
    private suspend fun inspectScreen() {
        val windows = listOfNotNull(unlistedWindow()) + appWindows()
        // The notification shade or the lock screen is in front of everything. We are not told when
        // it goes away, so keep looking.
        if (windows.isEmpty()) checksLeft = EXTRA_CHECKS

        var hasFeed = false
        var hasHome = false
        for (window in windows) {
            if (window.isHidden) {
                if (feedGuard.isIn(window)) hasFeed = true
                if (homeGuard.isIn(window)) hasHome = true
                continue
            }
            val start = System.nanoTime()
            val root = window.root?.takeIf { it.packageName?.toString() in watchedPackages } ?: continue
            val screen = AccessibilityScreen(root)
            screen.load(ShortVideoDetector.lookupsFor(screen.packageName, blocked))

            val detection = ShortVideoDetector.detect(screen, blocked)
            when {
                detection == null -> when {
                    !hasHome && homeGuard.look(window, screen, blocked) -> hasHome = true
                    !hasFeed -> hasFeed = feedGuard.scan(window, screen, blocked, start)
                }
                window.isActive -> onDetection(detection)
                // A back gesture would go to the app next to it.
                window.sharesScreen -> onDetection(detection.copy(wholeApp = true))
            }
        }
        if (!hasFeed) feedGuard.clear()
        if (!hasHome) homeGuard.clear()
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
        // The next page may well have a feed, whose covers would show on top of the block screen.
        suspendCovers(true)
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
            suspendCovers(false)
            overlay.fadeOut()
        }
    }

    private fun suspendCovers(isSuspended: Boolean) {
        feedGuard.suspend(isSuspended)
        homeGuard.suspend(isSuspended)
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
        withContext(Dispatchers.Default) { ScreenAnalysis.complete(rootInActiveWindow, blocked) }
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    companion object {
        private const val TAG = "BlockerService"

        /**
         * Long enough to read the phrase, and longer than [ExitPolicy.REACTION_MS] so that the
         * screen stays covered between attempts.
         */
        private const val OVERLAY_MS = 3_000L

        private const val FEED_CHECK_MS = 1_000L
        private const val EXTRA_CHECK_MS = 700L
        private const val EXTRA_CHECKS = 5

        // Between two looks at the screen, to go easy on the battery and on the app being looked at.
        private const val PAUSE_MS = 100L
        private const val PAUSE_WHILE_MOVING_MS = 16L
        private const val PAUSE_WHEN_ALERT_MS = 30L
        private const val PAUSE_IN_FEED_AT_REST_MS = 250L

        private val _isRunning = MutableStateFlow(false)

        /** Whether the user has turned the service on and Android has started it. */
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()
    }
}
