package com.miizix.bullshitblocker.core

import kotlin.random.Random

/**
 * Draws [items] in random order. Each one comes out once before any comes back, and never twice in
 * a row.
 */
class ShuffleBag<T>(private val items: List<T>, private val random: Random = Random.Default) {
    private val bag = ArrayDeque<T>()
    private var last: T? = null

    init {
        require(items.isNotEmpty())
    }

    fun draw(): T {
        if (bag.isEmpty()) {
            bag += items.shuffled(random)
            if (bag.size > 1 && bag.first() == last) bag.addLast(bag.removeFirst())
        }
        return bag.removeFirst().also { last = it }
    }
}
