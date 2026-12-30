package com.miizix.bullshitblocker.core

import java.time.LocalDate

/** Number of blocks since the app was installed, and on [day] alone. */
data class BlockStats(
    val total: Int = 0,
    val day: LocalDate = LocalDate.MIN,
    val dayCount: Int = 0,
) {
    fun countOn(date: LocalDate): Int = if (date == day) dayCount else 0

    fun plusOneOn(date: LocalDate) = BlockStats(total + 1, date, countOn(date) + 1)
}
