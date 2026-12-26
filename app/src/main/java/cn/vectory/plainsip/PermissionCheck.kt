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
        val rows = listOf(
            R.string.microphone to status(allowed(RECORD_AUDIO)),
            R.string.notifications to status(canNotify),
            R.string.network to if (needsLan) status(allowed(ACCESS_LOCAL_NETWORK)) else R.string.not_needed,
            R.string.bluetooth to status(allowed(BLUETOOTH_CONNECT)),
            R.string.overlay to status(Settings.canDrawOverlays(this)),
            R.string.install_access to status(packageManager.canRequestPackageInstalls())
        )
        val uri = "package:$packageName".toUri()
        fun open(intent: Intent) {
            runCatching { startActivity(intent) }.onFailure {
                Toast.makeText(this,R.string.open_failed,Toast.LENGTH_SHORT).show()
            }
        }
        val app = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,uri)
        val dialog = AlertDialog.Builder(this).setTitle(R.string.permission_check)
            .setItems(rows.map { (name,state) ->
                getString(R.string.permission_row,getString(name),getString(state))
            }.plus(getString(R.string.permission_reason)).toTypedArray()) { _,index ->
                if (index == rows.size) {
                    AlertDialog.Builder(this).setTitle(R.string.permission_reason)
                        .setMessage(R.string.permission_details).setPositiveButton(R.string.close,null).show()
                    return@setItems
                }
                if (rows[index].first == R.string.bluetooth && !allowed(BLUETOOTH_CONNECT)) {
                    requestPermissions(arrayOf(BLUETOOTH_CONNECT),REVIEW)
                    return@setItems
                }
                open(when (rows[index].first) {
                    R.string.notifications -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE,packageName)
                    R.string.overlay -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,uri)
                    R.string.install_access -> Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,uri)
                    else -> app
                })
            }.setPositiveButton(R.string.close,null)
            .setNegativeButton(R.string.app_settings) { _,_ -> open(app) }
        val permissions = missing()
        if (permissions.isNotEmpty()) dialog.setNeutralButton(R.string.request_missing) { _,_ ->
            requestPermissions(permissions.toTypedArray(),REVIEW)
        }
        dialog.show()
    }
}
