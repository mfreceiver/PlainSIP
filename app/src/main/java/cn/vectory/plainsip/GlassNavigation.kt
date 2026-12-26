package cn.vectory.plainsip

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import kotlin.math.abs

/** Floating navigation; the caller binds this view to the scene's backdrop. */
internal class GlassNavigation(context: Context, private val onSelect: (Int) -> Unit) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private fun dp(value: Int) = (value * density + .5f).toInt()
    private val indicator = View(context)
    private val buttons = mutableListOf<ImageButton>()
    private var selected = 1
    private var position = 1f
    private var animator: ValueAnimator? = null

    init {
        background = LiquidGlass.background(context, GlassRole.FLOATING, 30f)
        clipToOutline = true
        indicator.background = GradientDrawable().apply {
            cornerRadius = dp(24).toFloat()
            setColor(0x55ffffff)
            setStroke(dp(1), 0x66ffffff)
        }
        addView(indicator, LayoutParams(1, dp(46), Gravity.START or Gravity.CENTER_VERTICAL))
        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val icons = intArrayOf(R.drawable.ic_contacts, R.drawable.ic_call, R.drawable.ic_settings)
        val labels = intArrayOf(R.string.contacts, R.string.calls, R.string.settings)
        icons.indices.forEach { index ->
            val button = ImageButton(context).apply {
                setImageResource(icons[index])
                contentDescription = context.getString(labels[index])
                tooltipText = contentDescription
                background = tabRipple()
                scaleType = android.widget.ImageView.ScaleType.CENTER
                setOnClickListener { onSelect(index) }
            }
            buttons.add(button)
            row.addView(button, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        }
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        updateColors()
    }

    private fun tabRipple(): RippleDrawable {
        val dark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val rippleColor = if (dark) 0x33ffffff else 0x22006874
        val mask = GradientDrawable().apply {
            cornerRadius = dp(24).toFloat()
            setColor(Color.WHITE)
        }
        return RippleDrawable(ColorStateList.valueOf(rippleColor), null, mask)
    }

    private fun updateColors() {
        buttons.forEachIndexed { index, button ->
            button.isSelected = index == selected
            val weight = (1f - abs(position - index)).coerceIn(0f, 1f)
            button.setColorFilter(LiquidGlass.colorBlend(context.getColor(R.color.secondary), context.getColor(R.color.accent), weight))
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val cell = w / 3f
        indicator.layoutParams = (indicator.layoutParams as LayoutParams).apply { width = (cell - dp(12)).toInt().coerceAtLeast(1) }
        updatePosition()
    }

    private fun updatePosition() {
        indicator.translationX = width / 3f * position + dp(6)
        updateColors()
    }

    fun select(index: Int, animate: Boolean) {
        selected = index.coerceIn(0, 2)
        updateColors()
        animator?.cancel()
        if (!animate || !ValueAnimator.areAnimatorsEnabled()) {
            position = selected.toFloat()
            updatePosition()
        } else {
            animator = ValueAnimator.ofFloat(position, selected.toFloat()).apply {
                duration = Motion.PAGE
                interpolator = Motion.standard
                addUpdateListener { position = it.animatedValue as Float; updatePosition() }
                start()
            }
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    fun setPagePosition(position: Float) {
        animator?.cancel()
        this.position = position.coerceIn(0f, 2f)
        updatePosition()
    }
}
