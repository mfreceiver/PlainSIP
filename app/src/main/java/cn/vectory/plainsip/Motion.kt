package cn.vectory.plainsip

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.Interpolator
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import java.util.WeakHashMap
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

internal object Motion {
    const val PRESS = 65L
    const val RELEASE = 125L
    const val MICRO = 100L
    const val STATE = 150L
    const val PAGE = 190L
    const val ENTER = 210L
    const val EXIT = 150L
    const val SHEET = 280L
    const val SNAP = 240L
    const val BREATH = 2400L
    const val RECORD_BREATH = 1800L

    val standard: Interpolator = PathInterpolator(.20f, 0f, 0f, 1f)
    val easeOut: Interpolator = PathInterpolator(0f, 0f, .20f, 1f)
    val easeIn: Interpolator = PathInterpolator(.40f, 0f, 1f, 1f)
    val emphasized: Interpolator = PathInterpolator(.16f, 1f, .30f, 1f)
    private val pressAnimators = WeakHashMap<View, ValueAnimator>()
    private val starAnimators = WeakHashMap<View, ValueAnimator>()

    fun enabled() = ValueAnimator.areAnimatorsEnabled()
    fun scale() = ValueAnimator.getDurationScale()
    fun dp(view: View, value: Float) = value * view.resources.displayMetrics.density

    fun dampedSpring(zeta: Float, omega: Float, durationMs: Long, from: Float = 0f, to: Float = 1f,
                     onUpdate: (Float) -> Unit, onEnd: (() -> Unit)? = null): ValueAnimator? {
        if (!enabled()) { onUpdate(to); onEnd?.invoke(); return null }
        val damping = zeta.coerceAtLeast(0f)
        return value(durationMs, 0f, 1f, LinearInterpolator(), { fraction ->
            val t = fraction * durationMs / 1000f
            val progress = if (damping < 1f) {
                val root = sqrt(1f - damping * damping)
                val wd = omega * root
                1f - exp(-damping * omega * t) * (cos(wd * t) + damping / root * sin(wd * t))
            } else {
                // Critically damped limit avoids a discontinuity at zeta = 1.
                1f - exp(-omega * t) * (1f + omega * t)
            }
            onUpdate(from + (to - from) * progress)
        }, { onUpdate(to); onEnd?.invoke() })
    }

    fun value(durationMs: Long, from: Float, to: Float, interpolator: Interpolator = standard,
              onUpdate: (Float) -> Unit, onEnd: (() -> Unit)? = null): ValueAnimator? {
        if (!enabled()) { onUpdate(to); onEnd?.invoke(); return null }
        return ValueAnimator.ofFloat(from, to).apply {
            duration = durationMs
            this.interpolator = interpolator
            addUpdateListener { onUpdate(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) { cancelled = true }
                override fun onAnimationEnd(animation: Animator) { if (!cancelled) onEnd?.invoke() }
            })
            start()
        }
    }

    fun attachPressScale(view: View, pressedScale: Float = .94f, haptic: Int? = null) {
        view.setOnTouchListener { v, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                pressAnimators.remove(v)?.cancel()
                if (!enabled()) {
                    v.scaleX = 1f; v.scaleY = 1f
                } else if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    haptic?.let { v.performHapticFeedback(it) }
                    value(PRESS, v.scaleX, pressedScale, easeOut, { v.scaleX = it; v.scaleY = it }, { pressAnimators.remove(v) })?.let { pressAnimators[v] = it }
                } else {
                    dampedSpring(.80f, 48f, RELEASE, v.scaleX, 1f, { v.scaleX = it; v.scaleY = it }, { pressAnimators.remove(v) })?.let { pressAnimators[v] = it }
                }
            }
            false
        }
    }

    fun pulse(view: View, minAlpha: Float = .55f, maxAlpha: Float = 1f, periodMs: Long = RECORD_BREATH): ValueAnimator? {
        if (!enabled()) { view.alpha = maxAlpha; return null }
        return ValueAnimator.ofFloat(minAlpha, maxAlpha).apply {
            duration = (periodMs / 2).coerceAtLeast(1L)
            interpolator = AccelerateDecelerateInterpolator()
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            addUpdateListener { view.alpha = it.animatedValue as Float }
            start()
        }
    }

    fun bounceStar(view: View, starred: Boolean) {
        starAnimators.remove(view)?.cancel()
        if (!enabled()) { view.scaleX = 1f; view.scaleY = 1f; return }
        val animator = if (starred) ValueAnimator.ofFloat(1f, .88f, 1.14f, 1f) else ValueAnimator.ofFloat(1f, .90f, 1f)
        animator.duration = if (starred) SNAP else STATE
        animator.interpolator = standard
        animator.addUpdateListener { val s = it.animatedValue as Float; view.scaleX = s; view.scaleY = s }
        animator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (starAnimators[view] === animation) starAnimators.remove(view)
            }
        })
        starAnimators[view] = animator
        animator.start()
    }

    fun cancelAll(vararg animators: Animator?) { animators.forEach { it?.cancel() } }
}
