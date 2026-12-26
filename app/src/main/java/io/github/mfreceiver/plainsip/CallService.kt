package io.github.mfreceiver.plainsip

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import java.lang.ref.WeakReference

/** Microphone foreground service only for the lifetime of a single user-initiated call. */
class CallService : Service() {
    companion object {
        private const val CHANNEL = "ongoing_call"
        private const val ID = 1
        private const val END = "io.github.mfreceiver.plainsip.END"
        private var active: OngoingCall? = null

        fun begin(context: Context, id: String, pickup: Boolean, phone: Phone) {
            active = OngoingCall(id,pickup,WeakReference(phone))
            context.startForegroundService(Intent(context,CallService::class.java))
        }

        fun update(context: Context, id: String, message: String, connected: Boolean, recording: Boolean) {
            val call = active?.takeIf { it.id == id } ?: return
            if (connected && call.since == 0L) call.since = System.currentTimeMillis()
            call.status = if (recording) "$message · 录音中" else message
            if (call.started) {
                val manager = context.getSystemService(NotificationManager::class.java)
                if (manager.areNotificationsEnabled()) manager.notify(ID,call.notification(context))
            }
        }

        fun finish(context: Context, id: String) {
            if (active?.id != id) return
            active = null
            context.stopService(Intent(context,CallService::class.java))
        }
    }

    private class OngoingCall(val id: String, val pickup: Boolean, val phone: WeakReference<Phone>) {
        var started = false
        var since = 0L
        var status = "正在呼叫…"
        fun notification(context: Context): Notification {
            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            val open = PendingIntent.getActivity(context,0,
                Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),flags)
            val end = PendingIntent.getService(context,id.hashCode(),
                Intent(context,CallService::class.java).setAction(END).putExtra("call",id),flags)
            val title = if (pickup) "来电抢接" else "SIP 电话"
            val builder = Notification.Builder(context,CHANNEL)
                .setSmallIcon(R.drawable.ic_call)
                .setContentIntent(open)
                .setContentTitle(title)
                .setContentText(status)
                .setCategory(Notification.CATEGORY_CALL)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(since != 0L)
            if (since != 0L) builder.setWhen(since).setUsesChronometer(true)
            if (Build.VERSION.SDK_INT >= 31) {
                builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                    .setStyle(Notification.CallStyle.forOngoingCall(Person.Builder().setName(title).build(),end))
            } else {
                builder.addAction(Notification.Action.Builder(
                    android.graphics.drawable.Icon.createWithResource(context,R.drawable.ic_hangup),"挂断",end
                ).build())
            }
            return builder.build()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val call = active
        if (call == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == END) {
            if (intent.getStringExtra("call") == call.id) call.phone.get()?.end()
            return START_NOT_STICKY
        }
        val channel = NotificationChannel(CHANNEL,"通话状态",NotificationManager.IMPORTANCE_LOW)
        channel.setShowBadge(false)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        startForeground(ID,call.notification(this))
        call.started = true
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null
}
