package cn.vectory.plainsip

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.provider.Settings as AndroidSettings
import android.view.*
import android.widget.*

/** Visible only while the call screen is in the background. No number or contact name. */
class CallOverlay(private val context: Context) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private var bubble: LinearLayout? = null
    private var timer: Chronometer? = null
    private var dot: View? = null
    private var recording = false
    private var since = 0L
    private var status = context.getString(R.string.calling)
    private fun dp(n: Int) = (context.resources.displayMetrics.density*n).toInt()

    fun update(message: String, connectedAt: Long, recording: Boolean = false) {
        status = message
        since = connectedAt
        this.recording = recording
        dot?.visibility = if (recording) View.VISIBLE else View.GONE
        timer?.apply {
            if (since == 0L) { stop(); text = status }
            else { base = since; start() }
        }
    }

    fun show() {
        if (!AndroidSettings.canDrawOverlays(context) || bubble != null) return
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(88)
        }
        val view = object : LinearLayout(context) {
            val slop = ViewConfiguration.get(context).scaledTouchSlop
            var originX = 0; var originY = 0; var startX = 0f; var startY = 0f
            var dragging = false
            override fun onTouchEvent(event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        originX = p.x; originY = p.y
                        startX = event.rawX; startY = event.rawY
                        dragging = false
                        isPressed = true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX-startX).toInt()
                        val dy = (event.rawY-startY).toInt()
                        if (kotlin.math.abs(dx)+kotlin.math.abs(dy) > slop) dragging = true
                        if (dragging) {
                            isPressed = false
                            val metrics = windows.currentWindowMetrics
                            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                            val bounds = metrics.bounds
                            val left = insets.left
                            val top = insets.top
                            val right = (bounds.width()-insets.right-width).coerceAtLeast(left)
                            val bottom = (bounds.height()-insets.bottom-height).coerceAtLeast(top)
                            p.x = (originX+dx).coerceIn(left,right)
                            p.y = (originY+dy).coerceIn(top,bottom)
                            runCatching { windows.updateViewLayout(this,p) }.onFailure { hide() }
                        }
                    }
                    MotionEvent.ACTION_UP -> {
                        isPressed = false
                        if (!dragging) performClick()
                    }
                    MotionEvent.ACTION_CANCEL -> isPressed = false
                }
                return true
            }
            override fun performClick() = super.performClick()
        }.apply {
            gravity = Gravity.CENTER
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(15),0,dp(16),0)
            minimumHeight = dp(48)
            elevation = dp(5).toFloat()
            background = RippleDrawable(ColorStateList.valueOf(0x33ffffff),
                GradientDrawable().apply {
                    cornerRadius = dp(28).toFloat()
                    setColor(context.getColor(R.color.overlay_bg))
                }, null)
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_call) },dp(20),dp(20))
            timer = Chronometer(context).apply {
                setTextColor(Color.WHITE)
                textSize = 16f
                setPadding(dp(9),0,0,0)
            }
            addView(timer)
            dot = View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(context.getColor(R.color.call_red))
                    setStroke(dp(1).coerceAtLeast(1),Color.WHITE)
                }
                visibility = if (recording) View.VISIBLE else View.GONE
            }
            addView(dot, LinearLayout.LayoutParams(dp(7),dp(7)).apply { marginStart = dp(8) })
            contentDescription = context.getString(R.string.return_call)
            setOnClickListener {
                context.startActivity(Intent(context,MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            }
        }
        bubble = view
        runCatching { windows.addView(view,p); update(status,since,recording) }.onFailure { hide() }
    }

    fun hide() {
        timer?.stop()
        timer = null
        dot = null
        bubble?.let { view ->
            try {
                windows.removeViewImmediate(view)
            } catch (_: IllegalArgumentException) {
                // Already detached.
            }
        }
        bubble = null
    }
}
