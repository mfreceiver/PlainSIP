package cn.vectory.plainsip

import android.content.Context
import android.text.format.DateUtils

internal fun Entry.canCallBack(): Boolean = number.matches(Regex("[0-9*#]{1,30}"))

internal fun Entry.directionLabel(): Int = if (direction == "incoming") R.string.incoming_call else R.string.outgoing_call

internal fun Entry.historyIcon(): Int = if (direction == "incoming") {
    when (result) {
        "missed" -> R.drawable.ic_missed
        "declined" -> R.drawable.ic_cancelled
        "connected" -> R.drawable.ic_incoming
        "interrupted" -> R.drawable.ic_interrupted
        else -> R.drawable.ic_unanswered
    }
} else {
    when (result) {
        "connected" -> R.drawable.ic_outgoing
        "cancelled" -> R.drawable.ic_cancelled
        "interrupted" -> R.drawable.ic_interrupted
        else -> R.drawable.ic_unanswered
    }
}

internal fun Entry.statusText(context: Context): String = when (result) {
    "connected" -> DateUtils.formatElapsedTime(seconds)
    "missed" -> context.getString(R.string.missed)
    "declined" -> context.getString(R.string.declined)
    "cancelled" -> context.getString(R.string.cancelled)
    "interrupted" -> context.getString(R.string.interrupted)
    else -> context.getString(R.string.unanswered)
}
