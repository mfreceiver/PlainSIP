package cn.vectory.plainsip

import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.text.DateFormat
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
    private lateinit var metrics: TextView
    private lateinit var reconnectButton: Button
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
    private fun date(value: Long?) = value?.let { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date(it)) } ?: "—"
    private fun render() {
        val s = snapshot
        status.text = listOf(activity.getString(if (s.state == Registration.READY && s.onBackup) R.string.backup_ready else s.state.label), s.detail)
            .filter { it.isNotBlank() }.joinToString("\n")
        val role = when (s.activeEndpoint) {
            EndpointRole.PRIMARY -> activity.getString(R.string.connection_primary)
            EndpointRole.BACKUP -> activity.getString(R.string.connection_backup)
            null -> "—"
        }
        val settings = store.read()
        val endpointLabel = when (s.activeEndpoint) {
            EndpointRole.PRIMARY -> settings.serverLabel
            EndpointRole.BACKUP -> settings.backup?.input
            null -> null
        }
        endpoint.text = activity.getString(R.string.connection_endpoint, role, endpointLabel?.ifBlank { "—" } ?: "—")
        val elapsed = s.connectedAt?.let { ((SystemClock.elapsedRealtime() - it).coerceAtLeast(0) / 1000) }
        val uptime = elapsed?.let { String.format(Locale.getDefault(), "%d:%02d:%02d", it / 3600, it / 60 % 60, it % 60) } ?: "—"
        since.text = activity.getString(R.string.connection_since, date(s.connectedWallTime), uptime)
        failure.text = if (s.lastFailureCode != null) activity.getString(R.string.connection_failure_code, date(s.lastFailureWallTime), s.lastFailureCode)
            else activity.getString(R.string.connection_failure, date(s.lastFailureWallTime))
        retry.text = when {
            s.retryExhausted -> activity.getString(R.string.connection_exhausted)
            s.nextRetryAt != null -> activity.getString(R.string.connection_retry, s.retryAttempt + 1,
                ((s.nextRetryAt - SystemClock.elapsedRealtime()).coerceAtLeast(0) + 999) / 1000)
            else -> "—"
        }
        metrics.text = activity.getString(R.string.connection_metrics, s.lastLatencyMs?.let { "$it ms" } ?: "—", s.failoverCount, s.failureCount, s.reconnectCount)
        reconnectButton.setText(if (s.onBackup) R.string.connection_retry_primary else R.string.connection_reconnect)
    }
    fun show() {
        if (dialog?.isShowing == true) return
        val content = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(12)) }
        fun addCard(): LinearLayout = card().also {
            content.addView(it, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        }
        addCard().also { status = text(it, 18f); endpoint = text(it); since = text(it) }
        addCard().also { failure = text(it); retry = text(it); metrics = text(it) }
        addCard().addView(Switch(activity).apply {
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
        })
        fun action(label: Int, block: () -> Unit): Button = Button(activity).apply {
            setText(label)
            background = LiquidGlass.ripple(activity, GlassRole.KEY, 14f)
            setOnClickListener { block() }
            content.addView(this, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply { bottomMargin = dp(6) })
        }
        reconnectButton = action(R.string.connection_reconnect) { reconnect() }
        action(R.string.sip_server) { dismiss(); configure() }
        action(R.string.connection_permissions) { dismiss(); permissions() }
        action(R.string.connection_close) { dismiss() }
        val scroll = ScrollView(activity).apply { addView(content) }
        val d = AlertDialog.Builder(activity).setTitle(R.string.connection_title).setView(scroll).create()
        dialog = d
        d.setOnDismissListener {
            handler.removeCallbacks(tick)
            unsubscribe?.invoke(); unsubscribe = null
            dialog = null
        }
        d.show()
        LiquidGlass.styleDialog(d)
        unsubscribe = SipRuntime.observe(activity) { snapshot = it; render() }
        handler.post(tick)
    }
    fun dismiss() { dialog?.dismiss() }
}
