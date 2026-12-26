package cn.vectory.plainsip

import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.OverScroller
import android.widget.ScrollView
import kotlin.math.abs

/** ScrollView with lower friction and progressive fling acceleration for brisk list gestures. */
internal open class MomentumScrollView(context: Context) : ScrollView(context) {
    private val config = ViewConfiguration.get(context)
    private val density = resources.displayMetrics.density
    private val maxVelocity = config.scaledMaximumFlingVelocity
    private val scroller = OverScroller(context).apply {
        setFriction(ViewConfiguration.getScrollFriction() * 0.62f)
    }

    init {
        isVerticalScrollBarEnabled = false
    }

    private fun maxScrollY(): Int {
        if (childCount == 0) return 0
        val child = getChildAt(0)
        return (child.height - (height - paddingTop - paddingBottom)).coerceAtLeast(0)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN && !scroller.isFinished) {
            scroller.abortAnimation()
        }
        return super.dispatchTouchEvent(event)
    }

    override fun fling(velocityY: Int) {
        if (childCount == 0) return
        val maxY = maxScrollY()
        if (maxY <= 0) return
        val absDpPerSec = abs(velocityY) / density
        val boosted = if (absDpPerSec < 900f) {
            velocityY
        } else {
            val factor = 1f + ((absDpPerSec - 900f) / 3200f).coerceIn(0f, 0.55f)
            (velocityY * factor).toInt().coerceIn(-maxVelocity, maxVelocity)
        }
        scroller.abortAnimation()
        scroller.fling(scrollX, scrollY, 0, boosted, 0, 0, 0, maxY, 0, 0)
        postInvalidateOnAnimation()
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            val maxY = maxScrollY()
            val targetY = scroller.currY.coerceIn(0, maxY)
            if (targetY != scrollY) scrollTo(scrollX, targetY)
            if (scroller.currY <= 0 || scroller.currY >= maxY) scroller.abortAnimation()
            else postInvalidateOnAnimation()
        } else {
            super.computeScroll()
        }
    }

    override fun onDetachedFromWindow() {
        scroller.abortAnimation()
        super.onDetachedFromWindow()
    }
}
