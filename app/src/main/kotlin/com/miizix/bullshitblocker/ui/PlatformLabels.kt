package com.miizix.bullshitblocker.ui

import androidx.annotation.StringRes
import com.miizix.bullshitblocker.R
import com.miizix.bullshitblocker.core.Platform

@get:StringRes
val Platform.nameRes: Int
    get() = when (this) {
        Platform.YOUTUBE_SHORTS -> R.string.platform_youtube_shorts
        Platform.INSTAGRAM_REELS -> R.string.platform_instagram_reels
        Platform.INSTAGRAM_FEED -> R.string.platform_instagram_feed
        Platform.INSTAGRAM_FEED_VIDEOS -> R.string.platform_instagram_feed_videos
        Platform.TIKTOK -> R.string.platform_tiktok
        Platform.X_VIDEOS -> R.string.platform_x_videos
        Platform.X_APP -> R.string.platform_x_app
        Platform.FACEBOOK_REELS -> R.string.platform_facebook_reels
        Platform.SNAPCHAT_SPOTLIGHT -> R.string.platform_snapchat_spotlight
        Platform.OTHER_APPS -> R.string.platform_other_apps
    }

/** What blocking this platform covers, and what it leaves alone. */
@get:StringRes
val Platform.scopeRes: Int
    get() = when (this) {
        Platform.YOUTUBE_SHORTS -> R.string.scope_youtube_shorts
        Platform.INSTAGRAM_REELS -> R.string.scope_instagram_reels
        Platform.INSTAGRAM_FEED -> R.string.scope_instagram_feed
        Platform.INSTAGRAM_FEED_VIDEOS -> R.string.scope_instagram_feed_videos
        Platform.TIKTOK -> R.string.scope_tiktok
        Platform.X_VIDEOS -> R.string.scope_x_videos
        Platform.X_APP -> R.string.scope_x_app
        Platform.FACEBOOK_REELS -> R.string.scope_facebook_reels
        Platform.SNAPCHAT_SPOTLIGHT -> R.string.scope_snapchat_spotlight
        Platform.OTHER_APPS -> R.string.scope_other_apps
    }
