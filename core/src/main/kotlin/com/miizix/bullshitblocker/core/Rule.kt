package com.miizix.bullshitblocker.core

/** One way of recognising short videos on a [Screen]. */
sealed interface Rule {
    fun matches(screen: Screen): Boolean
}

/** The app is nothing but short videos. */
data object WholeApp : Rule {
    override fun matches(screen: Screen) = true
}

/**
 * The short video player is on screen.
 *
 * It has to fill most of the window: feeds also embed previews and keep off-screen pages around,
 * and those must not get the user kicked out of the app.
 */
data class FullScreenPlayer(val viewIds: List<String>) : Rule {
    constructor(vararg viewIds: String) : this(viewIds.toList())

    override fun matches(screen: Screen) = viewIds.any { id ->
        screen.nodesById(id).any { it.isVisible && it.bounds.fillsMostOf(screen.bounds) }
    }
}

/**
 * The same, for apps made with Compose: there, names have no package and can only be found by going
 * through the screen. The video may not fill it, but it is as wide. A tab only counts once selected.
 */
data class NamedPlayer(val names: Set<String>) : Rule {
    constructor(vararg names: String) : this(names.toSet())

    override fun matches(screen: Screen) = screen.outline().any {
        it.name in names && it.isVisible && (it.isSelected || it.bounds.width >= screen.bounds.width * MIN_WIDTH)
    }

    private companion object {
        const val MIN_WIDTH = 0.6
    }
}

/**
 * The tab named [label] is selected in the app's navigation bar. Survives the renaming of view ids,
 * since tab names are brand names and are the same in most languages.
 *
 * Profile and channel pages have a tab with the same name, higher up on the screen, that only lists
 * videos. [position] tells them apart.
 */
data class SelectedTab(val label: String, val position: Position = Position.BOTTOM_BAR) : Rule {

    enum class Position {
        /** In the lowest part of the window. */
        BOTTOM_BAR,

        /**
         * Anywhere, as long as the description also gives the tab's rank ("Reels, tab 2 of 6").
         * For apps whose navigation bar can be at the top.
         */
        ANNOUNCED_AS_TAB,
    }

    override fun matches(screen: Screen) = screen.nodesByText(label).any { node ->
        node.isVisible && node.isSelected && when (position) {
            Position.BOTTOM_BAR -> node.isNamed(label) && node.isInBottomBarOf(screen.bounds)
            Position.ANNOUNCED_AS_TAB -> node.startsWithName(label)
        }
    }

    private fun Node.isNamed(label: String) =
        text.equals(label, ignoreCase = true) ||
            description.equals(label, ignoreCase = true) ||
            startsWithName(label)

    private fun Node.startsWithName(label: String) =
        description?.startsWith("$label,", ignoreCase = true) == true

    private fun Node.isInBottomBarOf(window: Bounds) =
        bounds.centerY >= window.top + window.height * BOTTOM_BAR_START

    private companion object {
        const val BOTTOM_BAR_START = 0.8
    }
}
