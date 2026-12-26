package cn.vectory.plainsip

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.provider.Settings as AndroidSettings
import android.view.*
import android.widget.*

/** Visible only while the call screen is in the background. */
internal class CallOverlay(private val context: Context) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private var bubble: LinearLayout? = null
    private var timer: Chronometer? = null
    private var dot: View? = null
    private var recording = false
    private var since = 0L
    private var status = context.getString(R.string.calling)
    private fun dp(n: Int) = (context.resources.displayMetrics.density*n).toInt()

    private var renderedId: String? = null
    private var incoming = false

    fun render(call: CallUi?, uiVisible: Boolean) {
        if (call == null || uiVisible || call.phase == CallPhase.ENDING || !AndroidSettings.canDrawOverlays(context)) {
            hide()
            return
        }
        val ringing = call.phase == CallPhase.RINGING
        if (bubble != null && (renderedId != call.id || incoming != ringing)) hide()
        status = call.status
        since = call.connectedAt
        recording = call.recording
        if (bubble == null) show(call, ringing)
        dot?.visibility = if (recording) View.VISIBLE else View.GONE
        timer?.apply {
            if (since == 0L) { stop(); text = status }
            else { base = since; start() }
        }
    }

    private fun show(call: CallUi, ringing: Boolean) {
        renderedId = call.id
        incoming = ringing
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
            background = LiquidGlass.ripple(context, GlassRole.CALL_CONTROL, 24f, (context.getColor(R.color.overlay_bg) and 0x00ffffff) or 0xcc000000.toInt())
            if (ringing) {
                addView(TextView(context).apply {
                    text = call.entry.title.ifBlank { context.getString(R.string.unknown_caller) }
                    setTextColor(Color.WHITE); textSize = 15f; maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(dp(120), -2).apply { marginEnd = dp(8) })
                fun button(icon: Int, color: Int, label: Int, click: () -> Unit): ImageView = ImageView(context).apply {
                    setImageResource(icon); setColorFilter(Color.WHITE); contentDescription = context.getString(label)
                    background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(context.getColor(color)) }
                    setPadding(dp(8),dp(8),dp(8),dp(8)); setOnClickListener { click() }
                }
                addView(button(R.drawable.ic_hangup,R.color.call_red,R.string.decline) { SipRuntime.decline(call.id) },
                    LinearLayout.LayoutParams(dp(36),dp(36)).apply { marginEnd = dp(8) })
                addView(button(R.drawable.ic_call,R.color.accent,R.string.answer) {
                    context.startActivity(CallIntents.activity(context, CallIntents.ANSWER, call.id))
                }, dp(36),dp(36))
            } else {
                addView(ImageView(context).apply { setImageResource(R.drawable.ic_call); setColorFilter(Color.WHITE) },dp(20),dp(20))
                timer = Chronometer(context).apply {
                    setTextColor(Color.WHITE); textSize = 16f; setPadding(dp(9),0,0,0)
                }
                addView(timer)
                dot = View(context).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL; setColor(context.getColor(R.color.call_red))
                        setStroke(dp(1).coerceAtLeast(1),Color.WHITE)
                    }
                    visibility = if (recording) View.VISIBLE else View.GONE
                }
                addView(dot, LinearLayout.LayoutParams(dp(7),dp(7)).apply { marginStart = dp(8) })
            }
            contentDescription = context.getString(R.string.return_call)
            setOnClickListener { context.startActivity(CallIntents.activity(context, CallIntents.OPEN, call.id)) }
        }
        bubble = view
        runCatching { windows.addView(view,p) }.onFailure { hide() }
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
        renderedId = null
    }
}
