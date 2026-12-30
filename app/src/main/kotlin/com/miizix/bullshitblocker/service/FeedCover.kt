package com.miizix.bullshitblocker.service

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.TypedValue
import android.view.View
import com.miizix.bullshitblocker.R
import com.miizix.bullshitblocker.core.Bounds
import kotlin.math.min

/**
 * Hides the videos of a feed under plain covers, without getting in the way: touches go through, so
 * the feed still scrolls. To be used on the main thread only.
 */
class FeedCover(private val service: AccessibilityService) {
    private var view: CoverView? = null

    /** Covers these areas of the screen, and only these. */
    fun show(areas: List<Bounds>) {
        if (areas.isEmpty()) {
            view?.let(service::removeOverlay)
            view = null
            return
        }
        val view = view ?: CoverView(service).also {
            service.addOverlay(it, letTouchesThrough = true)
            view = it
        }
        view.areas = areas
    }
}

@SuppressLint("ViewConstructor")
private class CoverView(context: Context) : View(context) {
    var areas = emptyList<Bounds>()
        set(value) {
            if (value != field) invalidate()
            field = value
        }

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

    override fun onDraw(canvas: Canvas) {
        getLocationOnScreen(origin)
        canvas.translate(-origin[0].toFloat(), -origin[1].toFloat())
        areas.forEach { canvas.drawCover(it) }
    }

    private fun Canvas.drawCover(area: Bounds) {
        save()
        clipRect(area.left, area.top, area.right, area.bottom)
        drawPaint(coverPaint)
        val size = min(maxBrainSize, area.height * 0.4f).toInt()
        val centerX = area.left + area.width / 2
        val top = area.centerY - size * 2 / 3
        brain.setBounds(centerX - size / 2, top, centerX + size / 2, top + size)
        brain.draw(this)
        drawText(label, centerX.toFloat(), top + size + labelPaint.textSize, labelPaint)
        restore()
    }
}
