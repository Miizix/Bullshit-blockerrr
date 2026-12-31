package com.miizix.bullshitblocker.service

import android.view.accessibility.AccessibilityNodeInfo
import com.miizix.bullshitblocker.core.Bounds
import com.miizix.bullshitblocker.core.Platform
import com.miizix.bullshitblocker.core.ShortVideoDetector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lets the user capture how a screen is built when its videos get past us, to fix the detection
 * without plugging the phone into a computer. The UI asks, [BlockerService] answers.
 */
object ScreenAnalysis {
    sealed interface State {
        data object Idle : State
        data object Waiting : State
        data class Done(val report: String) : State
    }

    /** Time for the user to open the app and find a video. */
    const val DELAY_MS = 15_000L

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    fun request() {
        _state.value = State.Waiting
    }

    fun clear() {
        _state.value = State.Idle
    }

    internal fun complete(root: AccessibilityNodeInfo?, blocked: Set<Platform>) {
        _state.value = root?.let { State.Done(describe(it, blocked)) } ?: State.Idle
    }

    /**
     * One line per view that could help recognise the screen. Texts and descriptions are personal,
     * so only the words of [KEYWORDS] found in them are reported.
     */
    private fun describe(root: AccessibilityNodeInfo, blocked: Set<Platform>) = buildString {
        val window = AccessibilityScreen(root)
        appendLine("${window.packageName} ${window.bounds.format()}")
        ShortVideoDetector.homeFeed(window, blocked)?.let { home ->
            appendLine("home area=${home.area.format()} stories=${home.stories?.format()} canScrollBack=${home.list.canScrollBack}")
        }
        ShortVideoDetector.feed(window, blocked)?.let { feed ->
            appendLine("feed list=${feed.list?.bounds?.format()} area=${feed.area.format()} videos=${feed.videos.map { it.format() }}")
        }
        var remaining = MAX_NODES

        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (remaining-- <= 0) return
            val id = node.viewIdResourceName?.substringAfter('/')
            val words = listOfNotNull(node.text, node.contentDescription).joinToString(" ")
                .let { text -> KEYWORDS.filter { text.contains(it, ignoreCase = true) } }
            if (id != null || words.isNotEmpty() || node.isScrollable || node.isSurface) {
                append(depth).append(' ').append(node.className?.toString()?.substringAfterLast('.'))
                if (id != null) append(" #").append(id)
                append(' ').append(node.screenBounds().format())
                if (!node.isVisibleToUser) append(" hidden")
                if (node.isSelected) append(" selected")
                if (node.isScrollable) append(" scrollable")
                if (words.isNotEmpty()) append(" words=").append(words.joinToString(","))
                appendLine()
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let { visit(it, depth + 1) }
        }
        visit(root, 0)
    }

    private fun Bounds.format() = "[$left,$top][$right,$bottom]"

    private const val MAX_NODES = 2_000
    private val KEYWORDS = listOf("Reel", "Réel", "Short", "Spotlight", "Video", "Vidéo", "Photo")
}
