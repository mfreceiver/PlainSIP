package cn.vectory.plainsip

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class IncomingActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == CallIntents.DECLINE) CallIntents.id(intent)?.let { SipRuntime.decline(it) }
    }
}
