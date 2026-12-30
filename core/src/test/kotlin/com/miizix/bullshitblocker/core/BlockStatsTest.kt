package com.miizix.bullshitblocker.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class BlockStatsTest {

    private val monday = LocalDate.of(2026, 1, 5)
    private val tuesday = monday.plusDays(1)

    @Test
    fun `daily count starts over each day while the total keeps growing`() {
        val stats = BlockStats().plusOneOn(monday).plusOneOn(monday).plusOneOn(tuesday)
        assertEquals(3, stats.total)
        assertEquals(1, stats.countOn(tuesday))
    }

    @Test
    fun `count of yesterday is not shown today`() {
        assertEquals(0, BlockStats().plusOneOn(monday).countOn(tuesday))
    }
}
