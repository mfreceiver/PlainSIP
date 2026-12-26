package cn.vectory.plainsip

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.IBinder
import android.net.Uri
import java.lang.ref.WeakReference

/** Microphone foreground service only for the lifetime of a single user-initiated call. */
class CallService : Service() {
    companion object {
        const val CHANNEL = "ongoing_call"
        private const val ID = 1
        private const val END = "cn.vectory.plainsip.END"
        private var active: OngoingCall? = null
        private val pending = mutableMapOf<String, OngoingCall>()

        fun begin(context: Context, id: String, phone: Phone, onReady: ((Boolean) -> Unit)? = null) {
            if (SipRuntime.currentCall()?.id != id ||
                context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                onReady?.invoke(false); return
            }
            val call = OngoingCall(id,WeakReference(phone),onReady)
            active = call
            pending[id] = call
            try {
                context.startService(Intent(context,CallService::class.java).putExtra("call",id))
            } catch (e: Exception) {
                if (pending[id] === call) pending.remove(id)
                if (active === call) active = null
                throw e
            }
        }

        fun update(context: Context, id: String, message: String, connected: Boolean, recording: Boolean) {
            val call = active?.takeIf { it.id == id } ?: return
            if (connected && call.since == 0L) call.since = System.currentTimeMillis()
            call.status = if (recording) context.getString(R.string.active_recording,message) else message
            if (call.started) {
                val manager = context.getSystemService(NotificationManager::class.java)
                if (manager.areNotificationsEnabled()) manager.notify(ID,call.notification(context))
            }
        }

        fun finish(context: Context, id: String) {
            val removed = pending.remove(id)
            if (active?.id != id && removed == null) return
            if (active?.id == id) active = null
            removed?.onReady?.also { removed.onReady = null }?.invoke(false)
            if (active == null && pending.isEmpty()) context.stopService(Intent(context,CallService::class.java))
        }
    }

    private val owned = mutableSetOf<OngoingCall>()

    private class OngoingCall(val id: String, val phone: WeakReference<Phone>, var onReady: ((Boolean) -> Unit)? = null) {
        var started = false
        var since = 0L
        var status = ""
        fun notification(context: Context): Notification {
            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            val open = PendingIntent.getActivity(context,0,
                Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),flags)
            val end = PendingIntent.getService(context,0,
                Intent(context,CallService::class.java).setAction(END)
                    .setData(Uri.Builder().scheme("plainsip").authority("call").appendPath(id).build()),flags)
            val title = context.getString(R.string.sip_call)
            val builder = Notification.Builder(context,CHANNEL)
                .setSmallIcon(R.drawable.ic_call)
                .setContentIntent(open)
                .setContentTitle(title)
                .setContentText(status.ifEmpty { context.getString(R.string.calling_progress) })
                .setCategory(Notification.CATEGORY_CALL)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(since != 0L)
            if (since != 0L) builder.setWhen(since).setUsesChronometer(true)
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                .setStyle(Notification.CallStyle.forOngoingCall(Person.Builder().setName(title).build(),end))
            return builder.build()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == END) {
            active?.takeIf { it.id == intent.data?.lastPathSegment }?.phone?.get()?.end()
            if (active == null && pending.isEmpty()) stopSelfResult(startId)
            return START_NOT_STICKY
        }
        val id = intent?.getStringExtra("call")
        val requested = id?.let { pending.remove(it) }
        val call = requested?.takeIf { active === it }
        if (call == null || SipRuntime.currentCall()?.id != call.id ||
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            if (call != null) {
                if (active === call) active = null
                call.onReady?.also { call.onReady = null }?.invoke(false)
            }
            if (active == null && pending.isEmpty()) stopSelfResult(startId)
            return START_NOT_STICKY
        }
        val channel = NotificationChannel(CHANNEL,getString(R.string.call_status),NotificationManager.IMPORTANCE_LOW)
        channel.setShowBadge(false)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        owned.add(call)
        val promoted = try {
            startForeground(ID,call.notification(this))
            true
        } catch (_: Exception) {
            false
        }
        if (!promoted) {
            owned.remove(call)
            if (active === call) active = null
            call.onReady?.also { call.onReady = null }?.invoke(false)
            if (active == null && pending.isEmpty()) stopSelfResult(startId)
            return START_NOT_STICKY
        }
        call.started = true
        if (active === call) call.onReady?.also { call.onReady = null }?.invoke(true)
        if (active == null && pending.isEmpty() && stopSelfResult(startId)) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        val dying = active?.takeIf { it in owned }
        if (dying != null) {
            active = null
            dying.onReady?.also { dying.onReady = null }?.invoke(false)
            if (dying.started) SipRuntime.hangup(dying.id)
        }
        owned.clear()
        if (active == null) stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null
}
