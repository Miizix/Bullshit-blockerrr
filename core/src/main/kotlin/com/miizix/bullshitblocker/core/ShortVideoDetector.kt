package com.miizix.bullshitblocker.core

/** Short videos found on screen. [wholeApp] means the app has nothing else to go back to. */
data class Detection(val platform: Platform, val wholeApp: Boolean)

/**
 * A feed that holds videos, or may at any time. [list] is what scrolls, and is null when only some
 * videos were recognised, not what they are in. Only what is within [area] is on screen. [landmark]
 * moves along with the videos, when there are any.
 */
data class Feed(val list: Node?, val area: Bounds, val videos: List<Bounds>, val landmark: Node? = null)

/** View ids and texts to look for on a [Screen]. */
data class Lookups(val ids: Set<String>, val texts: Set<String>)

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

    /**
     * Returns the feed on [screen] and its videos, or null if there is nothing to hide there.
     * [knownList] is the list of the feed last seen on this screen, if it is still there.
     */
    fun feed(screen: Screen, blocked: Set<Platform>, knownList: Node? = null): Feed? {
        val app = feedVideosOf(screen.packageName, blocked) ?: return null
        if (app.storyIds.any { screen.hasVisible(it) }) return null

        val named = app.videoIds.flatMap(screen::nodesById) + app.descriptionLookups
            .flatMap(screen::nodesByText)
            .filter { it.isDescribedAs(app.descriptionStarts) }
        val visible = named.filter { it.isVisible && it.bounds.height > 0 }
        val list = app.findList(screen, visible) ?: knownList
        val area = app.uncoveredPart(list?.bounds ?: screen.bounds, screen) ?: return null

        val videos = if (list == null) {
            visible.filter { it.bounds.height <= screen.bounds.height * MAX_HEIGHT_OUTSIDE_FEED }
                .largerThan(MIN_NAMED_WIDTH, area)
        } else {
            // Whatever its name, something that plays in a feed is a video.
            visible.filter { it.bounds in list.bounds }.largerThan(MIN_NAMED_WIDTH, area) +
                screen.surfacesIn(list).filter { it.isVisible }.largerThan(MIN_SURFACE_WIDTH, area)
        }
        if (list == null && videos.isEmpty()) return null
        return Feed(list, area, videos.withoutNested(), landmark = visible.maxByOrNull { it.bounds.height })
    }

    /** Everything [detect] and [feed] will ask an app for, so that it can be fetched in one go. */
    fun lookupsFor(packageName: String, blocked: Set<Platform>): Lookups {
        Catalog.browserAddressBars[packageName]?.let { return Lookups(setOf(it), emptySet()) }
        val rules = Catalog.apps.find { packageName in it.packages && it.platform in blocked }?.rules.orEmpty()
        val feed = feedVideosOf(packageName, blocked)
        return Lookups(
            ids = rules.filterIsInstance<FullScreenPlayer>().flatMap { it.viewIds }.toSet() + feed?.allIds.orEmpty(),
            texts = rules.filterIsInstance<SelectedTab>().map { it.label }.toSet() + feed?.descriptionLookups.orEmpty(),
        )
    }

    /** The part of [lookupsFor] needed to find the videos of a feed that is already known. */
    fun lookupsInFeed(packageName: String, blocked: Set<Platform>): Lookups {
        val feed = feedVideosOf(packageName, blocked)
        return Lookups(feed?.videoIds.orEmpty().toSet(), feed?.descriptionLookups.orEmpty().toSet())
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

    private fun feedVideosOf(packageName: String, blocked: Set<Platform>) =
        Catalog.feedVideos.find { it.packageName == packageName && it.platform in blocked }

    private fun Screen.hasVisible(viewId: String) = nodesById(viewId).any(Node::isVisible)

    private fun Node.isDescribedAs(starts: Set<String>): Boolean {
        val description = description?.trimStart()?.lowercase() ?: return false
        return starts.any { description.startsWith(it) && description.getOrNull(it.length)?.isLetter() != true }
    }

    private fun Catalog.FeedVideos.findList(screen: Screen, videos: List<Node>): Node? {
        fun Node.isListIn(screen: Screen) = isScrollable &&
            bounds.width >= screen.bounds.width * MIN_LIST_WIDTH &&
            bounds.height >= screen.bounds.height * MIN_LIST_HEIGHT

        val post = postIds.firstNotNullOfOrNull { id -> screen.nodesById(id).find(Node::isVisible) }
        post?.let { screen.ancestorsOf(it).find { list -> list.isListIn(screen) } }?.let { return it }

        val video = videos.find { it.bounds.width >= screen.bounds.width * MIN_LIST_WIDTH } ?: return null
        // A carousel scrolls too, but it is no taller than the video.
        return screen.ancestorsOf(video).find { it.isListIn(screen) && it.bounds.height > video.bounds.height }
    }

    /** What is left of [area] above panels and the navigation bar, or null if that is nothing. */
    private fun Catalog.FeedVideos.uncoveredPart(area: Bounds, screen: Screen): Bounds? {
        val window = screen.bounds
        fun Node.isPanel() = bounds.width >= window.width * MIN_LIST_WIDTH && bounds.height > 0 &&
            // Otherwise it is what holds the feed, or takes up as much room.
            bounds.top > area.top + window.height * MIN_UNCOVERED_HEIGHT
        fun visible(ids: List<String>) = ids.flatMap(screen::nodesById).filter { it.isVisible && it.bounds.height > 0 }

        val panels = visible(sheetIds).filter { it.isPanel() }.map { it.bounds.top }
        val comments = visible(commentFieldIds).map { field ->
            val top = screen.ancestorsOf(field).filter { it.isPanel() }.minOfOrNull { it.bounds.top } ?: field.bounds.top
            // With no comments above their field, this is not the panel: it must take up the whole screen.
            if (field.bounds.top - top < window.height * MIN_COMMENTS_HEIGHT) return null
            top
        }
        val navigationBar = visible(listOf(navigationBarId))
            // Videos show around a bar that floats over them.
            .filter { it.bounds.width >= window.width && it.bounds.top > window.centerY }
            .map { it.bounds.top }
        return area.copy(bottom = (panels + comments + navigationBar + area.bottom).min()).takeIf { it.height > 0 }
    }

    /** Leaves out icons and thumbnails. */
    private fun List<Node>.largerThan(share: Double, area: Bounds) = map { it.bounds }.mapNotNull { bounds ->
        val isSlidingIn = (bounds.left <= area.left || bounds.right >= area.right) &&
            bounds.width > 0 && bounds.height >= area.width * MIN_SLIDE_HEIGHT
        when {
            // The next picture of a carousel: hide the whole of it rather than chase it sideways.
            isSlidingIn -> bounds.copy(left = area.left, right = area.right)
            bounds.width >= area.width * share -> bounds
            else -> null
        }
    }

    private fun List<Bounds>.withoutNested() = distinct().let { all ->
        all.filter { inner -> all.none { outer -> outer != inner && inner in outer } }
    }

    private const val MIN_LIST_WIDTH = 0.9
    private const val MIN_LIST_HEIGHT = 0.5
    private const val MIN_NAMED_WIDTH = 0.4
    private const val MIN_SURFACE_WIDTH = 0.15
    private const val MIN_SLIDE_HEIGHT = 0.9

    /** Outside of a feed, taller videos are stories and full screen players. */
    private const val MAX_HEIGHT_OUTSIDE_FEED = 0.75

    private const val MIN_UNCOVERED_HEIGHT = 0.1
    private const val MIN_COMMENTS_HEIGHT = 0.1
}
