package com.miizix.bullshitblocker.core

import com.miizix.bullshitblocker.core.HomeFeedPolicy.Decision
import kotlin.test.Test
import kotlin.test.assertEquals

class HomeFeedPolicyTest {

    private val policy = HomeFeedPolicy()
    private val stories = Bounds(0, 200, 1080, 500)

    @Test
    fun `stories show while the feed is at its top`() {
        assertEquals(Decision(showStories = true), policy.onLook(stories, canScrollBack = false, now = 0))
        assertEquals(Decision(showStories = true), policy.onLook(null, canScrollBack = false, now = 10))
    }

    @Test
    fun `a feed that was scrolled is hidden and sent back, without nagging it`() {
        assertEquals(Decision(false, ScrollBack.ONE_PAGE), policy.onLook(stories.copy(bottom = 450), true, now = 0))
        assertEquals(Decision(false), policy.onLook(stories.copy(bottom = 300), true, now = 100))
        assertEquals(Decision(false, ScrollBack.ONE_PAGE), policy.onLook(stories.copy(bottom = 250), true, now = 400))
        assertEquals(Decision(true), policy.onLook(stories, canScrollBack = false, now = 500))
        assertEquals(Decision(false, ScrollBack.ONE_PAGE), policy.onLook(null, true, now = 510))
    }

    @Test
    fun `a feed scrolled very far is sent back through its tab, then given time`() {
        val decisions = (0L..20_000L step 100).map { it to policy.onLook(null, true, it) }
        val attempts = decisions.filter { it.second.scrollBack != null }
        assertEquals(
            listOf(ScrollBack.ONE_PAGE, ScrollBack.ONE_PAGE, ScrollBack.ONE_PAGE, ScrollBack.HOME_TAB, ScrollBack.HOME_TAB),
            attempts.take(5).map { it.second.scrollBack },
        )
        assertEquals(11, attempts.size)
        assertEquals(emptyList(), decisions.filter { it.second.showStories })
    }

    @Test
    fun `stories come back when the feed pretends it can still scroll`() {
        val decisions = (0L..5_000L step 100).map { it to policy.onLook(stories, true, it) }
        assertEquals(800, decisions.first { it.second.showStories }.first)
        assertEquals(true, decisions.dropWhile { !it.second.showStories }.all { it.second == Decision(true) })
        assertEquals(false, policy.onLook(stories.copy(bottom = 400), true, now = 6_000).showStories)
    }
}
