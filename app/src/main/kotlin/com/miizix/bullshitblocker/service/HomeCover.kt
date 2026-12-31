package com.miizix.bullshitblocker.service

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.animation.CycleInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import com.miizix.bullshitblocker.R
import com.miizix.bullshitblocker.core.Bounds
import com.miizix.bullshitblocker.core.ShuffleBag

/**
 * What the user sees in place of a home feed: a brain and a phrase, right under the stories.
 *
 * It takes the touches meant for the feed, so nothing moves underneath. [onTouchOutside] is told of
 * the others. To be used on the main thread only.
 */
class HomeCover(private val service: AccessibilityService, private val onTouchOutside: () -> Unit) {
    private val phrases by lazy { ShuffleBag(service.resources.getStringArray(R.array.home_phrases).toList()) }

    private var bounds: Bounds? = null
    private var storiesBounds: Bounds? = null
    private var inFront = emptyList<Bounds>()

    private var main: MainView? = null
    /** Hides the stories. On its own, so that the rest stays still. */
    private var lid: CoverView? = null

    /** While something else of ours is in front, which the cover would end up on top of. */
    var isSuspended = false
        set(value) {
            field = value
            update()
        }

    /** Covers [area], except for the [stories] at its top. */
    fun show(area: Bounds, stories: Bounds?) {
        bounds = area.copy(top = (stories?.bottom ?: area.top).coerceIn(area.top, area.bottom))
        storiesBounds = null
        update()
    }

    /** Covers all of [area], without moving what already covers a part of it. */
    fun showWithoutStories(area: Bounds) {
        val top = bounds?.top?.coerceIn(area.top, area.bottom) ?: area.top
        bounds = area.copy(top = top)
        storiesBounds = area.copy(bottom = top)
        update()
    }

    /** Same as [showWithoutStories], when the area is not known. */
    fun hideStories() {
        val below = bounds ?: return
        if (storiesBounds != null) return
        storiesBounds = below.copy(top = (below.top - below.width * MAX_STORIES_HEIGHT).toInt().coerceAtLeast(0), bottom = below.top)
        update()
    }

    /** Leaves these windows visible and usable. */
    fun setInFront(windows: List<Bounds>) {
        if (windows == inFront) return
        inFront = windows
        update()
    }

    fun hide() {
        bounds = null
        storiesBounds = null
        update()
    }

    private fun update() {
        main = place(main, bounds) { MainView(service, phrases.draw(), onTouchOutside) }
        lid = place(lid, storiesBounds) { CoverView(service, onTouchOutside) }
    }

    /** Puts [view] at [bounds], creates it if it is missing or removes it if there is nothing to cover. */
    private fun <T : CoverView> place(view: T?, bounds: Bounds?, create: () -> T): T? {
        if (bounds == null || bounds.height == 0 || isSuspended) {
            view?.let(service::removeOverlay)
            return null
        }
        val shown = view ?: create()
        shown.inFront = inFront
        val touches = if (inFront.any(bounds::intersects)) Touches.THROUGH else Touches.TAKEN
        if (view == null) service.addOverlay(shown, touches, bounds) else service.moveOverlay(shown, touches, bounds)
        return shown
    }

    private companion object {
        /** In widths of the screen. */
        const val MAX_STORIES_HEIGHT = 0.45f
    }
}

@SuppressLint("ViewConstructor")
private open class CoverView(context: Context, private val onTouchOutside: () -> Unit) : FrameLayout(context) {
    private val origin = IntArray(2)

    var inFront = emptyList<Bounds>()
        set(value) {
            if (value != field) invalidate()
            field = value
        }

    init {
        setBackgroundColor(context.getColor(R.color.window_background))
    }

    protected open fun onTouch() = Unit

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_OUTSIDE -> onTouchOutside()
            MotionEvent.ACTION_DOWN -> onTouch()
        }
        return true
    }

    override fun draw(canvas: Canvas) {
        getLocationOnScreen(origin)
        canvas.save()
        inFront.forEach {
            canvas.clipOutRect(it.left - origin[0], it.top - origin[1], it.right - origin[0], it.bottom - origin[1])
        }
        super.draw(canvas)
        canvas.restore()
    }
}

@SuppressLint("ViewConstructor")
private class MainView(context: Context, phrase: String, onTouchOutside: () -> Unit) : CoverView(context, onTouchOutside) {
    private val brain: View
    private val caption: View

    init {
        LayoutInflater.from(context).inflate(R.layout.home_cover, this)
        findViewById<TextView>(R.id.phrase).text = phrase
        caption = findViewById(R.id.caption)
        brain = findViewById(R.id.brain)
        brain.scaleX = 0.6f
        brain.scaleY = 0.6f
        brain.animate().scaleX(1f).scaleY(1f).setDuration(350).setInterpolator(OvershootInterpolator())
    }

    /** In split screen, there may only be room for the phrase. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val height = MeasureSpec.getSize(heightMeasureSpec) / resources.displayMetrics.density
        brain.visibility = if (height >= MIN_HEIGHT_FOR_BRAIN_DP) VISIBLE else GONE
        caption.visibility = if (height >= MIN_HEIGHT_FOR_CAPTION_DP) VISIBLE else GONE
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    /** Says no to the user who tries to scroll. */
    override fun onTouch() {
        brain.animate().cancel()
        brain.scaleX = 1f
        brain.scaleY = 1f
        brain.rotation = 0f
        brain.animate().rotation(9f).setDuration(450).setInterpolator(CycleInterpolator(2f)).withEndAction { brain.rotation = 0f }
    }

    private companion object {
        const val MIN_HEIGHT_FOR_BRAIN_DP = 300
        const val MIN_HEIGHT_FOR_CAPTION_DP = 160
    }
}
