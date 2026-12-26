package cn.vectory.plainsip

import android.animation.Animator
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal class ConnectionStatusDialog(
    private val activity: Activity,
    private val store: Store,
    private val configure: () -> Unit,
    private val permissions: () -> Unit,
    private val reconnect: () -> Unit
) {
    private var dialog: AlertDialog? = null
    private var unsubscribe: (() -> Unit)? = null
    private val handler = Handler(Looper.getMainLooper())
    private var snapshot = RegistrationSnapshot(Registration.IDLE)
    private lateinit var status: TextView
    private lateinit var endpoint: TextView
    private lateinit var since: TextView
    private lateinit var failure: TextView
    private lateinit var retry: TextView
    private lateinit var failureCard: LinearLayout
    private lateinit var diagnostic: TextView
    private lateinit var dot: View
    private var lastAnimatedState: Registration? = null
    private var active = true
    private var dotColor: Int? = null
    private var dotAnimator: Animator? = null
    private val metricValues = mutableListOf<TextView>()
    private lateinit var reconnectButton: Button
    private var persistentSwitch: Switch? = null
    private val tick = object : Runnable {
        override fun run() {
            if (dialog?.isShowing != true) return
            render()
            handler.postDelayed(this, 1000)
        }
    }
    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density + .5f).toInt()
    private fun card(): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(12))
        background = LiquidGlass.background(activity, GlassRole.CARD, 18f)
    }
    private fun text(parent: LinearLayout, size: Float = 14f): TextView = TextView(activity).apply {
        textSize = size
        parent.addView(this, LinearLayout.LayoutParams(-1, -2))
    }
    private fun time(value: Long) = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(value))
    private fun render() {
        val s = snapshot
        status.setText(if (s.state == Registration.READY && s.onBackup) R.string.backup_ready else s.state.label)
        val color = when (s.state) {
            Registration.READY -> R.color.accent
            Registration.FAILED, Registration.TIMEOUT, Registration.OFFLINE -> R.color.danger
            else -> R.color.secondary
        }
        if (dotColor != color) {
            dot.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(activity.getColor(color)) }
            dotColor = color
        }
        if (active && lastAnimatedState != s.state) {
            dotAnimator?.cancel(); dotAnimator = null
            dot.animate().cancel()
            dot.alpha = 1f; dot.scaleX = 1f; dot.scaleY = 1f
            when (s.state) {
                Registration.WAITING -> { dotAnimator = Motion.pulse(dot, 0.45f, 1f, 1600L) }
                Registration.READY -> if (Motion.enabled()) {
                    dot.scaleX = 1.15f; dot.scaleY = 1.15f
                    dot.animate().scaleX(1f).scaleY(1f).setDuration(Motion.STATE).start()
                }
                else -> Unit
            }
            lastAnimatedState = s.state
        }
        val role = when (s.activeEndpoint) {
            EndpointRole.PRIMARY -> activity.getString(R.string.connection_role_primary_short)
            EndpointRole.BACKUP -> activity.getString(R.string.connection_role_backup_short)
            null -> "—"
        }
        val settings = store.read()
        val endpointLabel = when (s.activeEndpoint) {
            EndpointRole.PRIMARY -> settings.serverLabel
            EndpointRole.BACKUP -> settings.backup?.input
            null -> null
        }
        endpoint.visibility = if (s.activeEndpoint != null) View.VISIBLE else View.GONE
        endpoint.text = listOfNotNull(role, endpointLabel?.takeIf { it.isNotBlank() }).joinToString(" · ")
        val elapsed = s.connectedAt?.let { ((SystemClock.elapsedRealtime() - it).coerceAtLeast(0) / 1000) }
        val uptime = elapsed?.let { String.format(Locale.getDefault(), "%d:%02d:%02d", it / 3600, it / 60 % 60, it % 60) } ?: "—"
        since.visibility = if (s.connectedAt != null) View.VISIBLE else View.GONE
        since.text = listOfNotNull(s.connectedWallTime?.let { time(it) }, elapsed?.let { uptime }).joinToString(" · ")
        val failing = s.state in listOf(Registration.FAILED, Registration.TIMEOUT, Registration.OFFLINE) ||
            (s.state == Registration.WAITING && s.retryDeadlineAt != null) || s.retryExhausted || s.nextRetryAt != null
        failureCard.visibility = if (failing) View.VISIBLE else View.GONE
        diagnostic.text = s.detail
        diagnostic.visibility = if (s.detail.isBlank()) View.GONE else View.VISIBLE
        failure.visibility = if (s.lastFailureWallTime != null || s.lastFailureCode != null) View.VISIBLE else View.GONE
        failure.text = listOfNotNull(s.lastFailureWallTime?.let { time(it) }, s.lastFailureCode?.toString()).joinToString(" · ")
        retry.text = when {
            s.retryExhausted -> activity.getString(R.string.connection_exhausted)
            s.nextRetryAt != null -> "${((s.nextRetryAt - SystemClock.elapsedRealtime()).coerceAtLeast(0) + 999) / 1000}s · #${s.retryAttempt + 1}"
            s.state == Registration.WAITING && s.retryDeadlineAt != null -> activity.getString(R.string.waiting)
            else -> "—"
        }
        retry.visibility = if (s.retryExhausted || s.nextRetryAt != null || (s.state == Registration.WAITING && s.retryDeadlineAt != null)) View.VISIBLE else View.GONE
        persistentSwitch?.let { sw ->
            val saved = store.read().persistent
            if (sw.isChecked != saved) sw.isChecked = saved
        }
        listOf(s.lastLatencyMs?.let { "$it ms" } ?: "—", s.failoverCount.toString(), s.failureCount.toString(), s.reconnectCount.toString())
            .forEachIndexed { index, value -> metricValues[index].text = value }
        reconnectButton.setText(if (s.onBackup) R.string.connection_retry_primary_short else R.string.connection_reconnect_short)
    }
    fun show() {
        if (dialog?.isShowing == true) return
        metricValues.clear()
        lastAnimatedState = null
        dotColor = null
        val content = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(12)) }
        fun addCard(): LinearLayout = card().also {
            content.addView(it, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        }
        addCard().also { card ->
            val header = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL; orientation = LinearLayout.HORIZONTAL }
            card.addView(header, LinearLayout.LayoutParams(-1, -2))
            dot = View(activity)
            header.addView(dot, LinearLayout.LayoutParams(dp(8), dp(8)).apply { marginEnd = dp(8) })
            status = TextView(activity).apply { textSize = 18f; setTypeface(null, Typeface.BOLD); setTextColor(activity.getColor(R.color.primary)) }
            header.addView(status, LinearLayout.LayoutParams(0, -2, 1f))
            reconnectButton = Button(activity).apply {
                setText(R.string.connection_reconnect)
                isAllCaps = false
                textSize = 13f
                minimumHeight = dp(40); minHeight = dp(40)
                setPadding(dp(12), 0, dp(12), 0)
                setTextColor(activity.getColor(R.color.accent))
                background = LiquidGlass.ripple(activity, GlassRole.KEY, 20f, (activity.getColor(R.color.accent) and 0x00ffffff) or 0x1a000000)
                setOnClickListener { reconnect() }
            }
            header.addView(reconnectButton, LinearLayout.LayoutParams(-2, -2))
            endpoint = text(card); since = text(card)
        }
        failureCard = addCard().also { diagnostic = text(it); failure = text(it); retry = text(it) }
        addCard().also { card ->
            val labels = listOf(R.string.metric_latency_short, R.string.metric_failover_short,
                R.string.metric_failure_short, R.string.metric_reconnect_short)
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            card.addView(row, LinearLayout.LayoutParams(-1, -2))
            labels.forEach { label ->
                val cell = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
                row.addView(cell, LinearLayout.LayoutParams(0, -2, 1f))
                metricValues.add(text(cell, 15f).apply { setTypeface(null, Typeface.BOLD); setTextColor(activity.getColor(R.color.primary)) })
                text(cell, 11f).apply { setText(label); setTextColor(activity.getColor(R.color.secondary)) }
            }
        }
        addCard().also { card ->
            val sw = Switch(activity).apply {
                setText(R.string.connection_persistent)
                isChecked = store.read().persistent
                setOnCheckedChangeListener { _, enabled ->
                    val previous = store.read().persistent
                    if (enabled == previous) return@setOnCheckedChangeListener
                    store.setPersistent(enabled)
                    if (runCatching { RegistrationService.sync(activity, store.read()) }.isFailure) {
                        store.setPersistent(previous)
                        isChecked = previous
                        Toast.makeText(activity, R.string.service_failed, Toast.LENGTH_LONG).show()
                        return@setOnCheckedChangeListener
                    }
                    if (enabled && !activity.getSystemService(NotificationManager::class.java).areNotificationsEnabled())
                        Toast.makeText(activity, R.string.persistent_notifications_needed, Toast.LENGTH_LONG).show()
                }
            }
            persistentSwitch = sw
            card.addView(sw)
        }
        val scroll = ScrollView(activity).apply { addView(content) }
        val d = AlertDialog.Builder(activity).setTitle(R.string.connection_title).setView(scroll).create()
        dialog = d
        d.setOnDismissListener {
            handler.removeCallbacks(tick)
            dotAnimator?.cancel(); dotAnimator = null
            dot.animate().cancel()
            unsubscribe?.invoke(); unsubscribe = null
            persistentSwitch = null
            dialog = null
        }
        GlassDialogs.show(d, DialogMotion.STANDARD)
        d.setCanceledOnTouchOutside(true)
        active = true
        lastAnimatedState = null
        unsubscribe = SipRuntime.observe(activity) { snapshot = it; render() }
        handler.post(tick)
    }
    fun setActive(active: Boolean) {
        this.active = active
        if (dialog?.isShowing != true) return
        handler.removeCallbacks(tick)
        if (active) {
            if (snapshot.state == Registration.WAITING) {
                dotAnimator?.cancel()
                dotAnimator = Motion.pulse(dot, 0.45f, 1f, 1600L)
            }
            lastAnimatedState = snapshot.state
            render()
            handler.post(tick)
        } else {
            dotAnimator?.cancel(); dotAnimator = null
            dot.animate().cancel()
            dot.alpha = 1f; dot.scaleX = 1f; dot.scaleY = 1f
        }
    }
    fun dismiss() { dialog?.dismiss() }
}
