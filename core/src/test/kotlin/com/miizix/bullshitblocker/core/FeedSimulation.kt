package com.miizix.bullshitblocker.core

import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Ten seconds of someone scrolling through photos and videos on a phone, with random gestures and
 * the delays of a real app: it answers one question at a time, when it is not busy drawing, and
 * freezes now and then.
 *
 * Times are in milliseconds.
 */
class FeedSimulation(seed: Int, refreshRate: Int) {

    class Result(
        /** Height of video left in view, in pixels. */
        val worstLeak: Int,
        val worstLeakAtReadingSpeed: Int,
        /** Share of frames where any video could be seen. */
        val leakingFrames: Double,
        /** Share of the photos hidden along with the videos. */
        val hiddenPhotos: Double,
    )

    private class Gesture(val start: Double, val duration: Double, val speed: Double, val isFling: Boolean)
    private class Post(val top: Int, val bottom: Int, val isVideo: Boolean)

    private val random = Random(seed)
    private val frame = 1000.0 / refreshRate
    private val area = Bounds(0, 100, 1080, 2200)

    private val gestures = buildList {
        var time = 300.0
        while (time < DURATION - 1500) {
            val isFling = random.nextInt(3) > 0
            val speed = if (isFling) random.nextDouble(2000.0, 15000.0) else random.nextDouble(200.0, 2500.0)
            val duration = if (isFling) random.nextDouble(70.0, 160.0) else random.nextDouble(200.0, 700.0)
            add(Gesture(time, duration, if (random.nextInt(4) == 0) -speed else speed, isFling))
            time += duration + random.nextDouble(100.0, 1600.0)
        }
    }

    /** In pixels per second, for each millisecond. */
    private val speeds = DoubleArray(DURATION) { time ->
        val gesture = gestures.lastOrNull { it.start <= time } ?: return@DoubleArray 0.0
        val elapsed = time - gesture.start
        val launch = min(1.0, elapsed / 50).let { it * it * (3 - 2 * it) }
        when {
            elapsed >= gesture.duration ->
                if (gesture.isFling) gesture.speed * exp(-(elapsed - gesture.duration) / 325) else 0.0
            gesture.isFling -> gesture.speed * launch
            else -> gesture.speed * launch * min(1.0, (gesture.duration - elapsed) / 40)
        }
    }
    private val positions = speeds.runningFold(0.0) { position, speed -> position + speed / 1000 }

    private val posts = buildList {
        var top = -200_000
        while (top < 200_000) {
            val height = listOf(1080, 1350, 1900).random(random)
            add(Post(top + 160, top + 160 + height, isVideo = random.nextBoolean()))
            top += 160 + height + 400
        }
    }

    private val freezes = buildList {
        var start = random.nextDouble(500.0, 1500.0)
        while (start < DURATION) {
            add(start..start + random.nextDouble(30.0, 150.0))
            start += random.nextDouble(700.0, 2500.0)
        }
    }

    /** The feed only moves when a frame is drawn. */
    private fun scrollAt(time: Double): Int {
        val drawnAt = freezes.find { time in it }?.start ?: time
        return positions[(floor(drawnAt / frame) * frame).toInt().coerceIn(0, DURATION)].roundToInt()
    }

    /** When the app gets round to answering, if it would normally do so at [time]. */
    private fun answerTime(time: Double) = freezes.find { time in it }?.let { it.endInclusive + 1 } ?: time

    private fun Post.boundsAt(time: Double): Bounds? = scrollAt(time).let { scroll ->
        Bounds(area.left, max(area.top, top - scroll), area.right, min(area.bottom, bottom - scroll))
    }.takeIf { it.height > 0 }

    fun run(): Result {
        val planner = CoverPlanner(density = 2.75f)
        val events = PriorityQueue<Pair<Double, () -> Unit>>(compareBy { it.first })

        gestures.forEach { events += it.start - 5 to { planner.onTouch(nanos(it.start - 5)) } }
        readPositions(events, planner)
        scan(events, planner)

        var worst = 0
        var worstAtReadingSpeed = 0
        var frames = 0
        var leakingFrames = 0
        var photos = 0L
        var hiddenPhotos = 0L
        var time = 300.0
        while (time < DURATION - 1000) {
            while (events.isNotEmpty() && events.peek().first <= time) events.poll().second()
            val covers = planner.coversAt(nanos(time)).map { it.bounds }
            fun Bounds.hidden() = (top until bottom).count { y -> covers.any { y >= it.top && y < it.bottom } }

            var leak = 0
            for (post in posts) {
                val bounds = post.boundsAt(time) ?: continue
                if (post.isVideo) {
                    leak += bounds.height - bounds.hidden()
                } else {
                    photos += bounds.height
                    hiddenPhotos += bounds.hidden()
                }
            }
            frames++
            if (leak > 0) leakingFrames++
            worst = max(worst, leak)
            if (abs(speeds[time.toInt()]) < READING_SPEED) worstAtReadingSpeed = max(worstAtReadingSpeed, leak)
            time += frame
        }
        return Result(worst, worstAtReadingSpeed, leakingFrames.toDouble() / frames, hiddenPhotos.toDouble() / photos)
    }

    private fun readPositions(events: PriorityQueue<Pair<Double, () -> Unit>>, planner: CoverPlanner) {
        var time = 0.0
        var last = scrollAt(0.0)
        while (time < DURATION) {
            val asked = time
            val answered = answerTime(time + random.nextDouble(1.0, 12.0))
            // The app may not have caught up with the current frame.
            val scroll = scrollAt(answered - 2)
            val distance = scroll - last
            last = scroll
            events += answered + 0.5 to { planner.onScroll(nanos(floor(answered / frame) * frame), distance, askedAt = nanos(asked)) }
            time = answered + 4
        }
    }

    private fun scan(events: PriorityQueue<Pair<Double, () -> Unit>>, planner: CoverPlanner) {
        var start = 0.0
        while (start < DURATION) {
            val end = answerTime(start + random.nextDouble(35.0, 110.0))
            val answers = List(4) { random.nextDouble(start, end) }
            val videos = posts.filter { it.isVideo }.mapNotNull { it.boundsAt(answers.random(random)) }
            val scanStart = start
            events += end to { planner.onScan(nanos(scanStart), nanos(end), area, videos, isComplete = true) }
            start = end + 30
        }
    }

    private fun nanos(milliseconds: Double) = (milliseconds * 1e6).toLong()

    private companion object {
        const val DURATION = 11_000

        /** In pixels per second. Beyond it, nobody can make out a video. */
        const val READING_SPEED = 1500
    }
}
