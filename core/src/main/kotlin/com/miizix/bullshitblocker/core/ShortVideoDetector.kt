package com.miizix.bullshitblocker.core

/** Short videos found on screen. [wholeApp] means the app has nothing else to go back to. */
data class Detection(val platform: Platform, val wholeApp: Boolean)

object ShortVideoDetector {

    /** Returns the short videos on [screen], or null if there are none or their platform is not in [blocked]. */
    fun detect(screen: Screen, blocked: Set<Platform>): Detection? {
        Catalog.browserAddressBars[screen.packageName]?.let { addressBarId ->
            return detectInBrowser(screen, addressBarId, blocked)
        }
        val app = Catalog.apps.find { screen.packageName in it.packages } ?: return null
        if (app.platform !in blocked) return null
        val rule = app.rules.find { it.matches(screen) } ?: return null
        return Detection(app.platform, wholeApp = rule is WholeApp)
    }

    /** Returns the videos of [screen] to cover because they play inside a feed. */
    fun feedVideos(screen: Screen, blocked: Set<Platform>): List<Node> {
        val feed = Catalog.feedVideos
            .find { it.packageName == screen.packageName && it.platform in blocked }
            ?: return emptyList()
        if (feed.idsAboveFeed.any { id -> screen.nodesById(id).any(Node::isVisible) }) return emptyList()

        val byId = feed.viewIds.flatMap(screen::nodesById)
        val byDescription = feed.descriptionPrefixes.flatMap { prefix ->
            screen.nodesByText(prefix).filter { it.description?.startsWith(prefix, ignoreCase = true) == true }
        }
        return (byId + byDescription)
            .filter { it.isVisible && it.bounds.isFeedVideoIn(screen.bounds) }
            .withoutNested()
    }

    /** The only packages worth watching to block these platforms. Empty when there is nothing to block. */
    fun packagesToWatch(blocked: Set<Platform>): Set<String> {
        if (blocked.isEmpty()) return emptySet()
        return Catalog.apps.filter { it.platform in blocked }.flatMap { it.packages }.toSet() +
            Catalog.feedVideos.filter { it.platform in blocked }.map { it.packageName } +
            Catalog.browserAddressBars.keys
    }

    private fun detectInBrowser(screen: Screen, addressBarId: String, blocked: Set<Platform>): Detection? =
        screen.nodesById(addressBarId)
            // While focused, the bar holds what the user is typing, not where they are.
            .filter { it.isVisible && !it.isFocused }
            .firstNotNullOfOrNull { it.text?.let(ShortVideoUrl::platformOf) }
            ?.takeIf { it in blocked }
            ?.let { Detection(it, wholeApp = false) }

    /** Leaves out icons and thumbnails, as well as stories and players that take up the screen. */
    private fun Bounds.isFeedVideoIn(window: Bounds) =
        width >= window.width * MIN_FEED_VIDEO_WIDTH &&
            height > 0 && height <= window.height * MAX_FEED_VIDEO_HEIGHT

    private fun List<Node>.withoutNested() = distinctBy { it.bounds }.let { all ->
        all.filter { inner -> all.none { outer -> outer !== inner && inner.bounds in outer.bounds } }
    }

    private const val MIN_FEED_VIDEO_WIDTH = 0.5
    private const val MAX_FEED_VIDEO_HEIGHT = 0.75
}
