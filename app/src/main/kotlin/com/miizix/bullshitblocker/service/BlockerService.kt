package com.miizix.bullshitblocker.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import com.miizix.bullshitblocker.BlockerApp
import com.miizix.bullshitblocker.core.Detection
import com.miizix.bullshitblocker.core.Exit
import com.miizix.bullshitblocker.core.ExitPolicy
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

/**
 * Watches the apps the user chose to block and leaves short videos as soon as they show up.
 *
 * The accessibility API is the only one that can tell Reels from the rest of Instagram: usage stats
 * and VPNs only see whole apps.
 */
class BlockerService : AccessibilityService() {
    private val store by lazy { (application as BlockerApp).store }
    private val overlay by lazy { BlockOverlay(this) }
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
                for (request in inspectionRequests) inspectScreen()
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
        return false
    }

    private fun watch(packages: Set<String>) {
        val info = serviceInfo ?: return
        // Android takes an empty list as "every app", so fall back to watching only ourselves.
        info.packageNames = packages.ifEmpty { setOf(packageName) }.toTypedArray()
        serviceInfo = info
    }

    private suspend fun inspectScreen() {
        val root = rootInActiveWindow ?: return
        val detection = ShortVideoDetector.detect(AccessibilityScreen(root), blocked) ?: return
        val decision = exitPolicy.onDetection(detection, SystemClock.uptimeMillis())

        withContext(Dispatchers.Main) {
            decision.exit?.let { leave(detection, it) }
            if (decision.isNewBlock) recordBlock()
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
            overlay.hide()
        }
    }

    private fun recordBlock() {
        scope?.launch {
            val today = LocalDate.now()
            overlay.setCount(store.recordBlock(today).countOn(today))
        }
    }

    companion object {
        /** Longer than [ExitPolicy.REACTION_MS], so that the screen stays covered between attempts. */
        private const val OVERLAY_MS = ExitPolicy.REACTION_MS + 500

        private val _isRunning = MutableStateFlow(false)

        /** Whether the user has turned the service on and Android has started it. */
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()
    }
}
