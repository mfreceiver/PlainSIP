package cn.vectory.plainsip

import android.content.Context
import android.view.ViewConfiguration
import android.widget.ScrollView
import kotlin.math.abs
import kotlin.math.roundToInt

internal open class MomentumScrollView(context: Context) : ScrollView(context) {
    private val maxVelocity = ViewConfiguration.get(context).scaledMaximumFlingVelocity

    init {
        isVerticalScrollBarEnabled = false
    }

    override fun fling(velocityY: Int) {
        // Leave friction, touch interruption and edge effects to the platform scroller.
        super.fling(listFlingVelocity(velocityY, resources.displayMetrics.density, maxVelocity))
    }
}

internal fun listFlingVelocity(velocity: Int, density: Float, limit: Int): Int {
    val speed = abs(velocity.toFloat()) / density
    val t = ((speed - 1200f) / 2400f).coerceIn(0f, 1f)
    val smooth = t * t * (3f - 2f * t)
    val magnitude = (abs(velocity.toFloat()) * (1f + .12f * smooth)).roundToInt().coerceAtMost(limit)
    return if (velocity < 0) -magnitude else magnitude
}
