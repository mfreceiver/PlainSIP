package cn.vectory.plainsip

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder

class RegistrationService : Service() {
    companion object {
        const val CHANNEL = "sip_registration"
        const val ID = 2
        private const val RECONNECT = "cn.vectory.plainsip.REGISTRATION_RECONNECT"
        private const val STOP = "cn.vectory.plainsip.REGISTRATION_STOP"

        private const val START = "cn.vectory.plainsip.REGISTRATION_START"
        private var pendingStarts = 0

        fun sync(context: Context, settings: Settings) {
            if (settings.persistent && settings.error() == null) {
                pendingStarts++
                try {
                    context.startForegroundService(Intent(context, RegistrationService::class.java).setAction(START))
                } catch (e: Exception) {
                    pendingStarts = (pendingStarts - 1).coerceAtLeast(0)
                    throw e
                }
            } else stop(context)
        }
        fun stop(context: Context) {
            if (pendingStarts == 0) context.stopService(Intent(context, RegistrationService::class.java))
        }
    }

    private var unsubscribe: (() -> Unit)? = null
    private var nickname = ""
    private var userId = ""

    private fun notification(snapshot: RegistrationSnapshot): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), flags)
        fun action(name: String, request: Int) = PendingIntent.getService(this, request,
            Intent(this, RegistrationService::class.java).setAction(name), flags)
        val label = if (snapshot.state == Registration.READY && snapshot.onBackup) R.string.backup_ready else snapshot.state.label
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_call)
            .setContentTitle(nickname.ifBlank { getString(R.string.sip_server) })
            .setContentText(listOf(getString(label), userId).filter { it.isNotBlank() }.joinToString(" · "))
            .setContentIntent(open)
            .setOngoing(true).setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE).setShowWhen(false)
            .addAction(Notification.Action.Builder(null, getString(R.string.persistent_reconnect), action(RECONNECT, 1)).build())
            .addAction(Notification.Action.Builder(null, getString(R.string.persistent_stop), action(STOP, 2)).build())
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == START) pendingStarts = (pendingStarts - 1).coerceAtLeast(0)
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.persistent_channel), NotificationManager.IMPORTANCE_LOW).apply {
            setShowBadge(false)
            setSound(null, null)
        })
        nickname = ""
        userId = ""
        startForeground(ID, notification(SipRuntime.snapshot()))
        if (intent?.action == STOP) {
            Store(this).setPersistent(false)
            SipRuntime.setServiceActive(this, false)
            if (pendingStarts == 0) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelfResult(startId)
            }
            return START_NOT_STICKY
        }
        val store = Store(this)
        val saved = runCatching { store.read() }.getOrNull()
        if (saved == null || store.unreadable || !saved.persistent || saved.error() != null) {
            SipRuntime.setServiceActive(this, false)
            if (pendingStarts == 0) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelfResult(startId)
            }
            return START_NOT_STICKY
        }
        nickname = saved.nickname
        userId = saved.user
        SipRuntime.setServiceActive(this, true)
        if (unsubscribe == null) unsubscribe = SipRuntime.observe(this) { manager.notify(ID, notification(it)) }
        else manager.notify(ID, notification(SipRuntime.snapshot()))
        SipRuntime.reconcile(this, saved, refresh = intent?.action == RECONNECT)
        return START_STICKY
    }

    override fun onDestroy() {
        unsubscribe?.invoke()
        unsubscribe = null
        SipRuntime.setServiceActive(this, false)
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null
}
