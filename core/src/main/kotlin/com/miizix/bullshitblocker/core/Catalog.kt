package com.miizix.bullshitblocker.core

/**
 * Everything we know about third-party apps. When an update of one of them breaks detection, this
 * is the only file to touch.
 */
internal object Catalog {

    class App(val platform: Platform, val packages: Set<String>, val rules: List<Rule>)

    val apps = listOf(
        App(
            Platform.YOUTUBE_SHORTS,
            setOf("com.google.android.youtube"),
            listOf(
                FullScreenPlayer(
                    "com.google.android.youtube:id/reel_recycler",
                    "com.google.android.youtube:id/reel_player_page_container",
                    "com.google.android.youtube:id/reel_watch_fragment_root",
                    "com.google.android.youtube:id/reel_watch_player",
                ),
                SelectedTab("Shorts"),
            ),
        ),
        App(
            Platform.INSTAGRAM_REELS,
            setOf("com.instagram.android"),
            listOf(
                FullScreenPlayer("com.instagram.android:id/clips_viewer_view_pager"),
                SelectedTab("Reels"),
            ),
        ),
        App(
            Platform.TIKTOK,
            setOf(
                "com.zhiliaoapp.musically", // TikTok
                "com.ss.android.ugc.trill", // TikTok, Asia
                "com.zhiliaoapp.musically.go", // TikTok Lite
                "com.ss.android.ugc.aweme", // Douyin
                "com.ss.android.ugc.aweme.lite", // Douyin Lite
            ),
            listOf(WholeApp),
        ),
        App(Platform.X_APP, setOf("com.twitter.android"), listOf(WholeApp)),
        App(
            Platform.X_VIDEOS,
            setOf("com.twitter.android"),
            // Second-hand, from how other blockers describe version 12.
            listOf(NamedPlayer("ImmersiveVideo", "VideoTab")),
        ),
        App(
            Platform.FACEBOOK_REELS,
            setOf("com.facebook.katana"),
            // Facebook strips its view ids, so a reel opened from the feed cannot be recognised.
            listOf(SelectedTab("Reels", SelectedTab.Position.ANNOUNCED_AS_TAB)),
        ),
        App(
            Platform.SNAPCHAT_SPOTLIGHT,
            setOf("com.snapchat.android"),
            listOf(
                FullScreenPlayer("com.snapchat.android:id/spotlight_container"),
                SelectedTab("Spotlight"),
            ),
        ),
        App(
            Platform.OTHER_APPS,
            setOf(
                "video.like", // Likee
                "com.kwai.video", // Kwai
                "co.triller.droid", // Triller
            ),
            listOf(WholeApp),
        ),
    )

    /**
     * An app with feeds. There is nothing to leave there, so they get covered instead: the home page as
     * a whole, and the videos of any other feed.
     */
    class FeedApp(
        val packageName: String,
        val homePlatform: Platform,
        val videosPlatform: Platform,
        /** The tab of the home page, which goes back to its top when touched. */
        val homeTabId: String,
        /** The row at the top of the home page that opens stories. */
        val storyTrayId: String,
        /** Found on every page opened from another one. */
        val backButtonId: String,
        val videoIds: List<String>,
        /** What the descriptions read out to blind users start with. Always in lower case. */
        val descriptionStarts: Set<String>,
        /** Texts to look up to find these descriptions. */
        val descriptionLookups: List<String>,
        /** Parts of a post other than its media: what they are in is a feed. */
        val postIds: List<String>,
        /** Stories, which cover the feed and stay accessible. */
        val storyIds: List<String>,
        /** Panels that slide over the bottom of the feed. */
        val sheetIds: List<String>,
        /** What is at the bottom of the comments, themselves in such a panel. */
        val commentFieldIds: List<String>,
        val navigationBarId: String,
    ) {
        val pageIds get() = postIds + storyIds + sheetIds + commentFieldIds + navigationBarId
        val homeIds get() = listOf(homeTabId, storyTrayId, backButtonId)
    }

    /** Second-hand knowledge, from projects that automate Instagram: check it first if this breaks. */
    val feedApps = listOf(
        FeedApp(
            "com.instagram.android",
            homePlatform = Platform.INSTAGRAM_FEED,
            videosPlatform = Platform.INSTAGRAM_FEED_VIDEOS,
            homeTabId = "com.instagram.android:id/feed_tab",
            storyTrayId = "com.instagram.android:id/reels_tray_container",
            backButtonId = "com.instagram.android:id/action_bar_button_back",
            videoIds = listOf(
                "com.instagram.android:id/video_container",
                "com.instagram.android:id/video_states",
                "com.instagram.android:id/clips_video_container",
                "com.instagram.android:id/carousel_video_media_group",
            ),
            descriptionStarts = setOf("reel", "réel", "video", "vidéo", "hidden reel", "hidden video"),
            descriptionLookups = listOf("reel", "réel", "vid"),
            postIds = listOf(
                "com.instagram.android:id/row_feed_button_like",
                "com.instagram.android:id/row_feed_photo_profile_name",
            ),
            storyIds = listOf(
                "com.instagram.android:id/reel_viewer_media_container",
                "com.instagram.android:id/reel_viewer_image_view",
                "com.instagram.android:id/reel_viewer_progress_bar",
                "com.instagram.android:id/reel_viewer_timestamp",
                "com.instagram.android:id/reel_viewer_title",
            ),
            sheetIds = listOf("com.instagram.android:id/bottom_sheet_container_view"),
            commentFieldIds = listOf(
                "com.instagram.android:id/layout_comment_thread_edittext",
                "com.instagram.android:id/layout_comment_thread_edittext_multiline",
            ),
            navigationBarId = "com.instagram.android:id/tab_bar",
        ),
    )

    /** Browser package to the view id of its address bar. */
    val browserAddressBars = mapOf(
        "com.android.chrome" to "com.android.chrome:id/url_bar",
        "com.chrome.beta" to "com.chrome.beta:id/url_bar",
        "com.brave.browser" to "com.brave.browser:id/url_bar",
        "com.microsoft.emmx" to "com.microsoft.emmx:id/url_bar",
        "com.vivaldi.browser" to "com.vivaldi.browser:id/url_bar",
        "com.sec.android.app.sbrowser" to "com.sec.android.app.sbrowser:id/location_bar_edit_text",
        "org.mozilla.firefox" to "org.mozilla.firefox:id/mozac_browser_toolbar_url_view",
        "com.opera.browser" to "com.opera.browser:id/url_field",
        "com.duckduckgo.mobile.android" to "com.duckduckgo.mobile.android:id/omnibarTextInput",
    )
}
