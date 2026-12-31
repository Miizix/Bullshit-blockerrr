package com.miizix.bullshitblocker.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShortVideoDetectorTest {

    private val everything = Platform.entries.toSet()

    private fun detect(screen: Screen, blocked: Set<Platform> = everything) =
        ShortVideoDetector.detect(screen, blocked)

    private fun feedVideos(screen: Screen, blocked: Set<Platform> = everything) =
        ShortVideoDetector.feed(screen, blocked)?.videos.orEmpty()

    // Player

    @Test
    fun `YouTube Shorts player is detected`() {
        val screen = FakeScreen(YOUTUBE, "$YOUTUBE:id/reel_recycler" to Node(bounds = FULL_SCREEN))
        assertEquals(Detection(Platform.YOUTUBE_SHORTS, wholeApp = false), detect(screen))
    }

    @Test
    fun `Instagram Reels player is detected`() {
        val screen = FakeScreen(INSTAGRAM, "$INSTAGRAM:id/clips_viewer_view_pager" to Node(bounds = FULL_SCREEN))
        assertEquals(Detection(Platform.INSTAGRAM_REELS, wholeApp = false), detect(screen))
    }

    @Test
    fun `Snapchat Spotlight player is detected`() {
        val screen = FakeScreen(SNAPCHAT, "$SNAPCHAT:id/spotlight_container" to Node(bounds = FULL_SCREEN))
        assertEquals(Detection(Platform.SNAPCHAT_SPOTLIGHT, wholeApp = false), detect(screen))
    }

    @Test
    fun `regular YouTube video is left alone`() {
        assertNull(detect(FakeScreen(YOUTUBE, "$YOUTUBE:id/watch_player" to Node(bounds = FULL_SCREEN))))
    }

    @Test
    fun `player kept off screen is ignored`() {
        val node = Node(isVisible = false, bounds = FULL_SCREEN)
        assertNull(detect(FakeScreen(INSTAGRAM, "$INSTAGRAM:id/clips_viewer_view_pager" to node)))
    }

    @Test
    fun `small preview in a feed is ignored`() {
        val node = Node(bounds = Bounds(0, 800, 1080, 1600))
        assertNull(detect(FakeScreen(YOUTUBE, "$YOUTUBE:id/reel_recycler" to node)))
    }

    @Test
    fun `player filling half of a split screen is detected`() {
        val half = Bounds(0, 1200, 1080, 2400)
        val screen = FakeScreen(YOUTUBE, "$YOUTUBE:id/reel_recycler" to Node(bounds = half), bounds = half)
        assertEquals(Platform.YOUTUBE_SHORTS, detect(screen)?.platform)
    }

    @Test
    fun `X player is detected by its name, even around a wide video`() {
        listOf(FULL_SCREEN, Bounds(0, 900, 1080, 1500)).forEach {
            val screen = FakeScreen(X, null to Node(name = "ImmersiveVideo", bounds = it))
            assertEquals(Detection(Platform.X_VIDEOS, wholeApp = false), detect(screen, everything - Platform.X_APP))
        }
        val posts = FakeScreen(X, null to Node(name = "HomeTimeline", bounds = FULL_SCREEN))
        assertNull(detect(posts, everything - Platform.X_APP))
    }

    @Test
    fun `X video tab only counts once selected`() {
        fun screen(isSelected: Boolean) =
            FakeScreen(X, null to Node(name = "VideoTab", isSelected = isSelected, bounds = BOTTOM_TAB))
        assertEquals(Platform.X_VIDEOS, detect(screen(isSelected = true), everything - Platform.X_APP)?.platform)
        assertNull(detect(screen(isSelected = false), everything - Platform.X_APP))
    }

    // Tabs

    @Test
    fun `selected Shorts tab is detected without any known view id`() {
        val tab = Node(description = "Shorts", isSelected = true, bounds = BOTTOM_TAB)
        assertEquals(Platform.YOUTUBE_SHORTS, detect(FakeScreen(YOUTUBE, null to tab))?.platform)
    }

    @Test
    fun `Shorts tab that is not selected is ignored`() {
        val tab = Node(description = "Shorts", isSelected = false, bounds = BOTTOM_TAB)
        assertNull(detect(FakeScreen(YOUTUBE, null to tab)))
    }

    @Test
    fun `Reels tab of an Instagram profile is ignored`() {
        val tab = Node(description = "Reels", isSelected = true, bounds = Bounds(270, 900, 540, 1000))
        assertNull(detect(FakeScreen(INSTAGRAM, null to tab)))
    }

    @Test
    fun `another selected tab mentioning Shorts is ignored`() {
        val tab = Node(description = "No more Shorts please", isSelected = true, bounds = BOTTOM_TAB)
        assertNull(detect(FakeScreen(YOUTUBE, null to tab)))
    }

    @Test
    fun `Facebook Reels tab is detected at the top of the screen in French and English`() {
        for (description in listOf("Reels, onglet 2 sur 6", "Reels, tab 2 of 6")) {
            val tab = Node(description = description, isSelected = true, bounds = Bounds(180, 200, 360, 320))
            assertEquals(Platform.FACEBOOK_REELS, detect(FakeScreen(FACEBOOK, null to tab))?.platform)
        }
    }

    @Test
    fun `Reels tab of a Facebook profile is ignored`() {
        val tab = Node(text = "Reels", isSelected = true, bounds = Bounds(270, 900, 540, 1000))
        assertNull(detect(FakeScreen(FACEBOOK, null to tab)))
    }

    // Videos inside a feed

    @Test
    fun `videos of the Instagram feed are located without leaving the app`() {
        val first = Bounds(0, 100, 1080, 700)
        val second = Bounds(0, 1000, 1080, 2300)
        val screen = FakeScreen(
            INSTAGRAM,
            "$INSTAGRAM:id/video_container" to Node(bounds = first),
            "$INSTAGRAM:id/video_container" to Node(bounds = second),
        )
        assertEquals(listOf(first, second), feedVideos(screen))
        assertNull(detect(screen))
    }

    @Test
    fun `video matching several ids is covered once`() {
        val outer = Bounds(0, 500, 1080, 1700)
        val screen = FakeScreen(
            INSTAGRAM,
            "$INSTAGRAM:id/video_container" to Node(bounds = outer),
            "$INSTAGRAM:id/video_states" to Node(bounds = outer),
            "$INSTAGRAM:id/clips_video_container" to Node(bounds = outer.copy(top = 520)),
        )
        assertEquals(listOf(outer), feedVideos(screen))
    }

    @Test
    fun `stories, thumbnails and hidden videos are not covered`() {
        val nodes = listOf(
            Node(bounds = Bounds(0, 100, 1080, 2020)),
            Node(bounds = Bounds(0, 500, 360, 980)),
            Node(bounds = Bounds(0, 500, 1080, 1700), isVisible = false),
            Node(bounds = Bounds(0, 500, 1080, 500)),
        )
        nodes.forEach {
            val screen = FakeScreen(INSTAGRAM, "$INSTAGRAM:id/video_container" to it)
            assertEquals(emptyList(), feedVideos(screen), it.toString())
        }
    }

    @Test
    fun `feed reel is recognised from its description, unlike a photo`() {
        val bounds = Bounds(0, 500, 1080, 1700)
        val descriptions = mapOf(
            "Reel de quelqu.un, 12 J’aime" to listOf(bounds),
            "Reel by someone, 12 likes" to listOf(bounds),
            "Vidéo 2 sur 3 de quelqu.un" to listOf(bounds),
            "Hidden Video by someone" to listOf(bounds),
            "Videographer, 3 photos" to emptyList(),
            "Photo de quelqu.un, 12 J’aime" to emptyList(),
            "Photo by someone who says: Reel by me" to emptyList(),
        )
        descriptions.forEach { (description, expected) ->
            val screen = FakeScreen(INSTAGRAM, null to Node(description = description, bounds = bounds))
            assertEquals(expected, feedVideos(screen), description)
        }
    }

    @Test
    fun `video showing above the comments stays covered`() {
        val video = Node(bounds = Bounds(0, 300, 1080, 1500))
        val field = Node(bounds = Bounds(100, 2200, 900, 2300))
        val panel = listOf(Node(bounds = Bounds(0, 2180, 1080, 2300)), Node(bounds = Bounds(0, 900, 1080, 2300)))
        val belowStatusBar = Node(bounds = LIST.bounds)
        val screen = FakeScreen(
            INSTAGRAM,
            "$INSTAGRAM:id/video_container" to video,
            "$INSTAGRAM:id/layout_comment_thread_edittext" to field,
            ancestors = mapOf(
                video to listOf(LIST, belowStatusBar, WINDOW),
                field to panel + listOf(belowStatusBar, WINDOW),
            ),
        )
        val feed = ShortVideoDetector.feed(screen, everything)
        assertEquals(LIST.bounds.copy(bottom = 900), feed?.area)
        assertEquals(listOf(video.bounds), feed?.videos)
    }

    @Test
    fun `nothing is covered while comments take up the whole screen`() {
        val field = Node(bounds = Bounds(100, 2200, 900, 2300))
        val screen = FakeScreen(
            INSTAGRAM,
            "$INSTAGRAM:id/video_container" to Node(bounds = Bounds(0, 100, 1080, 700)),
            "$INSTAGRAM:id/layout_comment_thread_edittext" to field,
            ancestors = mapOf(field to listOf(Node(bounds = Bounds(0, 2180, 1080, 2400)), WINDOW)),
        )
        assertNull(ShortVideoDetector.feed(screen, everything))
    }

    @Test
    fun `feed is known by its posts, even before any video shows up`() {
        val feed = ShortVideoDetector.feed(feedScreen(), everything)
        assertEquals(Feed(LIST, LIST.bounds, emptyList()), feed)
        assertNull(ShortVideoDetector.feed(FakeScreen(INSTAGRAM), everything))
    }

    @Test
    fun `whatever plays in a feed is a video, whatever its name and size`() {
        val tall = Bounds(0, 200, 1080, 2200)
        val suggestion = Bounds(40, 400, 500, 1100)
        listOf(tall, suggestion).forEach {
            assertEquals(listOf(it), feedVideos(feedScreen(surfaces = listOf(Node(bounds = it)))))
        }
        assertEquals(emptyList(), feedVideos(feedScreen(surfaces = listOf(Node(bounds = tall, isVisible = false)))))
    }

    @Test
    fun `tall video is covered in a feed, unlike a story`() {
        val video = "$INSTAGRAM:id/video_container" to Node(bounds = Bounds(0, 200, 1080, 2200))
        assertEquals(listOf(video.second.bounds), feedVideos(feedScreen(video)))
        assertEquals(emptyList(), feedVideos(FakeScreen(INSTAGRAM, video)))
        assertNull(ShortVideoDetector.feed(feedScreen(video, "$INSTAGRAM:id/reel_viewer_title" to Node()), everything))
    }

    @Test
    fun `carousel hides as soon as a video slides in`() {
        val slide = "$INSTAGRAM:id/carousel_video_media_group" to Node(bounds = Bounds(1040, 500, 1080, 1850))
        assertEquals(listOf(Bounds(0, 500, 1080, 1850)), feedVideos(feedScreen(slide)))
    }

    @Test
    fun `feed is told apart from the carousel its video is in`() {
        val video = Node(bounds = Bounds(0, 500, 1080, 1850))
        val carousel = Node(bounds = video.bounds, isScrollable = true)
        val screen = FakeScreen(
            INSTAGRAM,
            "$INSTAGRAM:id/video_container" to video,
            ancestors = mapOf(video to listOf(carousel, LIST, WINDOW)),
        )
        assertEquals(LIST, ShortVideoDetector.feed(screen, everything)?.list)
    }

    @Test
    fun `feed stops at the navigation bar, unless it floats`() {
        fun bottomWith(bar: Bounds) = ShortVideoDetector
            .feed(feedScreen("$INSTAGRAM:id/tab_bar" to Node(bounds = bar)), everything)?.area?.bottom
        assertEquals(2250, bottomWith(Bounds(0, 2250, 1080, 2400)))
        assertEquals(LIST.bounds.bottom, bottomWith(Bounds(100, 2250, 980, 2350)))
    }

    @Test
    fun `lookups cover everything the detector asks for`() {
        val asked = mutableSetOf<String>()
        listOf(INSTAGRAM, YOUTUBE, FACEBOOK, SNAPCHAT, CHROME).forEach { app ->
            val screen = object : Screen by FakeScreen(app) {
                // Without its tab, there is no home page to ask more about.
                override fun nodesById(viewId: String) =
                    listOf(homeTab).filter { it.first == viewId }.map { it.second }.also { asked += viewId }
                override fun nodesByText(text: String) = emptyList<Node>().also { asked += text }
            }
            detect(screen)
            ShortVideoDetector.feed(screen, everything)
            ShortVideoDetector.homeFeed(screen, everything)
            val lookups = ShortVideoDetector.lookupsFor(app, everything)
            assertEquals(asked, lookups.ids + lookups.texts, app)
            asked.clear()
        }
    }

    @Test
    fun `feed videos have their own switch`() {
        val video = Node(bounds = Bounds(0, 500, 1080, 1700))
        val screen = FakeScreen(INSTAGRAM, "$INSTAGRAM:id/video_container" to video)
        assertEquals(emptyList(), feedVideos(screen, everything - Platform.INSTAGRAM_FEED_VIDEOS))
        assertTrue(INSTAGRAM in ShortVideoDetector.packagesToWatch(setOf(Platform.INSTAGRAM_FEED_VIDEOS)))
    }

    // Home feed

    private fun homeFeed(screen: Screen, blocked: Set<Platform> = everything) = ShortVideoDetector.homeFeed(screen, blocked)

    private val tray = Node(bounds = Bounds(0, 150, 1080, 480), isScrollable = true)
    private val homeTab = "$INSTAGRAM:id/feed_tab" to Node(isSelected = true, bounds = Bounds(0, 2300, 216, 2400))
    private val tabBar = "$INSTAGRAM:id/tab_bar" to Node(bounds = Bounds(0, 2250, 1080, 2400))

    @Test
    fun `home feed is hidden from under its stories down to the tabs`() {
        val screen = FakeScreen(
            INSTAGRAM, "$INSTAGRAM:id/reels_tray_container" to tray, homeTab, tabBar,
            ancestors = mapOf(tray to listOf(tray, LIST, WINDOW)),
        )
        assertEquals(HomeFeed(LIST, LIST.bounds.copy(bottom = 2250), tray.bounds, homeTab.second), homeFeed(screen))
        assertNull(homeFeed(screen, everything - Platform.INSTAGRAM_FEED))
    }

    @Test
    fun `home feed is hidden in split screen, where bars take up most of the window`() {
        val list = LIST.copy(bounds = Bounds(0, 450, 1080, 980))
        val stories = tray.copy(bounds = Bounds(0, 450, 1080, 750))
        val screen = FakeScreen(
            INSTAGRAM, "$INSTAGRAM:id/reels_tray_container" to stories, homeTab,
            bounds = Bounds(0, 0, 1080, 1156),
            ancestors = mapOf(stories to listOf(list)),
        )
        assertEquals(HomeFeed(list, list.bounds, stories.bounds, homeTab.second), homeFeed(screen))
    }

    @Test
    fun `home feed is recognised by its tab once its stories are out of sight`() {
        assertEquals(HomeFeed(LIST, LIST.bounds, stories = null, homeTab.second), homeFeed(feedScreen(homeTab)))
        assertNull(homeFeed(feedScreen(homeTab.first to homeTab.second.copy(isSelected = false))))
        assertNull(homeFeed(feedScreen()))
    }

    @Test
    fun `stories are found even under another name, unless the feed was scrolled`() {
        val row = Node(bounds = tray.bounds)
        val post = Node(bounds = Bounds(0, 480, 1080, 2250))
        assertEquals(row.bounds, homeFeed(feedScreen(homeTab, children = listOf(row, post)))?.stories)
        assertNull(homeFeed(feedScreen(homeTab, children = listOf(post)))?.stories)

        val name = "$INSTAGRAM:id/row_feed_photo_profile_name" to Node(bounds = Bounds(100, 180, 600, 240))
        assertNull(homeFeed(feedScreen(homeTab, name, children = listOf(row, post)))?.stories)

        val scrolled = LIST.copy(canScrollBack = true)
        assertNull(homeFeed(feedScreen(homeTab, children = listOf(row, post), list = scrolled))?.stories)
    }

    @Test
    fun `stories being watched and pages opened from home are left alone`() {
        listOf("reel_viewer_title", "action_bar_button_back").forEach {
            val node = "$INSTAGRAM:id/$it" to Node(bounds = Bounds(0, 100, 500, 200))
            assertNull(homeFeed(feedScreen(homeTab, node)), it)
        }
    }

    // Whole apps

    @Test
    fun `X as a whole comes before its videos`() {
        val screen = FakeScreen(X, null to Node(name = "ImmersiveVideo", bounds = FULL_SCREEN))
        assertEquals(Detection(Platform.X_APP, wholeApp = true), detect(screen))
    }

    @Test
    fun `TikTok is blocked entirely`() {
        assertEquals(
            Detection(Platform.TIKTOK, wholeApp = true),
            detect(FakeScreen("com.zhiliaoapp.musically")),
        )
    }

    // Browsers

    @Test
    fun `short videos are detected in every known browser`() {
        Catalog.browserAddressBars.forEach { (browser, addressBar) ->
            val screen = FakeScreen(browser, addressBar to Node(text = "m.youtube.com/shorts/abc"))
            assertEquals(Detection(Platform.YOUTUBE_SHORTS, wholeApp = false), detect(screen), browser)
        }
    }

    @Test
    fun `address being typed is ignored`() {
        val screen = FakeScreen(CHROME, "$CHROME:id/url_bar" to Node(text = "tiktok.com", isFocused = true))
        assertNull(detect(screen))
    }

    // Settings

    @Test
    fun `allowed platform is left alone in its app and on the web`() {
        val blocked = everything - Platform.TIKTOK
        assertNull(detect(FakeScreen("com.zhiliaoapp.musically"), blocked))
        assertNull(detect(FakeScreen(CHROME, "$CHROME:id/url_bar" to Node(text = "tiktok.com")), blocked))
    }

    @Test
    fun `unknown app is left alone`() {
        assertNull(detect(FakeScreen("com.example.notes")))
    }

    @Test
    fun `only apps of blocked platforms and browsers are watched`() {
        val packages = ShortVideoDetector.packagesToWatch(setOf(Platform.INSTAGRAM_REELS))
        assertTrue(INSTAGRAM in packages)
        assertTrue(CHROME in packages)
        assertFalse(YOUTUBE in packages)
    }

    @Test
    fun `nothing is watched when nothing is blocked`() {
        assertEquals(emptySet(), ShortVideoDetector.packagesToWatch(emptySet()))
    }

    private class FakeScreen(
        override val packageName: String,
        private vararg val nodes: Pair<String?, Node>,
        override val bounds: Bounds = FULL_SCREEN,
        private val ancestors: Map<Node, List<Node>> = emptyMap(),
        private val surfaces: List<Node> = emptyList(),
        private val children: List<Node> = emptyList(),
    ) : Screen {
        override fun childrenOf(node: Node) = children

        override fun outline() = nodes.map { it.second }

        override fun ancestorsOf(node: Node) = ancestors[node].orEmpty()

        override fun surfacesIn(node: Node) = surfaces

        override fun nodesById(viewId: String) = nodes.filter { it.first == viewId }.map { it.second }

        override fun nodesByText(text: String) = nodes.map { it.second }.filter {
            it.text.orEmpty().contains(text, ignoreCase = true) ||
                it.description.orEmpty().contains(text, ignoreCase = true)
        }
    }

    /** A feed with a post on screen, among other [nodes]. */
    private fun feedScreen(
        vararg nodes: Pair<String?, Node>,
        surfaces: List<Node> = emptyList(),
        children: List<Node> = emptyList(),
        list: Node = LIST,
    ): Screen {
        val likeButton = Node(bounds = Bounds(0, 2210, 100, 2240))
        return FakeScreen(
            INSTAGRAM,
            "$INSTAGRAM:id/row_feed_button_like" to likeButton,
            *nodes,
            ancestors = mapOf(likeButton to listOf(Node(bounds = Bounds(0, 2200, 1080, 2250)), list, WINDOW)),
            surfaces = surfaces,
            children = children,
        )
    }

    private companion object {
        const val YOUTUBE = "com.google.android.youtube"
        const val INSTAGRAM = "com.instagram.android"
        const val FACEBOOK = "com.facebook.katana"
        const val SNAPCHAT = "com.snapchat.android"
        const val X = "com.twitter.android"
        const val CHROME = "com.android.chrome"
        val FULL_SCREEN = Bounds(0, 0, 1080, 2400)
        val WINDOW = Node(bounds = FULL_SCREEN)
        val LIST = Node(bounds = Bounds(0, 150, 1080, 2300), isScrollable = true)
        val BOTTOM_TAB = Bounds(216, 2140, 432, 2280)
    }
}
