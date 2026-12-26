package cn.vectory.plainsip

import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.LinearLayout
import kotlin.math.abs

/** Intercept only deliberate horizontal drags. Children receive CANCEL before a tab switch. */
internal class SwipeTabs(context: Context) : LinearLayout(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val threshold = 56 * resources.displayMetrics.density
    private var x = 0f
    private var y = 0f
    private var tracking = false
    var switch: (Int) -> Unit = {}
    var enabledForTabs = true

    init { orientation = VERTICAL }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (!enabledForTabs) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                x = event.x
                y = event.y
                tracking = true
            }
            MotionEvent.ACTION_POINTER_DOWN -> tracking = false
            MotionEvent.ACTION_MOVE -> if (tracking) {
                val dx = abs(event.x-x)
                val dy = abs(event.y-y)
                if (dy > slop && dy >= dx) tracking = false
                else if (dx > slop && dx > dy * 1.5f) return true
            }
        }
        return false
    }

    override fun performClick() = super.performClick()

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!enabledForTabs) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> tracking = false
            MotionEvent.ACTION_UP -> {
                val dx = event.x-x
                if (tracking && abs(dx) >= threshold && abs(dx) > abs(event.y-y)*1.5f)
                    switch(if (dx < 0) 1 else -1)
                else if (abs(dx) < slop && abs(event.y-y) < slop) performClick()
                tracking = false
            }
        }
        return true
    }
}
