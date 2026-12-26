package cn.vectory.plainsip

import androidx.core.content.edit
import androidx.core.net.toUri
import android.Manifest.permission.*
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

internal class PermissionCheck(private val activity: Activity) {
    companion object {
        const val INITIAL = 2
        const val REVIEW = 3
        const val BLUETOOTH = 4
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
            setPadding(dp(8), 0, dp(8), 0)
        }
        val selectable = TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground,selectable,true)
        fun item(label: Int) = TextView(activity).apply {
            setText(label)
            setTextColor(getColor(R.color.primary))
            textSize = 16f
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52)
            setPadding(dp(16),dp(8),dp(16),dp(8))
            compoundDrawablePadding = dp(12)
            setBackgroundResource(selectable.resourceId)
            isFocusable = true
        }
        val dialog = AlertDialog.Builder(this).setTitle(R.string.permission_check)
            .setView(ScrollView(this).apply { addView(list) })
            .setPositiveButton(R.string.close,null)
            .setNegativeButton(R.string.app_settings) { _,_ -> open(app) }
        val shownDialog = dialog.create()
        allRows.forEach { (name,state) ->
            val optional = name == R.string.bluetooth || name == R.string.overlay || name == R.string.install_access
            val label = if (optional) getString(R.string.permission_optional,getString(name)) else getString(name)
            val (image,color) = when (state) {
                R.string.granted -> R.drawable.ic_permission_allowed to R.color.accent
                R.string.denied -> if (optional) R.drawable.ic_permission_not_needed to R.color.secondary
                    else R.drawable.ic_permission_denied to R.color.danger
                else -> R.drawable.ic_permission_not_needed to R.color.secondary
            }
            val row = item(name).apply {
                text = getString(R.string.permission_row,label,getString(state)) + "  ›"
                val statusIcon = getDrawable(image)!!.mutate().apply { setTint(getColor(color)) }
                setCompoundDrawablesRelativeWithIntrinsicBounds(null,null,statusIcon,null)
                contentDescription = getString(R.string.permission_row,label,getString(state))
                tooltipText = getString(state)
            }
            row.setOnClickListener {
                shownDialog.dismiss()
                if (name == R.string.bluetooth && !allowed(BLUETOOTH_CONNECT)) {
                    requestPermissions(arrayOf(BLUETOOTH_CONNECT),REVIEW)
                } else {
                    open(when (name) {
                        R.string.notifications -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE,packageName)
                        R.string.persistent_channel -> Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE,packageName)
                            .putExtra(Settings.EXTRA_CHANNEL_ID,"sip_registration")
                        R.string.overlay -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,uri)
                        R.string.install_access -> Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,uri)
                        else -> app
                    })
                }
            }
            list.addView(row)
        }
        list.addView(item(R.string.permission_reason).apply {
            setTextColor(getColor(R.color.accent))
            setOnClickListener {
                shownDialog.dismiss()
                AlertDialog.Builder(this@with).setTitle(R.string.permission_reason)
                    .setMessage(R.string.permission_details).setPositiveButton(R.string.close,null).show()
            }
        })
        list.addView(TextView(this).apply {
            setText(R.string.bluetooth_request_guidance)
            setTextColor(getColor(R.color.secondary))
            setPadding(dp(16),dp(4),dp(16),dp(12))
        })
        val permissions = missing()
        if (permissions.isNotEmpty()) shownDialog.setButton(AlertDialog.BUTTON_NEUTRAL, getString(R.string.request_missing)) { _,_ ->
            requestPermissions(permissions.toTypedArray(),REVIEW)
        }
        shownDialog.show()
    }
}
