package com.miizix.bullshitblocker.core

/**
 * A source of short videos the user can block or allow as a whole, in its app and on the web.
 *
 * [id] is what gets persisted: never change it for an existing entry. Those that go further than short
 * videos are not [blockedByDefault].
 */
enum class Platform(val id: String, val blockedByDefault: Boolean = true) {
    YOUTUBE_SHORTS("youtube_shorts"),
    INSTAGRAM_REELS("instagram_reels"),
    INSTAGRAM_FEED("instagram_feed"),
    INSTAGRAM_FEED_VIDEOS("instagram_feed_videos"),
    TIKTOK("tiktok"),
    X_VIDEOS("x_videos"),
    X_APP("x_app", blockedByDefault = false),
    FACEBOOK_REELS("facebook_reels"),
    SNAPCHAT_SPOTLIGHT("snapchat_spotlight"),
    OTHER_APPS("other_apps"),
}
