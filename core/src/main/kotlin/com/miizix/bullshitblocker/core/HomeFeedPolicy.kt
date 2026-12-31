package com.miizix.bullshitblocker.core

/** How to bring a feed back to its top. */
enum class ScrollBack { ONE_PAGE, HOME_TAB }

/**
 * Keeps a hidden home feed at its top, where the row of stories is.
 *
 * The feed itself is out of reach behind our screen, but dragging the stories up also scrolls it,
 * which would let posts through in their place. Until the feed is back, the stories are hidden too.
 */
class HomeFeedPolicy {
    data class Decision(val showStories: Boolean, val scrollBack: ScrollBack? = null)

    private var attempts = 0
    private var lastAttemptAt = 0L
    private var lastStories: Bounds? = null
    private var attemptsWithoutMoving = 0

    /** [now] comes from a monotonic clock, in milliseconds. */
    fun onLook(stories: Bounds?, canScrollBack: Boolean, now: Long): Decision {
        if (!canScrollBack) {
            reset()
            return Decision(showStories = true)
        }
        // Nothing moves when asked to: whatever the feed says, this is as far up as it goes.
        if (stories != null && stories == lastStories && attemptsWithoutMoving >= MAX_ATTEMPTS_WITHOUT_MOVING) {
            return Decision(showStories = true)
        }
        val delay = if (attempts < MAX_QUICK_ATTEMPTS) QUICK_ATTEMPT_MS else SLOW_ATTEMPT_MS
        if (attempts > 0 && now - lastAttemptAt < delay) return Decision(showStories = false)

        attemptsWithoutMoving = if (attempts > 0 && stories == lastStories) attemptsWithoutMoving + 1 else 0
        lastStories = stories
        if (stories != null && attemptsWithoutMoving >= MAX_ATTEMPTS_WITHOUT_MOVING) return Decision(showStories = true)

        attempts++
        lastAttemptAt = now
        // From far down the feed, the tab gets there faster.
        val scrollBack = if (attempts in FIRST_TAB_ATTEMPT..MAX_QUICK_ATTEMPTS) ScrollBack.HOME_TAB else ScrollBack.ONE_PAGE
        return Decision(showStories = false, scrollBack)
    }

    fun reset() {
        attempts = 0
        attemptsWithoutMoving = 0
        lastStories = null
    }

    private companion object {
        const val QUICK_ATTEMPT_MS = 400L
        const val SLOW_ATTEMPT_MS = 3_000L
        const val FIRST_TAB_ATTEMPT = 4
        const val MAX_QUICK_ATTEMPTS = 5
        const val MAX_ATTEMPTS_WITHOUT_MOVING = 2
    }
}
