package cn.vectory.plainsip

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.view.View
import android.view.animation.DecelerateInterpolator

/** Independent animation channels prevent digit updates from interrupting the sheet. */
internal class DialpadMotion {
    private var sheet: Animator? = null
    private var sheetAlpha: Animator? = null
    private var digit: Animator? = null
    private var layers: Animator? = null
    private var registration: Animator? = null

    fun cancelSheet() { sheet?.cancel(); sheet = null; sheetAlpha?.cancel(); sheetAlpha = null }
    fun sheet(from: Float, to: Float, fromAlpha: Float, expanding: Boolean, duration: Long,
        update: (Float) -> Unit, alpha: (Float) -> Unit, end: () -> Unit) {
        cancelSheet()
        sheetAlpha = Motion.value(if (expanding) 140L else duration, fromAlpha, if (expanding) 1f else 0f,
            if (expanding) Motion.easeOut else Motion.easeIn, alpha)
        sheet = if (expanding) Motion.dampedSpring(.82f, 24f, duration, from, to, update, end)
            else Motion.value(duration, from, to, Motion.easeIn, update, end)
    }
    fun digit(view: View, lift: Float) {
        digit?.cancel()
        view.animate().cancel()
        view.alpha = .75f
        view.translationY = lift
        digit = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 90
            interpolator = DecelerateInterpolator()
            addUpdateListener { val t = it.animatedFraction; view.alpha = .75f + .25f * t; view.translationY = lift * (1f - t) }
            start()
        }
    }
    fun resetDigit(view: View) { digit?.cancel(); digit = null; view.alpha = 1f; view.translationY = 0f }
    fun layers(old: View, new: View, end: () -> Unit) {
        layers?.cancel()
        var cancelled = false
        layers = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 150
            addUpdateListener { val t = it.animatedFraction; old.alpha = 1f - t; new.alpha = t }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationCancel(animation: Animator) { cancelled = true }
                override fun onAnimationEnd(animation: Animator) { if (!cancelled) end() }
            })
            start()
        }
    }
    fun cancelLayers() { layers?.cancel(); layers = null }
    fun cancelRegistration(view: View) {
        registration?.cancel(); registration = null
        view.alpha = 1f; view.scaleX = 1f; view.scaleY = 1f
    }
    fun registration(view: View, state: Registration) {
        cancelRegistration(view)
        if (!Motion.enabled()) return
        when (state) {
            Registration.WAITING -> registration = ValueAnimator.ofFloat(.45f, 1f).apply {
                duration = 800; repeatMode = ValueAnimator.REVERSE; repeatCount = ValueAnimator.INFINITE
                addUpdateListener { view.alpha = it.animatedValue as Float }; start()
            }
            Registration.READY -> registration = ValueAnimator.ofFloat(1f, 1.15f, 1f).apply {
                duration = 150; addUpdateListener { view.scaleX = it.animatedValue as Float; view.scaleY = view.scaleX }; start()
            }
            else -> Unit
        }
    }
    fun cancelAll() { cancelSheet(); digit?.cancel(); digit = null; cancelLayers(); registration?.cancel(); registration = null }
}
