package cn.vectory.plainsip

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.provider.Settings as AndroidSettings
import android.view.*
import android.widget.*

/** Visible only while the call screen is in the background. No number or contact name. */
class CallOverlay(private val context: Context) {
    private val prefs = context.getSharedPreferences("phone",Context.MODE_PRIVATE)
    var enabled: Boolean
        get() = prefs.getBoolean("overlay",false)
        set(value) { prefs.edit().putBoolean("overlay",value).apply() }
    val allowed get() = AndroidSettings.canDrawOverlays(context)
    private val windows = context.getSystemService(WindowManager::class.java)
    private var bubble: LinearLayout? = null
    private var timer: Chronometer? = null
    private var since = 0L
    private var status = context.getString(R.string.calling)
    private fun dp(n: Int) = (context.resources.displayMetrics.density*n).toInt()

    fun update(message: String, connectedAt: Long) {
        status = message
        since = connectedAt
        timer?.apply {
            if (since == 0L) text = status
            else { base = since; start() }
        }
    }

    fun show() {
        if (!enabled || !allowed || bubble != null) return
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(88)
        }
        val view = LinearLayout(context).apply {
            gravity = Gravity.CENTER
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(15),0,dp(16),0)
            minimumHeight = dp(48)
            elevation = dp(5).toFloat()
            background = GradientDrawable().apply {
                cornerRadius = dp(28).toFloat()
                setColor(0xff00685d.toInt())
            }
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_call) },dp(20),dp(20))
            timer = Chronometer(context).apply {
                setTextColor(Color.WHITE)
                textSize = 16f
                setPadding(dp(9),0,0,0)
            }
            addView(timer)
            contentDescription = context.getString(R.string.return_call)
            setOnClickListener {
                context.startActivity(Intent(context,MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            }
        }
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        var x = 0; var y = 0; var startX = 0f; var startY = 0f
        var dragging = false
        view.setOnTouchListener { v,event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    x = p.x; y = p.y
                    startX = event.rawX; startY = event.rawY
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX-startX).toInt()
                    val dy = (event.rawY-startY).toInt()
                    if (kotlin.math.abs(dx)+kotlin.math.abs(dy) > slop) dragging = true
                    if (dragging) {
                        val screen = context.resources.displayMetrics
                        p.x = (x+dx).coerceIn(0,(screen.widthPixels-v.width).coerceAtLeast(0))
                        p.y = (y+dy).coerceIn(0,(screen.heightPixels-v.height-dp(48)).coerceAtLeast(0))
                        runCatching { windows.updateViewLayout(v,p) }.onFailure { hide() }
                    }
                }
                MotionEvent.ACTION_UP -> if (!dragging) v.performClick()
            }
            true
        }
        bubble = view
        runCatching { windows.addView(view,p); update(status,since) }.onFailure { hide() }
    }

    fun hide() {
        timer?.stop()
        timer = null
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
