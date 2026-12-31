package com.miizix.bullshitblocker.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CoverPlannerTest {
    private val planner = CoverPlanner(density = 1f)
    private val area = Bounds(0, 100, 1000, 2100)
    private val video = Bounds(0, 500, 1000, 1500)

    private fun ms(time: Int) = time * 1_000_000L

    private fun scan(at: Int, vararg videos: Bounds, isComplete: Boolean = true) =
        planner.onScan(ms(at), ms(at), area, videos.toList(), isComplete)

    /** The feed turns out not to have moved. */
    private fun rest(at: Int) = planner.onScroll(ms(at), 0)

    private fun coversAt(time: Int) = planner.coversAt(ms(time))
    private fun videosAt(time: Int) = coversAt(time).filter { it.isVideo }.map { it.bounds }
    private fun veilsAt(time: Int) = coversAt(time).filterNot { it.isVideo }.map { it.bounds }

    @Test
    fun `nothing is hidden before the first scan`() {
        assertTrue(planner.isScanOutdated())
        assertEquals(emptyList(), coversAt(0))
    }

    @Test
    fun `a feed at rest only has its videos hidden, to the pixel`() {
        planner.onScroll(ms(0), 0)
        scan(at = 10, video)
        assertEquals(listOf(Cover(video, isVideo = true)), coversAt(1_000))
        assertTrue(planner.isStill(ms(1_000)))
        assertFalse(planner.isScanOutdated())
    }

    @Test
    fun `cover is ahead of the last known position`() {
        planner.onScroll(ms(0), 0)
        scan(at = 0, video)
        for (time in 10..100 step 10) planner.onScroll(ms(time), 20)
        // 200 px up at the last sample, and 20 more by now.
        val cover = videosAt(110).single()
        assertTrue(cover.top in 200..280 && cover.bottom in 1280..1360, cover.toString())
    }

    @Test
    fun `cover swells as soon as the screen is touched`() {
        planner.onScroll(ms(0), 0)
        scan(at = 0, video)
        planner.onTouch(ms(1_000))
        assertTrue(video in videosAt(1_020).single() && videosAt(1_020).single() != video)
        assertFalse(planner.isStill(ms(1_020)))
    }

    @Test
    fun `no news is not good news`() {
        planner.onScroll(ms(0), 0)
        scan(at = 0, video)
        planner.onScroll(ms(10), 20)
        assertFalse(planner.isStill(ms(2_000)))
        assertTrue(videosAt(2_000).single().height > video.height)

        planner.onScroll(ms(2_010), 0)
        assertTrue(planner.isStill(ms(2_020)))
    }

    @Test
    fun `new content stays hidden until it has been checked`() {
        planner.onScroll(ms(0), 0)
        scan(at = 0)
        planner.onScroll(ms(10), 300)
        rest(at = 4_999)
        assertTrue(planner.isScanOutdated())
        assertEquals(listOf(Bounds(0, 1800, 1000, 2100)), veilsAt(5_000))

        scan(at = 5_001)
        assertFalse(planner.isScanOutdated())
        assertEquals(emptyList(), veilsAt(9_000))
    }

    @Test
    fun `nothing but known videos is hidden when the rest could not be checked`() {
        planner.onScroll(ms(0), 0)
        scan(at = 0, video, isComplete = false)
        planner.onScroll(ms(10), 300)
        rest(at = 4_999)
        assertEquals(listOf(Cover(video.copy(top = 200, bottom = 1200), isVideo = true)), coversAt(5_000))
    }

    @Test
    fun `video entering the screen is hidden down to the edge`() {
        planner.onScroll(ms(0), 0)
        scan(at = 0, video.copy(top = 1900, bottom = area.bottom), isComplete = false)
        planner.onScroll(ms(10), 500)
        rest(at = 4_999)
        assertEquals(listOf(Bounds(0, 1400, 1000, 2100)), videosAt(5_000))
    }

    @Test
    fun `scan of a moving feed only vouches for what it saw all along`() {
        planner.onScroll(ms(0), 0)
        planner.onScroll(ms(50), 100)
        planner.onScroll(ms(100), 100)
        planner.onScan(ms(0), ms(100), area, listOf(video), isComplete = true)
        rest(at = 4_999)
        // The video was found somewhere along the way: 200 px up at most, not at all at least.
        assertEquals(listOf(Bounds(0, 300, 1000, 1500)), videosAt(5_000))
        assertEquals(listOf(Bounds(0, 1900, 1000, 2100)), veilsAt(5_000))
    }

    @Test
    fun `everything is hidden from the moment the feed is lost to the end of the next scan`() {
        planner.onScroll(ms(0), 0)
        scan(at = 0, video)
        planner.onLost(ms(100))
        assertTrue(planner.isScanOutdated())
        assertEquals(listOf(area), veilsAt(110))
        assertEquals(listOf(area), veilsAt(5_000))

        // Started too early to know.
        planner.onScan(ms(90), ms(5_010), area, listOf(video), isComplete = true)
        assertEquals(listOf(area), veilsAt(5_020))

        rest(at = 5_025)
        scan(at = 5_030, video)
        assertEquals(listOf(Cover(video, isVideo = true)), coversAt(9_000))
    }

    @Test
    fun `slow answers make for larger covers`() {
        fun marginWhenAskedAt(time: Int): Int {
            val planner = CoverPlanner(density = 1f)
            planner.onScroll(ms(0), 0)
            planner.onScan(ms(0), ms(0), area, listOf(video), isComplete = false)
            planner.onScroll(ms(100), 10, askedAt = ms(time))
            return video.top - 10 - planner.coversAt(ms(101)).single().bounds.top
        }
        assertTrue(marginWhenAskedAt(60) > marginWhenAskedAt(95))
    }

    @Test
    fun `nothing is left of a feed that is gone`() {
        planner.onScroll(ms(0), 0)
        scan(at = 0, video)
        planner.clear()
        assertEquals(emptyList(), coversAt(10))
    }

    @Test
    fun `videos do not show while scrolling`() {
        for (refreshRate in listOf(60, 120)) {
            val runs = (0 until 20).toList().parallelStream().map { FeedSimulation(it, refreshRate).run() }.toList()
            fun average(value: (FeedSimulation.Result) -> Double) = runs.map(value).average()

            println("$refreshRate Hz: ${runs.maxOf { it.worstLeak }} px at worst, ${runs.maxOf { it.worstLeakAtReadingSpeed }} at reading speed, " +
                "leaks in ${average { it.leakingFrames } * 100}% of frames, ${average { it.hiddenPhotos } * 100}% of photos hidden")
            assertTrue(average { it.leakingFrames } < 0.005)
            assertTrue(runs.maxOf { it.worstLeakAtReadingSpeed } <= 30)
            assertTrue(average { it.hiddenPhotos } < 0.25)
        }
    }
}
