package com.miizix.bullshitblocker.core

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class ShuffleBagTest {

    @Test
    fun `everything comes out once before anything comes back`() {
        val items = (1..10).toList()
        val bag = ShuffleBag(items, Random(1))
        repeat(5) {
            assertEquals(items, List(items.size) { bag.draw() }.sorted())
        }
    }

    @Test
    fun `nothing comes out twice in a row`() {
        val bag = ShuffleBag(listOf("a", "b", "c"), Random(1))
        List(300) { bag.draw() }.zipWithNext { previous, next -> assertNotEquals(previous, next) }
    }

    @Test
    fun `a single item is drawn over and over`() {
        val bag = ShuffleBag(listOf("a"))
        assertEquals(listOf("a", "a", "a"), List(3) { bag.draw() })
    }
}
