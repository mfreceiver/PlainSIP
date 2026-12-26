package cn.vectory.plainsip

internal enum class CallPhase { RINGING, ANSWERING, DIALING, CONNECTED, ENDING }
internal data class CallUi(
    val entry: Entry,
    val phase: CallPhase,
    val status: String,
    val accountLabel: String,
    val connectedAt: Long = 0L,
    val streamsReady: Boolean = false,
    val muted: Boolean = false,
    val recording: Boolean = false,
    val canRecord: Boolean = false,
    val recordingStopped: Boolean = false,
    val fromPad: Boolean = false
) {
    val id: String get() = entry.id
}
