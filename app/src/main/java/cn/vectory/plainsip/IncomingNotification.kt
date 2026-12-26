package cn.vectory.plainsip

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager

internal object IncomingNotification {
    const val CHANNEL = "incoming_call"

    fun ensureChannel(context: Context): NotificationManager {
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(CHANNEL, context.getString(R.string.incoming_channel), NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE), AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            enableVibration(true)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
        return manager
    }

    fun show(context: Context, call: CallUi): Boolean = try {
        showInternal(context, call)
    } catch (_: IllegalArgumentException) { false } catch (_: SecurityException) { false }

    private fun showInternal(context: Context, call: CallUi): Boolean {
        val manager = ensureChannel(context)
        if (!manager.areNotificationsEnabled()) return false
        if (manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return false
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val answer = PendingIntent.getActivity(context, 0, CallIntents.activity(context, CallIntents.ANSWER, call.id), flags)
        val openIntent = CallIntents.activity(context, CallIntents.OPEN, call.id)
        val open = PendingIntent.getActivity(context, 0, openIntent, flags)
        val decline = PendingIntent.getBroadcast(context, 0, Intent(context, IncomingActionReceiver::class.java)
            .setAction(CallIntents.DECLINE).setData(openIntent.data), flags)
        val full = PendingIntent.getActivity(context, 0, Intent(context, IncomingActivity::class.java)
            .setAction(CallIntents.OPEN).setData(openIntent.data)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), flags)
        val caller = call.entry.title.ifBlank { context.getString(R.string.unknown_caller) }
        fun builder() = Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(caller).setContentText(context.getString(R.string.incoming_call))
            .setContentIntent(open).setFullScreenIntent(full, true).setOngoing(true)
            .setCategory(Notification.CATEGORY_CALL).setVisibility(Notification.VISIBILITY_PRIVATE)
            .setTimeoutAfter(60_000L)
        fun post(notification: Notification): Boolean {
            notification.flags = notification.flags or Notification.FLAG_INSISTENT
            manager.notify(call.id, 1, notification)
            return true
        }
        return try {
            post(builder().setStyle(Notification.CallStyle.forIncomingCall(Person.Builder().setName(caller).setImportant(true).build(), decline, answer)).build())
        } catch (_: IllegalArgumentException) {
            fallback(::builder, ::post, context, decline, answer)
        } catch (_: SecurityException) {
            fallback(::builder, ::post, context, decline, answer)
        }
    }

    private fun fallback(builder: () -> Notification.Builder, post: (Notification) -> Boolean, context: Context,
                         decline: PendingIntent, answer: PendingIntent): Boolean = try {
        post(builder().addAction(Notification.Action.Builder(null, context.getString(R.string.decline), decline).build())
            .addAction(Notification.Action.Builder(null, context.getString(R.string.answer), answer).build()).build())
    } catch (_: IllegalArgumentException) { false } catch (_: SecurityException) { false }

    fun cancel(context: Context, id: String) { context.getSystemService(NotificationManager::class.java).cancel(id, 1) }
}
