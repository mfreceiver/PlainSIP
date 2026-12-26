package cn.vectory.plainsip

import android.content.Context
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.widget.LinearLayout
import kotlin.math.abs

/** Intercept only deliberate horizontal drags. Children receive CANCEL before a tab switch. */
internal class SwipeTabs(context: Context) : LinearLayout(context) {
    private val configuration = ViewConfiguration.get(context)
    private val slop = configuration.scaledTouchSlop
    private val threshold = 56 * resources.displayMetrics.density
    private val minFling = configuration.scaledMinimumFlingVelocity
    private var x = 0f
    private var y = 0f
    private var tracking = false
    private var velocity: VelocityTracker? = null
    var progress: (Float) -> Unit = {}
    var settled: () -> Unit = {}
    private var dragging = false
    var switch: (Int) -> Unit = {}
    var canSwipe: (Int) -> Boolean = { true }
    var enabledForTabs = true

    init { orientation = VERTICAL }

    private fun reset(notifySettled: Boolean = true) {
        if (dragging) { dragging = false; if (notifySettled) settled() }
        tracking = false
        velocity?.recycle()
        velocity = null
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        return try { super.dispatchTouchEvent(event) } finally {
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) reset()
        }
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (!enabledForTabs) { reset(); return false }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                reset()
                x = event.x
                y = event.y
                tracking = true
                velocity = VelocityTracker.obtain().also { it.addMovement(event) }
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> reset()
            MotionEvent.ACTION_MOVE -> if (tracking) {
                velocity?.addMovement(event)
                val dx = event.x - x
                val dy = abs(event.y - y)
                if (dy > slop && dy >= abs(dx)) reset()
                else if (abs(dx) > slop && abs(dx) > dy * 1.5f) {
                    if (canSwipe(if (dx < 0) 1 else -1)) {
                        dragging = true
                        progress((-dx / width.coerceAtLeast(1)).coerceIn(-1f, 1f))
                        return true
                    }
                    reset()
                }
            }
        }
        return false
    }

    override fun performClick() = super.performClick()

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!enabledForTabs) { reset(); return false }
        when (event.actionMasked) {
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> reset()
            MotionEvent.ACTION_UP -> {
                velocity?.addMovement(event)
                velocity?.computeCurrentVelocity(1000)
                val dx = event.x - x
                val dy = abs(event.y - y)
                val vx = velocity?.xVelocity ?: 0f
                val vy = velocity?.yVelocity ?: 0f
                val flick = abs(dx) > slop && abs(vx) >= minFling && abs(vx) > abs(vy) * 1.5f && dx * vx > 0
                val delta = if (dx < 0) 1 else -1
                if (tracking && abs(dx) > dy * 1.5f && (abs(dx) >= threshold || flick) && canSwipe(delta)) {
                    switch(delta)
                    reset(notifySettled = false)
                } else {
                    if (tracking && abs(dx) < slop && dy < slop) performClick()
                    reset(notifySettled = true)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                velocity?.addMovement(event)
                if (dragging) {
                    val offset = (x - event.x) / width.coerceAtLeast(1)
                    progress(if (canSwipe(if (offset > 0) 1 else -1)) offset.coerceIn(-1f, 1f) else 0f)
                }
            }
        }
        return true
    }

    override fun onDetachedFromWindow() {
        reset()
        super.onDetachedFromWindow()
    }
}
