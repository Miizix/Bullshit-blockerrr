package com.miizix.bullshitblocker.core

/** How to leave the short videos on screen. */
enum class Exit { BACK, HOME }

/**
 * [exit] is null when we already acted and the app has not had time to react.
 * In all cases the screen must be checked again after [recheckInMs]: a still video sends no event.
 */
data class Decision(val exit: Exit?, val isNewBlock: Boolean, val recheckInMs: Long)

/**
 * Decides how to get out of short videos.
 *
 * Going back keeps the user in the app, on the screen they came from. But some screens swallow the
 * back button, so if short videos are still there after a few tries we leave the app altogether.
 */
class ExitPolicy {
    private var lastPlatform: Platform? = null
    private var lastExitAt = 0L
    private var attempts = 0

    /** [now] comes from a monotonic clock, in milliseconds. */
    fun onDetection(detection: Detection, now: Long): Decision {
        val sinceLastExit = now - lastExitAt
        val isSameBlock = detection.platform == lastPlatform && sinceLastExit < SAME_BLOCK_MS

        if (isSameBlock && sinceLastExit < REACTION_MS) {
            return Decision(exit = null, isNewBlock = false, recheckInMs = REACTION_MS - sinceLastExit)
        }

        attempts = if (isSameBlock) attempts + 1 else 1
        lastPlatform = detection.platform
        lastExitAt = now

        val exit = if (detection.wholeApp || attempts > MAX_BACK_ATTEMPTS) Exit.HOME else Exit.BACK
        return Decision(exit, isNewBlock = !isSameBlock, recheckInMs = REACTION_MS)
    }

    companion object {
        /**
         * Time left for the app to go back before we try again. Generous on purpose: an app that is
         * still starting is slow to react, and going back twice would close it. Meanwhile the short
         * video is covered anyway.
         */
        const val REACTION_MS = 1_500L

        /** Short videos seen again within this delay are the same block, not a new one. */
        const val SAME_BLOCK_MS = 5_000L

        const val MAX_BACK_ATTEMPTS = 2
    }
}
