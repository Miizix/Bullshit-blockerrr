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

    /** The only packages worth watching to block these platforms. Empty when there is nothing to block. */
    fun packagesToWatch(blocked: Set<Platform>): Set<String> {
        if (blocked.isEmpty()) return emptySet()
        return Catalog.apps.filter { it.platform in blocked }.flatMap { it.packages }.toSet() +
            Catalog.browserAddressBars.keys
    }

    private fun detectInBrowser(screen: Screen, addressBarId: String, blocked: Set<Platform>): Detection? =
        screen.nodesById(addressBarId)
            // While focused, the bar holds what the user is typing, not where they are.
            .filter { it.isVisible && !it.isFocused }
            .firstNotNullOfOrNull { it.text?.let(ShortVideoUrl::platformOf) }
            ?.takeIf { it in blocked }
            ?.let { Detection(it, wholeApp = false) }
}
