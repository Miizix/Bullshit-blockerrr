package com.miizix.bullshitblocker.core

/** Short videos found on screen. [wholeApp] means the app has nothing else to go back to. */
data class Detection(val platform: Platform, val wholeApp: Boolean)

/**
 * A feed that holds videos, or may at any time. [list] is what scrolls, and is null when only some
 * videos were recognised, not what they are in. Only what is within [area] is on screen. [landmark]
 * moves along with the videos, when there are any.
 */
data class Feed(val list: Node?, val area: Bounds, val videos: List<Bounds>, val landmark: Node? = null)

/**
 * The home page of an app, all of it a feed: [list] is what scrolls and [area] what shows of it.
 * [stories] is the part at its top worth keeping, if it is on screen. Touching [tab] leads to that top.
 */
data class HomeFeed(val list: Node, val area: Bounds, val stories: Bounds?, val tab: Node)

/** View ids and texts to look for on a [Screen]. */
data class Lookups(val ids: Set<String>, val texts: Set<String>)

object ShortVideoDetector {

    /** Returns the short videos on [screen], or null if there are none or their platform is not in [blocked]. */
    fun detect(screen: Screen, blocked: Set<Platform>): Detection? {
        Catalog.browserAddressBars[screen.packageName]?.let { addressBarId ->
            return detectInBrowser(screen, addressBarId, blocked)
        }
        return blockedApps(screen.packageName, blocked).firstNotNullOfOrNull { app ->
            app.rules.find { it.matches(screen) }?.let { Detection(app.platform, wholeApp = it is WholeApp) }
        }
    }

    /** Returns the home page on [screen], or null if this is another page or it does not have to be hidden. */
    fun homeFeed(screen: Screen, blocked: Set<Platform>): HomeFeed? {
        val app = feedApp(screen.packageName)?.takeIf { it.homePlatform in blocked } ?: return null
        if (app.storyIds.any { screen.hasVisible(it) } || screen.hasVisible(app.backButtonId)) return null

        // Stories and videos in full screen hide the tabs, but may leave the home page behind them.
        val homeTab = screen.nodesById(app.homeTabId).find(Node::isVisible) ?: return null
        val tray = screen.nodesById(app.storyTrayId)
            .find { it.isVisible && it.bounds.height > 0 && it.bounds.width >= screen.bounds.width * MIN_LIST_WIDTH }
        if (tray == null && !homeTab.isSelected) return null

        val list = tray?.let { screen.listAround(it) } ?: app.findList(screen, videos = emptyList()) ?: return null
        val area = app.uncoveredPart(list.bounds, screen) ?: return null
        val stories = tray?.bounds ?: app.firstRowWithoutPost(list, screen)
        return HomeFeed(list, area, stories, homeTab)
    }

    /**
     * Returns the feed on [screen] and its videos, or null if there is nothing to hide there.
     * [knownList] is the list of the feed last seen on this screen, if it is still there.
     */
    fun feed(screen: Screen, blocked: Set<Platform>, knownList: Node? = null): Feed? {
        val app = feedApp(screen.packageName)?.takeIf { it.videosPlatform in blocked } ?: return null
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
        val rules = blockedApps(packageName, blocked).flatMap { it.rules }
        val feedApp = feedApp(packageName)
        val hidesHome = feedApp?.homePlatform in blocked
        val hidesVideos = feedApp?.videosPlatform in blocked
        return Lookups(
            ids = buildSet {
                rules.filterIsInstance<FullScreenPlayer>().forEach { addAll(it.viewIds) }
                if (feedApp != null && (hidesHome || hidesVideos)) addAll(feedApp.pageIds)
                if (feedApp != null && hidesHome) addAll(feedApp.homeIds)
                if (feedApp != null && hidesVideos) addAll(feedApp.videoIds)
            },
            texts = buildSet {
                rules.filterIsInstance<SelectedTab>().forEach { add(it.label) }
                if (feedApp != null && hidesVideos) addAll(feedApp.descriptionLookups)
            },
        )
    }

    /** The part of [lookupsFor] needed to find the videos of a feed that is already known. */
    fun lookupsInFeed(packageName: String, blocked: Set<Platform>): Lookups {
        val feedApp = feedApp(packageName)?.takeIf { it.videosPlatform in blocked }
        return Lookups(feedApp?.videoIds.orEmpty().toSet(), feedApp?.descriptionLookups.orEmpty().toSet())
    }

    /** The only packages worth watching to block these platforms. Empty when there is nothing to block. */
    fun packagesToWatch(blocked: Set<Platform>): Set<String> {
        if (blocked.isEmpty()) return emptySet()
        return Catalog.apps.filter { it.platform in blocked }.flatMap { it.packages }.toSet() +
            Catalog.feedApps.filter { it.homePlatform in blocked || it.videosPlatform in blocked }.map { it.packageName } +
            Catalog.browserAddressBars.keys
    }

    private fun detectInBrowser(screen: Screen, addressBarId: String, blocked: Set<Platform>): Detection? =
        screen.nodesById(addressBarId)
            // While focused, the bar holds what the user is typing, not where they are.
            .filter { it.isVisible && !it.isFocused }
            .firstNotNullOfOrNull { bar -> bar.text?.let(ShortVideoUrl::platformsOf)?.find { it in blocked } }
            ?.let { Detection(it, wholeApp = false) }

    private fun blockedApps(packageName: String, blocked: Set<Platform>) =
        Catalog.apps.filter { packageName in it.packages && it.platform in blocked }

    private fun feedApp(packageName: String) = Catalog.feedApps.find { it.packageName == packageName }

    private fun Screen.hasVisible(viewId: String) = nodesById(viewId).any(Node::isVisible)

    private fun Node.isDescribedAs(starts: Set<String>): Boolean {
        val description = description?.trimStart()?.lowercase() ?: return false
        return starts.any { description.startsWith(it) && description.getOrNull(it.length)?.isLetter() != true }
    }

    private fun Catalog.FeedApp.findList(screen: Screen, videos: List<Node>): Node? {
        val post = postIds.firstNotNullOfOrNull { id -> screen.nodesById(id).find(Node::isVisible) }
        post?.let { screen.listAround(it) }?.let { return it }

        val video = videos.find { it.bounds.width >= screen.bounds.width * MIN_LIST_WIDTH }
        return video?.let { screen.listAround(it) }
    }

    /** The feed [node] is in. A carousel or a row of stories scrolls too, but is no taller than its content. */
    private fun Screen.listAround(node: Node) = ancestorsOf(node).find {
        it.isScrollable && it.bounds.height > node.bounds.height &&
            it.bounds.width >= bounds.width * MIN_LIST_WIDTH && it.bounds.height >= bounds.height * MIN_LIST_HEIGHT
    }

    /** Stories, whatever their name: they come first, are not as tall as a picture, and are not a post. */
    private fun Catalog.FeedApp.firstRowWithoutPost(list: Node, screen: Screen): Bounds? {
        if (list.canScrollBack) return null
        val row = screen.childrenOf(list).firstOrNull { it.isVisible && it.bounds.height > 0 }?.bounds ?: return null
        val posts = postIds.flatMap(screen::nodesById).filter(Node::isVisible)
        return row.takeIf { it.height <= it.width * MAX_STORIES_HEIGHT && posts.none { post -> post.bounds in row } }
    }

    /** What is left of [area] above panels and the navigation bar, or null if that is nothing. */
    private fun Catalog.FeedApp.uncoveredPart(area: Bounds, screen: Screen): Bounds? {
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

    /** In split screen, bars leave less than half of the window to the feed. */
    private const val MIN_LIST_HEIGHT = 0.25
    private const val MAX_STORIES_HEIGHT = 0.45
    private const val MIN_NAMED_WIDTH = 0.4
    private const val MIN_SURFACE_WIDTH = 0.15
    private const val MIN_SLIDE_HEIGHT = 0.9

    /** Outside of a feed, taller videos are stories and full screen players. */
    private const val MAX_HEIGHT_OUTSIDE_FEED = 0.75

    private const val MIN_UNCOVERED_HEIGHT = 0.1
    private const val MIN_COMMENTS_HEIGHT = 0.1
}
