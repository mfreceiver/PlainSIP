package cn.vectory.plainsip

import androidx.core.content.edit
import androidx.core.net.toUri
import android.Manifest.permission.*
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

internal class PermissionCheck(private val activity: Activity) {
    companion object {
        const val INITIAL = 2
        const val REVIEW = 3
        const val BLUETOOTH = 4
        const val ANSWER = 5
    }

    private val notifications = activity.getSystemService(NotificationManager::class.java)
    private val needsLan = Build.VERSION.SDK_INT >= 37
    private fun allowed(permission: String) =
        activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun missing() = buildList {
        if (!allowed(RECORD_AUDIO)) add(RECORD_AUDIO)
        if (!allowed(POST_NOTIFICATIONS)) add(POST_NOTIFICATIONS)
        if (Build.VERSION.SDK_INT >= 37 && !allowed(ACCESS_LOCAL_NETWORK)) add(ACCESS_LOCAL_NETWORK)
    }

    fun firstLaunch() {
        val prefs = activity.getSharedPreferences("phone",Activity.MODE_PRIVATE)
        if (prefs.getBoolean("initialPermissions",false)) return
        prefs.edit { putBoolean("initialPermissions",true) }
        val permissions = missing()
        if (permissions.isNotEmpty()) activity.requestPermissions(permissions.toTypedArray(),INITIAL)
    }

    fun show() = with(activity) {
        fun status(ok: Boolean) = if (ok) R.string.granted else R.string.denied
        val channel = notifications.getNotificationChannel(CallService.CHANNEL)
        val canNotify = notifications.areNotificationsEnabled() && channel?.importance != NotificationManager.IMPORTANCE_NONE
        val persistentChannel = notifications.getNotificationChannel("sip_registration")
        val rows = listOf(
            R.string.microphone to status(allowed(RECORD_AUDIO)),
            R.string.notifications to status(canNotify),
            R.string.incoming_channel to status(notifications.areNotificationsEnabled() && notifications.getNotificationChannel(IncomingNotification.CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE),
            R.string.full_screen_alerts to status(notifications.canUseFullScreenIntent()),
            R.string.network to if (needsLan) status(allowed(ACCESS_LOCAL_NETWORK)) else R.string.not_needed,
            R.string.bluetooth to status(allowed(BLUETOOTH_CONNECT)),
            R.string.overlay to status(Settings.canDrawOverlays(this)),
            R.string.install_access to status(packageManager.canRequestPackageInstalls())
        )
        val allRows = if (persistentChannel?.importance == NotificationManager.IMPORTANCE_NONE)
            rows + (R.string.persistent_channel to R.string.denied) else rows
        val uri = "package:$packageName".toUri()
        fun open(intent: Intent) {
            runCatching { startActivity(intent) }.onFailure {
                Toast.makeText(this,R.string.open_failed,Toast.LENGTH_SHORT).show()
            }
        }
        val app = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,uri)
        fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }
        fun badge(color: Int, radius: Float) = GradientDrawable().apply {
            setColor((getColor(color) and 0x00ffffff) or 0x26000000)
            cornerRadius = dp(radius.toInt()).toFloat()
        }
        val dialog = AlertDialog.Builder(this).setTitle(R.string.permission_check)
            .setView(ScrollView(this).apply { addView(list) })
            .setPositiveButton(R.string.close,null)
            .setNegativeButton(R.string.app_settings) { _,_ -> open(app) }
        val shownDialog = dialog.create()
        allRows.forEach { (name,state) ->
            val label = getString(name)
            val (image, color) = when (state) {
                R.string.granted -> R.drawable.ic_permission_allowed to R.color.accent
                R.string.denied -> R.drawable.ic_permission_denied to R.color.danger
                else -> R.drawable.ic_permission_not_needed to R.color.secondary
            }
            val leading = when (name) {
                R.string.microphone -> R.drawable.ic_mic
                R.string.notifications, R.string.persistent_channel, R.string.incoming_channel, R.string.full_screen_alerts -> R.drawable.ic_notify
                R.string.network -> R.drawable.ic_server
                R.string.bluetooth -> R.drawable.ic_bluetooth
                R.string.overlay -> R.drawable.ic_overlay
                else -> R.drawable.ic_download
            }
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(56)
                setPadding(dp(10), dp(8), dp(10), dp(8))
                background = LiquidGlass.ripple(activity, GlassRole.CARD, 18f)
                isFocusable = true
                contentDescription = getString(R.string.permission_row, label, getString(state))
                tooltipText = getString(state)
            }
            val iconBadge = FrameLayout(activity).apply { background = badge(R.color.accent, 12f) }
            iconBadge.addView(ImageView(activity).apply {
                setImageResource(leading); setColorFilter(getColor(R.color.accent))
            }, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
            row.addView(iconBadge, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(12) })
            val nameAndInfo = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(nameAndInfo, LinearLayout.LayoutParams(0, -2, 1f))
            nameAndInfo.addView(TextView(activity).apply {
                text = label; textSize = 15f; setTypeface(null, Typeface.BOLD); setTextColor(getColor(R.color.primary))
            }, LinearLayout.LayoutParams(0, -2, 1f))
            val help = when (name) {
                R.string.microphone -> R.string.perm_help_mic
                R.string.notifications -> R.string.perm_help_notify
                R.string.incoming_channel -> R.string.perm_help_incoming
                R.string.full_screen_alerts -> R.string.perm_help_full_screen
                R.string.persistent_channel -> R.string.perm_help_persistent
                R.string.network -> R.string.perm_help_network
                R.string.bluetooth -> R.string.perm_help_bluetooth
                R.string.overlay -> R.string.perm_help_overlay
                else -> R.string.perm_help_install
            }
            val info = FrameLayout(activity).apply {
                isClickable = true
                isFocusable = true
                contentDescription = getString(R.string.perm_help_description, label)
                background = LiquidGlass.ripple(activity, GlassRole.CARD, 18f)
                setOnClickListener {
                    val helpDialog = AlertDialog.Builder(activity).setTitle(name).setMessage(help)
                        .setPositiveButton(R.string.close, null).create()
                    GlassDialogs.show(helpDialog, DialogMotion.COMPACT)
                }
            }
            info.addView(ImageView(activity).apply {
                setImageResource(R.drawable.ic_info); setColorFilter(getColor(R.color.secondary))
            }, FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER))
            nameAndInfo.addView(info, LinearLayout.LayoutParams(dp(36), dp(36)))
            val statusBadge = FrameLayout(activity).apply { background = badge(color, 14f) }
            statusBadge.addView(ImageView(activity).apply {
                setImageResource(image); setColorFilter(getColor(color))
            }, FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER))
            row.addView(statusBadge, LinearLayout.LayoutParams(dp(28), dp(28)).apply { marginStart = dp(8) })
            row.setOnClickListener {
                shownDialog.dismiss()
                if (name == R.string.bluetooth && !allowed(BLUETOOTH_CONNECT)) {
                    requestPermissions(arrayOf(BLUETOOTH_CONNECT),REVIEW)
                } else {
                    open(when (name) {
                        R.string.notifications -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE,packageName)
                        R.string.incoming_channel -> {
                            IncomingNotification.ensureChannel(activity)
                            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE,packageName)
                                .putExtra(Settings.EXTRA_CHANNEL_ID,IncomingNotification.CHANNEL)
                        }
                        R.string.full_screen_alerts -> Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,uri)
                        R.string.persistent_channel -> Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE,packageName)
                            .putExtra(Settings.EXTRA_CHANNEL_ID,"sip_registration")
                        R.string.overlay -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,uri)
                        R.string.install_access -> Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,uri)
                        else -> app
                    })
                }
            }
            Motion.attachPressScale(row, 0.985f)
            list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        }
        val permissions = missing()
        if (permissions.isNotEmpty()) shownDialog.setButton(AlertDialog.BUTTON_NEUTRAL, getString(R.string.request_missing)) { _,_ ->
            requestPermissions(permissions.toTypedArray(),REVIEW)
        }
        GlassDialogs.show(shownDialog, DialogMotion.STANDARD)
    }
}
