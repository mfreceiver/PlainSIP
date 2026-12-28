package cn.vectory.plainsip

import androidx.core.view.isVisible
import android.animation.Animator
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
    private var params: WindowManager.LayoutParams? = null
    private var snap: Animator? = null
    private var dotAnimator: Animator? = null
    private var updatePosted = false
    private val updateWindow = Runnable {
        updatePosted = false
        val view = bubble
        val p = params
        if (view != null && p != null) runCatching { windows.updateViewLayout(view, p) }.onFailure { hide() }
    }
    private fun scheduleUpdate() {
        if (!updatePosted) {
            updatePosted = true
            bubble?.postOnAnimation(updateWindow)
        }
    }
    private fun clamp(view: View, p: WindowManager.LayoutParams, rightEdge: Boolean? = null) {
        val metrics = windows.currentWindowMetrics
        val insets = metrics.windowInsets.getInsets(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        val usableW = (metrics.bounds.width() - insets.left - insets.right).coerceAtLeast(view.width)
        val usableH = (metrics.bounds.height() - insets.top - insets.bottom).coerceAtLeast(view.height)
        val left = dp(12).coerceAtMost((usableW - view.width).coerceAtLeast(0))
        val right = (usableW - view.width - dp(12)).coerceAtLeast(left)
        val top = 0
        val bottom = (usableH - view.height).coerceAtLeast(0)
        p.x = when (rightEdge) { true -> right; false -> left; null -> p.x.coerceIn(left, right) }
        p.y = p.y.coerceIn(top, bottom)
    }
    private fun snapToEdge(view: View, p: WindowManager.LayoutParams) {
        val metrics = windows.currentWindowMetrics
        val insets = metrics.windowInsets.getInsets(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        val usableW = (metrics.bounds.width() - insets.left - insets.right).coerceAtLeast(view.width)
        val rightEdge = p.x + view.width / 2 > usableW / 2
        val from = p.x
        clamp(view, p, rightEdge)
        val target = p.x
        p.x = from
        snap?.cancel()
        snap = Motion.dampedSpring(0.88f, 30f, Motion.SNAP, from.toFloat(), target.toFloat(), { value ->
            p.x = value.toInt()
            scheduleUpdate()
        }, { snap = null })
    }

    fun render(call: CallUi?, uiVisible: Boolean) {
        if (call == null || uiVisible || call.phase == CallPhase.ENDING || !AndroidSettings.canDrawOverlays(context)) {
            hide()
            return
        }
        val ringing = call.phase == CallPhase.RINGING
        if (bubble != null && renderedId != call.id) hide()
        status = call.status
        since = call.connectedAt
        recording = call.recording
        if (bubble == null) show(call, ringing)
        else if (incoming != ringing) swapContent(call, ringing)
        dot?.let {
            val visible = recording
            if (it.isVisible != visible) {
                dotAnimator?.cancel(); dotAnimator = null
                it.alpha = 1f
                it.visibility = if (visible) View.VISIBLE else View.GONE
                if (visible) dotAnimator = Motion.pulse(it, 0.55f, 1f, Motion.RECORD_BREATH)
            }
        }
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
            override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) { snap?.cancel(); snap = null }
                return super.dispatchTouchEvent(event)
            }
            override fun onTouchEvent(event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        snap?.cancel(); snap = null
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
                            val insets = metrics.windowInsets.getInsets(
                                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                            val usableW = (metrics.bounds.width() - insets.left - insets.right).coerceAtLeast(width)
                            val usableH = (metrics.bounds.height() - insets.top - insets.bottom).coerceAtLeast(height)
                            val right = (usableW - width).coerceAtLeast(0)
                            val bottom = (usableH - height).coerceAtLeast(0)
                            p.x = (originX+dx).coerceIn(0, right)
                            p.y = (originY+dy).coerceIn(0, bottom)
                            scheduleUpdate()
                        }
                    }
                    MotionEvent.ACTION_UP -> {
                        isPressed = false
                        if (!dragging) performClick() else snapToEdge(this, p)
                    }
                    MotionEvent.ACTION_CANCEL -> { isPressed = false; if (dragging) snapToEdge(this, p) }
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
            contentDescription = context.getString(R.string.return_call)
            setOnClickListener { context.startActivity(CallIntents.activity(context, CallIntents.OPEN, call.id)) }
        }
        bubble = view
        params = p
        populate(view, call, ringing)
        runCatching { windows.addView(view,p) }.onFailure { hide() }
        if (!ringing && bubble != null && Motion.enabled()) {
            view.scaleX = .94f; view.scaleY = .94f; view.alpha = 0f
            view.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(180).start()
        }
    }

    private fun populate(view: LinearLayout, call: CallUi, ringing: Boolean) {
        view.apply {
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
        }
        dot?.takeIf { it.isVisible }?.let { dotAnimator = Motion.pulse(it, 0.55f, 1f, Motion.RECORD_BREATH) }
    }

    private fun swapContent(call: CallUi, ringing: Boolean) {
        val view = bubble ?: return
        val p = params ?: return
        snap?.cancel(); snap = null
        view.animate().cancel()
        view.scaleX = 1f; view.scaleY = 1f
        val metrics = windows.currentWindowMetrics
        val insets = metrics.windowInsets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        val usableW = (metrics.bounds.width() - insets.left - insets.right).coerceAtLeast(view.width)
        val rightEdge = p.x + view.width / 2 > usableW / 2
        incoming = ringing
        fun replace() {
            timer?.stop(); timer = null
            dotAnimator?.cancel(); dotAnimator = null; dot = null
            view.removeAllViews()
            populate(view, call, ringing)
            timer?.apply { if (since == 0L) { stop(); text = status } else { base = since; start() } }
            val listener = object : View.OnLayoutChangeListener {
                override fun onLayoutChange(v: View, left: Int, top: Int, right: Int, bottom: Int,
                                            oldLeft: Int, oldTop: Int, oldRight: Int, oldBottom: Int) {
                    v.removeOnLayoutChangeListener(this)
                    if (bubble === view) { clamp(view, p, rightEdge); scheduleUpdate() }
                }
            }
            view.addOnLayoutChangeListener(listener)
            view.requestLayout()
            // Incoming controls must be usable and visible immediately.
            view.alpha = if (ringing || !Motion.enabled()) 1f else 0f
            if (!ringing && Motion.enabled()) view.animate().alpha(1f).setDuration(150).start()
        }
        if (ringing || !Motion.enabled()) replace()
        else view.animate().alpha(0f).setDuration(90).withEndAction { if (bubble === view && incoming == ringing) replace() }.start()
    }

    fun hide() {
        snap?.cancel(); snap = null
        bubble?.let { it.animate().cancel(); it.removeCallbacks(updateWindow) }
        updatePosted = false
        dotAnimator?.cancel(); dotAnimator = null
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
        params = null
        renderedId = null
    }
}
