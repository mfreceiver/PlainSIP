package cn.vectory.plainsip

import android.content.Context
import android.content.Intent
import android.net.Uri

internal object CallIntents {
    const val OPEN = "cn.vectory.plainsip.CALL_OPEN"
    const val ANSWER = "cn.vectory.plainsip.CALL_ANSWER"
    const val DECLINE = "cn.vectory.plainsip.CALL_DECLINE"
    const val END = "cn.vectory.plainsip.CALL_END"

    fun activity(context: Context, action: String, id: String): Intent =
        Intent(context, MainActivity::class.java).setAction(action)
            .setData(Uri.Builder().scheme("plainsip").authority("call").appendPath(id).build())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    fun id(intent: Intent): String? = intent.data?.lastPathSegment
}
