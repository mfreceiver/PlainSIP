package io.github.mfreceiver.plainsip

import android.os.Handler
import android.os.Looper
import org.linphone.core.*

/** One outbound call on the foreground SIP account. */
class Phone(private val session: SipSession, private val recording: java.io.File?,
            private val status: (String, Boolean) -> Unit,
            private val finished: (String) -> Unit) : CoreListenerStub() {
    private var engine: Core? = null
    private var call: Call? = null
    private val handler = Handler(Looper.getMainLooper())
    private val timeout = Runnable { end("呼叫超时") }
    private var closing = false
    private var recordAttempted = false
    // In SDK 5.5.52 currentParams.isRecording can stay false during local WAV capture.
    @Suppress("DEPRECATION")
    val isRecording get() = call?.isRecording == true
    fun stopRecording() {
        if (isRecording) call?.stopRecording()
    }

    fun dial(s: Settings, number: String) {
        try {
            val factory = Factory.instance()
            val core = session.connect(s)
            engine = core
            core.addListener(this)
            val remote = "${s.host}:${s.port}"
            val address = factory.createAddress("sip:$number@$remote;transport=udp")!!
            handler.postDelayed(timeout, 35000)
            val params = checkNotNull(core.createCallParams(null))
            if (recording != null) params.recordFile = recording.absolutePath
            call = checkNotNull(core.inviteAddressWithParams(address,params))
        } catch (e: Exception) {
            end("无法发起呼叫，请检查 SIP 设置和网络")
        }
    }

    override fun onCallStateChanged(core: Core, call: Call, state: Call.State, message: String) {
        if (call.dir != Call.Dir.Outgoing || (this.call != null && this.call != call)) return
        if (closing) return
        when (state) {
            Call.State.OutgoingRinging -> status("振铃中", false)
            Call.State.Connected, Call.State.StreamsRunning -> {
                handler.removeCallbacks(timeout)
                if (state == Call.State.StreamsRunning && recording != null && !recordAttempted) {
                    recordAttempted = true
                    call.startRecording()
                }
                status("通话中", true)
            }
            Call.State.Error -> end("呼叫失败 · ${call.errorInfo.protocolCode} ${call.reason}")
            Call.State.End -> end("通话已结束")
            else -> Unit
        }
    }

    fun mute(on: Boolean) { call?.microphoneMuted = on }
    fun speaker(on: Boolean): Boolean {
        val kind = if (on) AudioDevice.Type.Speaker else AudioDevice.Type.Earpiece
        val device = engine?.audioDevices?.firstOrNull { it.type == kind } ?: return false
        call?.outputAudioDevice = device
        return true
    }

    fun end(reason: String = "已挂断") {
        if (closing) return
        closing = true
        if (call?.state == Call.State.StreamsRunning) stopRecording()
        handler.removeCallbacks(timeout)
        // Never stop the native core from inside a call-state callback.
        handler.post {
            engine?.let {
                it.removeListener(this)
                it.terminateAllCalls()
            }
            call = null
            engine = null
            finished(reason)
        }
    }
}
