package com.miizix.bullshitblocker.core

/** Recognises short video pages from what a browser shows in its address bar. */
internal object ShortVideoUrl {

    /** [address] may lack its scheme, as browsers hide it. */
    fun platformOf(address: String): Platform? {
        val url = address.trim().substringAfter("://")
        if (url.any(Char::isWhitespace)) return null // A search, not an address.

        val host = url.takeWhile { it !in "/?#:" }.lowercase()
        val path = url.substringBefore('?').substringBefore('#')
            .split('/').drop(1).filter(String::isNotEmpty).map(String::lowercase)

        return when {
            host.isOn("tiktok.com") || host.isOn("douyin.com") -> Platform.TIKTOK
            host.isOn("youtube.com") ->
                Platform.YOUTUBE_SHORTS.takeIf { path.firstOrNull() == "shorts" }
            host.isOn("instagram.com") ->
                // instagram.com/reels, /reel/<id> and /<user>/reel/<id>, but not the grid of
                // thumbnails at /<user>/reels.
                Platform.INSTAGRAM_REELS.takeIf {
                    path.firstOrNull() in REEL_PATHS || path.getOrNull(1) == "reel"
                }
            host.isOn("facebook.com") ->
                Platform.FACEBOOK_REELS.takeIf { path.firstOrNull() in REEL_PATHS }
            host.isOn("snapchat.com") ->
                Platform.SNAPCHAT_SPOTLIGHT.takeIf { "spotlight" in path }
            host.isOn("likee.video") || host.isOn("kwai.com") || host.isOn("triller.co") ->
                Platform.OTHER_APPS
            else -> null
        }
    }

    private val REEL_PATHS = setOf("reel", "reels")

    private fun String.isOn(domain: String) = this == domain || endsWith(".$domain")
}
