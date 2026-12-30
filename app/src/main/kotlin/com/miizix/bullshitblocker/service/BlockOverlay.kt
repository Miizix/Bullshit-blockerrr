package com.miizix.bullshitblocker.service

import android.accessibilityservice.AccessibilityService
import android.animation.Animator
import android.animation.AnimatorSet
import android.animation.Keyframe
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.util.Property
import android.view.LayoutInflater
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.TextView
import com.miizix.bullshitblocker.R
import com.miizix.bullshitblocker.core.Platform
import com.miizix.bullshitblocker.core.ShuffleBag
import com.miizix.bullshitblocker.ui.nameRes

/**
 * Covers the screen while the app underneath leaves its short videos, so that not a single one gets
 * watched. Meanwhile, a brain headbutts the video away.
 *
 * To be used on the main thread only.
 */
class BlockOverlay(private val service: AccessibilityService) {
    private val phrases by lazy { ShuffleBag(service.resources.getStringArray(R.array.phrases).toList()) }
    private var view: View? = null
    private var animation: Animator? = null

    /** Does nothing if the overlay is already there: that is another attempt at the same block. */
    fun show(platform: Platform) {
        if (view != null) return
        val newView = LayoutInflater.from(service).inflate(R.layout.block_overlay, null)
        newView.findViewById<TextView>(R.id.phrase).text = phrases.draw()
        newView.findViewById<TextView>(R.id.caption).setText(platform.nameRes)
        service.addOverlay(newView, letTouchesThrough = false)
        view = newView
        animation = headbutt(newView).apply { start() }
    }

    fun setCount(platform: Platform, count: Int) {
        view?.findViewById<TextView>(R.id.caption)?.text =
            service.getString(R.string.overlay_caption, service.getString(platform.nameRes), count)
    }

    fun fadeOut() {
        val fading = view ?: return
        fading.animate().alpha(0f).setDuration(FADE_OUT_MS).withEndAction {
            if (view === fading) hide()
        }
    }

    fun hide() {
        animation?.cancel()
        animation = null
        view?.let(service::removeOverlay)
        view = null
    }

    /**
     * With system animations turned off, Android jumps to the end: a still brain, no card, and the
     * phrase.
     */
    private fun headbutt(root: View): Animator {
        val density = root.resources.displayMetrics.density
        val offScreen = root.resources.displayMetrics.widthPixels / 2f + 60 * density
        val brain = root.findViewById<View>(R.id.brain)
        val card = root.findViewById<View>(R.id.card)
        val phrase = root.findViewById<View>(R.id.phrase)

        val popIn = ObjectAnimator.ofPropertyValuesHolder(
            brain,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 0.3f, 1f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.3f, 1f),
        ).apply {
            duration = 350
            interpolator = OvershootInterpolator()
        }
        val phraseIn = ObjectAnimator.ofPropertyValuesHolder(
            phrase,
            PropertyValuesHolder.ofFloat(View.ALPHA, 0f, 1f),
            PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, 24 * density, 0f),
        ).apply { duration = 350 }

        // Leans back, headbutts the card, then shakes its head.
        val brainMoves = ObjectAnimator.ofPropertyValuesHolder(
            brain,
            keyframes(View.ROTATION, 0f to 0f, .2f to -16f, HIT to 18f, .42f to 0f, .55f to -9f, .67f to 9f, .79f to -7f, .9f to 5f, 1f to 0f),
            keyframes(View.TRANSLATION_X, 0f to 0f, .2f to -18 * density, HIT to 16 * density, .42f to 0f, 1f to 0f),
        ).apply { duration = BRAIN_MOVES_MS }

        val cardIn = ObjectAnimator.ofFloat(card, View.TRANSLATION_X, offScreen, 112 * density).apply {
            duration = (BRAIN_MOVES_MS * HIT).toLong()
            interpolator = DecelerateInterpolator()
        }
        val cardOut = ObjectAnimator.ofPropertyValuesHolder(
            card,
            PropertyValuesHolder.ofFloat(View.TRANSLATION_X, 112 * density, offScreen),
            PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, 0f, -340 * density),
            PropertyValuesHolder.ofFloat(View.ROTATION, 0f, 540f),
            keyframes(View.ALPHA, 0f to 1f, .8f to 1f, 1f to 0f),
        ).apply {
            duration = 650
            interpolator = AccelerateInterpolator(0.6f)
        }

        // Out of sight until their own animation starts.
        card.translationX = offScreen
        phrase.alpha = 0f

        return AnimatorSet().apply {
            play(popIn).with(phraseIn)
            play(brainMoves).with(cardIn).after(150)
            play(cardOut).after(cardIn)
        }
    }

    private fun keyframes(property: Property<View, Float>, vararg frames: Pair<Float, Float>) =
        PropertyValuesHolder.ofKeyframe(
            property,
            *frames.map { (fraction, value) -> Keyframe.ofFloat(fraction, value) }.toTypedArray(),
        )

    private companion object {
        const val FADE_OUT_MS = 200L
        const val BRAIN_MOVES_MS = 1_600L

        /** When the brain meets the card, as a fraction of [BRAIN_MOVES_MS]. */
        const val HIT = 0.3f
    }
}
