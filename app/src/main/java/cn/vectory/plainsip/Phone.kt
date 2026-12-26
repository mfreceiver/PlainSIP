package cn.vectory.plainsip

import android.os.Handler
import android.os.Looper
import org.linphone.core.*

/** One outbound call on the foreground SIP account. */
class Phone(private val context: android.content.Context, private val session: SipSession, private val recording: java.io.File?,
            private val status: (String, Boolean) -> Unit,
            private val finished: (String, Boolean) -> Unit) : CoreListenerStub() {
    private var engine: Core? = null
    private var call: Call? = null
    private val handler = Handler(Looper.getMainLooper())
    private val timeout = Runnable { end(context.getString(R.string.call_timeout)) }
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
            end(context.getString(R.string.dial_failed))
        }
    }

    override fun onCallStateChanged(core: Core, call: Call, state: Call.State, message: String) {
        if (call.dir != Call.Dir.Outgoing || (this.call != null && this.call != call)) return
        if (closing) return
        when (state) {
            Call.State.OutgoingRinging -> status(context.getString(R.string.ringing), false)
            Call.State.Connected, Call.State.StreamsRunning -> {
                handler.removeCallbacks(timeout)
                if (state == Call.State.StreamsRunning && recording != null && !recordAttempted) {
                    recordAttempted = true
                    call.startRecording()
                }
                status(context.getString(R.string.in_call), true)
            }
            Call.State.Error -> end(context.getString(R.string.call_failed,call.errorInfo.protocolCode,call.reason))
            Call.State.End -> end(context.getString(R.string.ended))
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

    fun end(reason: String? = null) {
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
            finished(reason ?: context.getString(R.string.hung_up),reason == null)
        }
    }
}
