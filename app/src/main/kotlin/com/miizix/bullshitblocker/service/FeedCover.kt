package com.miizix.bullshitblocker.service

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.TypedValue
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import com.miizix.bullshitblocker.R
import com.miizix.bullshitblocker.core.Bounds
import com.miizix.bullshitblocker.core.Cover
import com.miizix.bullshitblocker.core.CoverPlanner
import kotlin.math.floor
import kotlin.math.min

/**
 * Draws what [planner] wants hidden, on every frame of the screen while the feed moves. Touches go
 * through, so the feed still scrolls, but [onTouch] is told when one starts.
 *
 * To be used on the main thread only, except for [lastFrameBefore].
 */
class FeedCover(
    private val service: AccessibilityService,
    private val planner: CoverPlanner,
    private val onTouch: () -> Unit,
) {
    private var view: FeedCoverView? = null

    /** Null while there is nothing to cover. */
    private var inFront: List<Bounds>? = null

    /** While something else of ours is in front, which the covers would end up on top of. */
    var isSuspended = false
        set(value) {
            field = value
            if (value) removeView() else inFront?.let(::show)
        }

    /** Shows the covers, except where something is [inFront] of the feed. */
    fun show(inFront: List<Bounds>) {
        this.inFront = inFront
        if (isSuspended) return
        val view = view ?: FeedCoverView(service, planner, onTouch).also {
            service.addOverlay(it, Touches.THROUGH)
            view = it
        }
        view.inFront = inFront
        update()
    }

    /** [planner] has news. */
    fun update() {
        view?.animate(true)
    }

    fun hide() {
        inFront = null
        removeView()
    }

    private fun removeView() {
        view?.let {
            it.animate(false)
            service.removeOverlay(it)
        }
        view = null
    }

    /**
     * When the last frame before [time] started. Apps only move their views once per frame, so this
     * is how old the position of a view read at [time] really is.
     */
    fun lastFrameBefore(time: Long): Long {
        val view = view ?: return time
        val sinceFrame = time - view.frameTime
        if (sinceFrame !in 0..MAX_FRAME_AGE) return time
        return time - floor(sinceFrame % view.frameDuration).toLong()
    }

    private companion object {
        const val MAX_FRAME_AGE = 200_000_000L
    }
}

@SuppressLint("ViewConstructor")
private class FeedCoverView(
    context: Context,
    private val planner: CoverPlanner,
    private val onTouch: () -> Unit,
) : View(context), Choreographer.FrameCallback {

    var inFront = emptyList<Bounds>()
        set(value) {
            if (value != field) invalidate()
            field = value
        }

    @Volatile var frameTime = 0L
        private set

    val frameDuration: Double get() = 1e9 / (display?.refreshRate ?: 60f)

    private var covers = emptyList<Cover>()
    private var isAnimating = false

    private val maxBrainSize = 72 * resources.displayMetrics.density
    private val coverPaint = Paint().apply { color = context.getColor(R.color.feed_cover) }
    private val label = context.getString(R.string.feed_cover_label)
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.on_feed_cover)
        textAlign = Paint.Align.CENTER
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14f, resources.displayMetrics)
    }
    private val brain = context.getDrawable(R.drawable.brain_monochrome)!!.mutate().apply {
        setTint(context.getColor(R.color.on_feed_cover))
    }
    private val origin = IntArray(2)

    fun animate(animate: Boolean) {
        val choreographer = Choreographer.getInstance()
        if (animate && !isAnimating) choreographer.postFrameCallback(this)
        if (!animate) choreographer.removeFrameCallback(this)
        isAnimating = animate
    }

    override fun doFrame(frameTimeNanos: Long) {
        isAnimating = false
        frameTime = frameTimeNanos
        val previous = covers
        covers = planner.coversAt(frameTimeNanos)
        if (covers != previous) invalidate()
        if (covers != previous || !planner.isStill(frameTimeNanos)) animate(true)
    }

    @SuppressLint("ClickableViewAccessibility") // Not clickable: these touches are for the app underneath.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) onTouch()
        return false
    }

    override fun onDraw(canvas: Canvas) {
        getLocationOnScreen(origin)
        canvas.translate(-origin[0].toFloat(), -origin[1].toFloat())
        inFront.forEach { canvas.clipOutRect(it.left, it.top, it.right, it.bottom) }
        covers.forEach { canvas.drawCover(it) }
    }

    private fun Canvas.drawCover(cover: Cover) {
        val area = cover.bounds
        save()
        clipRect(area.left, area.top, area.right, area.bottom)
        drawPaint(coverPaint)
        if (cover.isVideo) {
            val size = min(maxBrainSize, area.height * 0.4f).toInt()
            val centerX = area.left + area.width / 2
            val top = area.centerY - size * 2 / 3
            brain.setBounds(centerX - size / 2, top, centerX + size / 2, top + size)
            brain.draw(this)
            drawText(label, centerX.toFloat(), top + size + labelPaint.textSize, labelPaint)
        }
        restore()
    }
}
