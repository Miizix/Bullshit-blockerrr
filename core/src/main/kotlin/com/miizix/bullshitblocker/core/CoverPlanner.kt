package com.miizix.bullshitblocker.core

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** A part of the screen to hide. [isVideo] is false for content that has yet to be checked. */
data class Cover(val bounds: Bounds, val isVideo: Boolean)

/**
 * Works out what to hide in a feed at any instant, including while it scrolls.
 *
 * The feed belongs to another app: its position is only known every now and then, and looking for
 * videos takes several frames. Covers drawn where videos were last seen would lag behind them. So:
 *  - positions are extrapolated to the instant being drawn;
 *  - covers grow by how wrong that can be;
 *  - what has scrolled in since the last scan stays hidden until the next one has checked it;
 *  - everything is hidden when the position of the feed is not known at all.
 *
 * Times are in nanoseconds, on the clock of [System.nanoTime]. Safe to use from several threads.
 */
class CoverPlanner(density: Float) {

    /** The feed was at [scroll] at [time], or a little earlier: the question was asked at [askedAt]. */
    private class Sample(val time: Long, val askedAt: Long, val scroll: Float)

    /** [from] and [to]: the scroll positions the feed went through while it was being scanned. */
    private class Scan(
        val area: Bounds,
        val videos: List<Bounds>,
        val isComplete: Boolean,
        val start: Long,
        val from: Float,
        val to: Float,
    )

    /** The scroll position is within [radius] of [center]. */
    private class Estimate(val center: Float, val radius: Float) {
        val min get() = center - radius
        val max get() = center + radius
    }

    private val acceleration = MAX_ACCELERATION_DP * density
    private val samples = ArrayDeque<Sample>()
    private var scan: Scan? = null
    private var touchedAt = Long.MIN_VALUE / 2
    private var movedAt = Long.MIN_VALUE / 2
    private var lostAt = Long.MIN_VALUE / 2

    // What was last drawn, to shrink smoothly: a cover that keeps changing size is an eyesore.
    private var drawnAt = Long.MIN_VALUE / 2
    private var margin = 0f
    private var topVeil = 0f
    private var bottomVeil = 0f

    /** The screen was touched: the feed may start moving at any moment. */
    @Synchronized
    fun onTouch(time: Long) {
        touchedAt = time
    }

    /**
     * At [time], the content turned out to be [distance] pixels higher than at the previous call.
     * The app was asked at [askedAt], and may have answered any time since.
     */
    @Synchronized
    fun onScroll(time: Long, distance: Int, askedAt: Long = time) {
        val last = samples.lastOrNull()
        if (distance != 0) movedAt = time
        if (last != null && time <= last.time) samples.removeLast()
        samples.addLast(Sample(max(time, last?.time ?: time), min(askedAt, time), (last?.scroll ?: 0f) + distance))
        while (samples.size > 2 && time - samples[1].time > HISTORY) samples.removeFirst()
    }

    /** The feed moved by an unknown distance: only a scan that starts from now on can locate its videos. */
    @Synchronized
    fun onLost(time: Long) {
        lostAt = time
        movedAt = time
    }

    /**
     * The feed, which takes up [area], was searched between [start] and [end], and holds [videos].
     * [isComplete] means that everything else in [area] is known not to be a video.
     */
    @Synchronized
    fun onScan(start: Long, end: Long, area: Bounds, videos: List<Bounds>, isComplete: Boolean) {
        val passedThrough = samples.filter { it.time in start..end }.map { it.scroll } +
            listOf(scrollAt(start), scrollAt(end)).flatMap { listOf(it.min, it.max) }
        scan = Scan(area, videos, isComplete, start, passedThrough.min(), passedThrough.max())
    }

    /** Forgets the feed: it is gone, or another one took its place. */
    @Synchronized
    fun clear() {
        samples.clear()
        scan = null
        margin = 0f
        topVeil = 0f
        bottomVeil = 0f
    }

    /**
     * Whether the feed is at rest, so that covers do not need to be redrawn. It takes proof: an app
     * that does not answer may well be moving.
     */
    @Synchronized
    fun isStill(time: Long) = (samples.lastOrNull()?.time ?: time) - max(touchedAt, movedAt) > STILL_AFTER

    /** Whether the feed is known to be moving, and not just being touched. */
    @Synchronized
    fun isScrolling(time: Long) = time - movedAt <= STILL_AFTER

    /** Whether the feed has moved since, or during, the last scan. */
    @Synchronized
    fun isScanOutdated(): Boolean {
        val scan = scan?.takeIf { it.start >= lostAt } ?: return true
        val scroll = samples.lastOrNull()?.scroll ?: 0f
        return scan.from != scroll || scan.to != scroll
    }

    /** What to hide in the frame drawn at [time]. To be called for every frame while not [isStill]. */
    @Synchronized
    fun coversAt(time: Long): List<Cover> {
        val scan = scan ?: return emptyList()
        val area = scan.area
        if (scan.start < lostAt && scan.isComplete) return listOf(Cover(area, isVideo = false))
        val estimate = scrollAt(time)
        val shrink = 0.5f.pow(((time - drawnAt) / SHRINK_HALF_LIFE).coerceAtMost(30f))
        drawnAt = time

        margin = settle(margin * shrink, estimate.radius)
        val min = estimate.center - margin
        val max = estimate.center + margin

        val covers = scan.videos.mapNotNull { video ->
            // The part of a video that sticks out of the area was not seen, but it is there.
            val top = if (video.top <= area.top) area.top else floor(video.top + scan.from - max).toInt()
            val bottom =
                if (video.bottom >= area.bottom) area.bottom else ceil(video.bottom + scan.to - min).toInt()
            area.slice(top, bottom)?.let { Cover(it.copy(left = video.left, right = video.right), isVideo = true) }
        }
        if (!scan.isComplete) return covers

        topVeil = settle(topVeil * shrink, scan.to - min)
        bottomVeil = settle(bottomVeil * shrink, max - scan.from)
        return covers + listOfNotNull(
            area.slice(area.top, area.top + ceil(topVeil).toInt()),
            area.slice(area.bottom - ceil(bottomVeil).toInt(), area.bottom),
        ).map { Cover(it, isVideo = false) }
    }

    private fun settle(shrunk: Float, needed: Float) = max(needed, if (shrunk < 1f) 0f else shrunk)

    private fun Bounds.slice(top: Int, bottom: Int): Bounds? =
        copy(top = max(this.top, top), bottom = min(this.bottom, bottom)).takeIf { it.height > 0 }

    private fun scrollAt(time: Long): Estimate {
        val last = samples.lastOrNull() ?: return Estimate(0f, 0f)
        if (time < last.time) return Estimate(interpolate(time), 0f)
        if (isStill(time)) return Estimate(last.scroll, 0f)

        // A feed at rest cannot have moved before it was touched.
        val atRestUntil = if (movedAt >= touchedAt) Long.MIN_VALUE else touchedAt
        val elapsed = max(0L, time - max(last.time, atRestUntil)) / SECOND
        val unknown = min(max(0L, time - max(last.askedAt, atRestUntil)) / SECOND, MAX_UNKNOWN)
        val speed = speed()
        val speedError = if (last.time - touchedAt < CATCH_TIME) SPEED_ERROR_AFTER_TOUCH else SPEED_ERROR
        return Estimate(
            center = last.scroll + speed * min(elapsed, MAX_EXTRAPOLATION),
            radius = acceleration * unknown * unknown / 2 + abs(speed) * unknown * speedError,
        )
    }

    private fun interpolate(time: Long): Float {
        val after = samples.indexOfFirst { it.time >= time }
        if (after <= 0) return samples.first().scroll
        val a = samples[after - 1]
        val b = samples[after]
        return a.scroll + (b.scroll - a.scroll) * (time - a.time) / (b.time - a.time)
    }

    /** In pixels per second. */
    private fun speed(): Float {
        if (samples.size < 2) return 0f
        val last = samples.last()
        val first = samples.firstOrNull { it !== last && last.time - it.time <= SPEED_WINDOW }
            ?: samples[samples.size - 2]
        return if (last.time == first.time) 0f else (last.scroll - first.scroll) / ((last.time - first.time) / SECOND)
    }

    private companion object {
        const val SECOND = 1e9f
        const val MILLISECOND = 1_000_000L

        const val HISTORY = 400 * MILLISECOND
        const val SPEED_WINDOW = 40 * MILLISECOND
        const val STILL_AFTER = 250 * MILLISECOND
        const val SHRINK_HALF_LIFE = 40f * MILLISECOND

        /** How fast a finger can launch or stop a feed, in dp/s². */
        const val MAX_ACCELERATION_DP = 60_000f

        /** Share of the measured speed that may be wrong. */
        const val SPEED_ERROR = 0.6f

        /** A finger that catches a moving feed can stop it dead or throw it back. */
        const val SPEED_ERROR_AFTER_TOUCH = 1.5f
        const val CATCH_TIME = 100 * MILLISECOND

        /** In seconds. An app that takes longer to answer is stuck, and so is its feed. */
        const val MAX_EXTRAPOLATION = 0.05f
        const val MAX_UNKNOWN = 0.06f
    }
}
