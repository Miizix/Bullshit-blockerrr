package com.miizix.bullshitblocker.core

import kotlin.test.Test
import kotlin.test.assertEquals

class ShortVideoUrlTest {

    @Test
    fun `short video pages are recognised`() {
        val expected = mapOf(
            "https://www.youtube.com/shorts/dQw4w9WgXcQ" to Platform.YOUTUBE_SHORTS,
            "m.youtube.com/shorts" to Platform.YOUTUBE_SHORTS,
            "youtube.com/shorts/abc?feature=share" to Platform.YOUTUBE_SHORTS,
            "instagram.com/reels/" to Platform.INSTAGRAM_REELS,
            "www.instagram.com/reel/C1a2b3" to Platform.INSTAGRAM_REELS,
            "instagram.com/some.user/reel/C1a2b3/" to Platform.INSTAGRAM_REELS,
            "tiktok.com" to Platform.TIKTOK,
            "vm.tiktok.com/ZM123/" to Platform.TIKTOK,
            "TikTok.com:443/@user" to Platform.TIKTOK,
            "m.facebook.com/reel/123" to Platform.FACEBOOK_REELS,
            "snapchat.com/spotlight/abc" to Platform.SNAPCHAT_SPOTLIGHT,
            "www.snapchat.com/@user/spotlight/abc" to Platform.SNAPCHAT_SPOTLIGHT,
            "likee.video/@user" to Platform.OTHER_APPS,
        )
        expected.forEach { (address, platform) ->
            assertEquals(listOf(platform), ShortVideoUrl.platformsOf(address), address)
        }
    }

    @Test
    fun `everything else is left alone`() {
        val addresses = listOf(
            "",
            "youtube.com",
            "youtube.com/watch?v=abc",
            "youtube.com/results?search_query=/shorts/",
            "youtube.com/@channel/shorts",
            "instagram.com",
            "instagram.com/some.user/reels/",
            "instagram.com/direct/inbox",
            "facebook.com/groups/reels",
            "snapchat.com/add/user",
            "nottiktok.com",
            "netflix.com",
            "tiktok.com.example.org",
            "example.org/tiktok.com",
            "google.com/search?q=tiktok.com",
            "how to quit tiktok.com",
        )
        addresses.forEach { assertEquals(emptyList(), ShortVideoUrl.platformsOf(it), it) }
    }

    @Test
    fun `X can be blocked as a whole or for its videos only`() {
        listOf("x.com", "https://x.com/home", "mobile.twitter.com/user", "x.com/user/status/123", "x.com/user/status/123/photo/1")
            .forEach { assertEquals(listOf(Platform.X_APP), ShortVideoUrl.platformsOf(it), it) }
        listOf("x.com/user/status/123/video/1", "twitter.com/user/status/123/video/1?s=20")
            .forEach { assertEquals(listOf(Platform.X_APP, Platform.X_VIDEOS), ShortVideoUrl.platformsOf(it), it) }
    }
}
