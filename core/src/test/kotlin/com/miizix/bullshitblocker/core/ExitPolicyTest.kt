package com.miizix.bullshitblocker.core

import com.miizix.bullshitblocker.core.ExitPolicy.Companion.REACTION_MS
import com.miizix.bullshitblocker.core.ExitPolicy.Companion.SAME_BLOCK_MS
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExitPolicyTest {

    private val policy = ExitPolicy()
    private val shorts = Detection(Platform.YOUTUBE_SHORTS, wholeApp = false)
    private val tiktok = Detection(Platform.TIKTOK, wholeApp = true)

    @Test
    fun `goes back first`() {
        assertEquals(Decision(Exit.BACK, isNewBlock = true, REACTION_MS), policy.onDetection(shorts, now = 0))
    }

    @Test
    fun `leaves the app when all of it is short videos`() {
        assertEquals(Exit.HOME, policy.onDetection(tiktok, now = 0).exit)
    }

    @Test
    fun `gives the app time to react instead of going back twice`() {
        policy.onDetection(shorts, now = 0)
        assertEquals(
            Decision(null, isNewBlock = false, recheckInMs = REACTION_MS - 100),
            policy.onDetection(shorts, now = 100),
        )
    }

    @Test
    fun `leaves the app when going back does not work, and counts a single block`() {
        val decisions = (0L..2L).map { policy.onDetection(shorts, now = it * REACTION_MS) }
        assertEquals(listOf(Exit.BACK, Exit.BACK, Exit.HOME), decisions.map { it.exit })
        assertEquals(listOf(true, false, false), decisions.map { it.isNewBlock })
    }

    @Test
    fun `coming back later is a new block`() {
        policy.onDetection(shorts, now = 0)
        assertEquals(
            Decision(Exit.BACK, isNewBlock = true, REACTION_MS),
            policy.onDetection(shorts, now = SAME_BLOCK_MS),
        )
    }

    @Test
    fun `switching to another platform is handled at once`() {
        policy.onDetection(shorts, now = 0)
        val decision = policy.onDetection(tiktok, now = 100)
        assertEquals(Exit.HOME, decision.exit)
        assertTrue(decision.isNewBlock)
    }

    @Test
    fun `waiting does not postpone the next attempt`() {
        policy.onDetection(shorts, now = 0)
        assertNull(policy.onDetection(shorts, now = REACTION_MS - 1).exit)
        assertEquals(Exit.BACK, policy.onDetection(shorts, now = REACTION_MS).exit)
    }
}
