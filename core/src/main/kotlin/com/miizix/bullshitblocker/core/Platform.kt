package com.miizix.bullshitblocker.core

/**
 * A source of short videos the user can block or allow as a whole, in its app and on the web.
 *
 * [id] is what gets persisted: never change it for an existing entry.
 */
enum class Platform(val id: String) {
    YOUTUBE_SHORTS("youtube_shorts"),
    INSTAGRAM_REELS("instagram_reels"),
    INSTAGRAM_FEED_VIDEOS("instagram_feed_videos"),
    TIKTOK("tiktok"),
    FACEBOOK_REELS("facebook_reels"),
    SNAPCHAT_SPOTLIGHT("snapchat_spotlight"),
    OTHER_APPS("other_apps"),
}
