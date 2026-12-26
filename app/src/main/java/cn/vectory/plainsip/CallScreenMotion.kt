package cn.vectory.plainsip

import android.animation.ValueAnimator
import android.view.View
import android.view.animation.LinearInterpolator

/** Owns animations tied to the lifetime of a single call screen. */
internal class CallScreenMotion {
    private var aura: ValueAnimator? = null
    private var recording: ValueAnimator? = null
    private var notePresent: Boolean? = null
    private var showingClock: Boolean? = null
    private var auraView: View? = null
    private var recordingView: View? = null
    private var noteView: View? = null
    private var statusView: View? = null
    private var clockView: View? = null

    fun ringing(view: View, active: Boolean) {
        if (active && aura != null) return
        aura?.cancel(); aura = null
        auraView = view
        view.alpha = 0f
        view.scaleX = 1f; view.scaleY = 1f
        if (active && Motion.enabled()) aura = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = Motion.BREATH
            interpolator = LinearInterpolator()
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener {
                val f = it.animatedValue as Float
                view.scaleX = 1f + .1f * f; view.scaleY = view.scaleX
                view.alpha = .22f * (1f - f)
            }
            start()
        }
    }

    fun recording(view: View, active: Boolean) {
        if (active && recording != null) return
        recording?.cancel(); recording = null
        recordingView = view
        view.alpha = 1f
        if (active) recording = Motion.pulse(view, .55f, 1f, Motion.RECORD_BREATH)
    }

    fun note(view: View, present: Boolean) {
        noteView = view
        if (notePresent == present) return
        val previous = notePresent
        notePresent = present
        view.animate().cancel()
        if (previous == null || !Motion.enabled()) {
            view.visibility = if (present) View.VISIBLE else View.GONE
            view.alpha = 1f; view.scaleX = 1f; view.scaleY = 1f
        } else if (present) {
            view.visibility = View.VISIBLE; view.alpha = 0f; view.scaleX = .6f; view.scaleY = .6f
            view.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(Motion.STATE).start()
        } else {
            view.animate().alpha(0f).setDuration(Motion.STATE).withEndAction { view.visibility = View.GONE }.start()
        }
    }

    fun clock(status: View, clock: View, connected: Boolean) {
        statusView = status; clockView = clock
        if (showingClock == connected) return
        val previous = showingClock
        showingClock = connected
        status.animate().cancel(); clock.animate().cancel()
        val incoming = if (connected) clock else status
        val outgoing = if (connected) status else clock
        if (previous == null || !Motion.enabled()) {
            incoming.visibility = View.VISIBLE; incoming.alpha = 1f
            outgoing.visibility = View.GONE; outgoing.alpha = 1f
        } else {
            incoming.visibility = View.VISIBLE; incoming.alpha = 0f
            incoming.animate().alpha(1f).setDuration(130).start()
            outgoing.animate().alpha(0f).setDuration(130).withEndAction { outgoing.visibility = View.GONE }.start()
        }
    }

    fun cancelAll() {
        aura?.cancel(); recording?.cancel(); aura = null; recording = null
        auraView?.apply { alpha = 0f; scaleX = 1f; scaleY = 1f }
        recordingView?.alpha = 1f
        noteView?.animate()?.cancel(); statusView?.animate()?.cancel(); clockView?.animate()?.cancel()
        auraView = null; recordingView = null; noteView = null; statusView = null; clockView = null
        notePresent = null; showingClock = null
    }
}
