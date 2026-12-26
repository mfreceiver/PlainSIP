package cn.vectory.plainsip

import android.animation.ValueAnimator
import android.app.Activity
import android.app.KeyguardManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

class IncomingActivity : Activity() {
    private var unsubscribe: (() -> Unit)? = null
    private var callId: String? = null
    private var aura: View? = null
    private var auraAnimator: ValueAnimator? = null
    private fun dp(n: Int) = (resources.displayMetrics.density * n + .5f).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        callId = CallIntents.id(intent)
        if (callId == null) { finish(); return }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(40), dp(28), dp(40))
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(25,93,89), Color.rgb(16,61,64), Color.rgb(12,39,46)))
        }
        val iconContainer = FrameLayout(this).apply { clipChildren = false; clipToPadding = false }
        aura = View(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) }
            alpha = 0f
        }
        iconContainer.addView(aura, FrameLayout.LayoutParams(dp(96), dp(96), Gravity.CENTER))
        iconContainer.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_call); setColorFilter(Color.WHITE)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x334ffff0) }
            setPadding(dp(25),dp(25),dp(25),dp(25))
        }, FrameLayout.LayoutParams(dp(96),dp(96), Gravity.CENTER))
        root.addView(iconContainer, LinearLayout.LayoutParams(dp(96),dp(96)))
        root.addView(TextView(this).apply {
            setText(R.string.incoming_call); setTextColor(Color.WHITE); textSize = 26f
            setTypeface(null, Typeface.BOLD); gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(24) })
        root.addView(View(this), LinearLayout.LayoutParams(1,0,1f))
        val actions = LinearLayout(this).apply { gravity = Gravity.CENTER; orientation = LinearLayout.HORIZONTAL }
        fun action(label: Int, icon: Int, color: Int, click: () -> Unit): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            addView(ImageView(context).apply {
                setImageResource(icon); setColorFilter(Color.WHITE); contentDescription = getString(label)
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(getColor(color)) }
                setPadding(dp(22),dp(22),dp(22),dp(22)); setOnClickListener { click() }
                Motion.attachPressScale(this, 0.97f)
            }, LinearLayout.LayoutParams(dp(76),dp(76)))
            addView(TextView(context).apply { setText(label); setTextColor(Color.WHITE); gravity = Gravity.CENTER },
                LinearLayout.LayoutParams(-2,-2).apply { topMargin = dp(8) })
        }
        actions.addView(action(R.string.decline,R.drawable.ic_hangup,R.color.call_red) {
            callId?.let { SipRuntime.decline(it) }; finish()
        })
        actions.addView(View(this),LinearLayout.LayoutParams(dp(90),1))
        actions.addView(action(R.string.answer,R.drawable.ic_call,R.color.accent) { answer() })
        root.addView(actions)
        setContentView(root)
        unsubscribe = SipRuntime.observeCall { call ->
            runOnUiThread { if (call == null || call.id != callId || call.phase != CallPhase.RINGING) finish() }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        callId = CallIntents.id(intent)
        val call = SipRuntime.currentCall()
        if (callId == null || call?.id != callId || call?.phase != CallPhase.RINGING) finish()
    }

    private fun answer() {
        val id = callId ?: return
        fun launch() {
            val call = SipRuntime.currentCall()
            if (call?.id == id && call.phase == CallPhase.RINGING) startActivity(CallIntents.activity(this, CallIntents.ANSWER, id))
            finish()
        }
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (keyguard.isKeyguardLocked) keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() { launch() }
        }) else launch()
    }

    override fun onStart() {
        super.onStart()
        val call = SipRuntime.currentCall()
        val view = aura
        if (view != null && call?.id == callId && call?.phase == CallPhase.RINGING && Motion.enabled()) {
            auraAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 2400L
                repeatCount = ValueAnimator.INFINITE
                interpolator = android.view.animation.LinearInterpolator()
                addUpdateListener {
                    val fraction = it.animatedValue as Float
                    view.scaleX = 1f + .10f * fraction; view.scaleY = view.scaleX
                    view.alpha = (.22 * kotlin.math.sin(Math.PI * fraction)).toFloat()
                }
                start()
            }
        }
    }

    private fun stopAura() {
        auraAnimator?.cancel(); auraAnimator = null
        aura?.apply { alpha = 0f; scaleX = 1f; scaleY = 1f }
    }

    override fun onStop() { stopAura(); super.onStop() }
    override fun onDestroy() { stopAura(); unsubscribe?.invoke(); unsubscribe = null; super.onDestroy() }
}
