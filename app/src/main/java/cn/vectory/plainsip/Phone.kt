package cn.vectory.plainsip

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.linphone.core.*

/** One outbound call on the foreground SIP account. */
class Phone(private val context: android.content.Context, private val session: SipSession, private val recording: java.io.File?,
            private val automatic: Boolean, private val routeChanged: () -> Unit,
            private val status: (String, Boolean) -> Unit,
            private val finished: (String, Boolean) -> Unit) : CoreListenerStub() {
    private var engine: Core? = null
    private var call: Call? = null
    private val handler = Handler(Looper.getMainLooper())
    private val timeout = Runnable { end(context.getString(R.string.call_timeout)) }
    private var closing = false
    private var recordAttempted = false
    private var connected = false
    private val tones = ArrayDeque<Char>()
    private var nextToneAt = 0L
    private val sendNextTone = object : Runnable {
        override fun run() {
            val active = call
            if (closing || active == null || active.state != Call.State.StreamsRunning) {
                clearTones()
                return
            }
            val digit = tones.removeFirstOrNull() ?: return
            if (runCatching { active.sendDtmf(digit) }.getOrNull() != 0) {
                clearTones()
                android.widget.Toast.makeText(context,R.string.tone_failed,android.widget.Toast.LENGTH_SHORT).show()
                return
            }
            // The SDK can silently discard overlapping RTP telephone events.
            nextToneAt = SystemClock.uptimeMillis() + 250L
            if (tones.isNotEmpty()) handler.postAtTime(this, nextToneAt)
        }
    }

    private fun clearTones() {
        handler.removeCallbacks(sendNextTone)
        tones.clear()
        nextToneAt = 0L
    }
    // In SDK 5.5.52 currentParams.isRecording can stay false during local WAV capture.
    @Suppress("DEPRECATION")
    val isRecording get() = call?.isRecording == true
    val streamsReady get() = call?.state == Call.State.StreamsRunning
    fun startRecording(): Boolean {
        if (recording == null || !streamsReady || closing) return false
        call?.startRecording()
        return isRecording
    }
    fun stopRecording() {
        if (isRecording) call?.stopRecording()
    }

    fun dial(s: Settings, number: String) {
        if (closing) return
        handler.postDelayed(timeout,35000)
        if (!session.isReady(s)) status(context.getString(R.string.waiting_to_call), false)
        try {
            session.prepareCall(s) { target ->
                if (!closing) when (target) {
                    is SipSession.CallTarget.Ready -> invite(target.core,target.remote,number)
                    is SipSession.CallTarget.Failed -> end(target.detail.ifBlank { context.getString(target.state.label) })
                }
            }
        } catch (_: Exception) {
            end(context.getString(R.string.dial_failed))
        }
    }

    private fun invite(core: Core, remote: String, number: String) {
        try {
            val factory = Factory.instance()
            engine = core
            core.addListener(this)
            val address = factory.createAddress("sip:$number@$remote;transport=udp")!!
            handler.removeCallbacks(timeout)
            handler.postDelayed(timeout,35000)
            val params = checkNotNull(core.createCallParams(null))
            if (recording != null) params.recordFile = recording.absolutePath
            call = checkNotNull(core.inviteAddressWithParams(address,params))
            status(context.getString(R.string.calling_progress), false)
        } catch (e: Exception) {
            end(context.getString(R.string.dial_failed))
        }
    }

    override fun onCallStateChanged(core: Core, call: Call, state: Call.State, message: String) {
        if (call.dir != Call.Dir.Outgoing || (this.call != null && this.call != call)) return
        if (closing) return
        if (state != Call.State.StreamsRunning) clearTones()
        when (state) {
            Call.State.OutgoingRinging -> status(context.getString(R.string.ringing), false)
            Call.State.Connected, Call.State.StreamsRunning -> {
                handler.removeCallbacks(timeout)
                connected = true
                if (state == Call.State.StreamsRunning && automatic && recording != null && !recordAttempted) {
                    recordAttempted = true
                    call.startRecording()
                }
                status(context.getString(R.string.in_call), true)
            }
            Call.State.Error -> end(context.getString(R.string.call_failed,call.errorInfo.protocolCode,call.reason))
            Call.State.End -> end(context.getString(R.string.ended))
            else -> if (connected) status(context.getString(R.string.in_call), true)
        }
    }

    override fun onAudioDeviceChanged(core: Core, audioDevice: AudioDevice) {
        if (!closing && core == engine) routeChanged()
    }

    fun mute(on: Boolean): Boolean {
        val active = call ?: return false
        if (closing) return false
        active.microphoneMuted = on
        return active.microphoneMuted == on
    }
    data class Output(val id: String, val label: String, val selected: Boolean, val iconRes: Int)

    private fun outputs(): List<AudioDevice> {
        val current = call?.outputAudioDevice?.id
        // Linphone can expose the same built-in output through multiple audio drivers.
        return engine?.extendedAudioDevices.orEmpty()
            .filter { it.hasCapability(AudioDevice.Capabilities.CapabilityPlay) }
            .sortedByDescending { it.id == current }
            .distinctBy {
                when (it.type) {
                    AudioDevice.Type.Speaker, AudioDevice.Type.Earpiece -> it.type.name
                    else -> it.id
                }
            }
    }

    fun audioOutputs(): List<Output> {
        val selected = call?.outputAudioDevice?.id
        return outputs().map { device ->
            val name = device.deviceName
            fun named(label: String) = if (name.isNullOrBlank()) label else "$label · $name"
            val label = when (device.type) {
                AudioDevice.Type.Speaker -> context.getString(R.string.speaker)
                AudioDevice.Type.Earpiece -> context.getString(R.string.earpiece_name)
                AudioDevice.Type.Bluetooth,AudioDevice.Type.BluetoothA2DP,AudioDevice.Type.HearingAid ->
                    named(context.getString(R.string.bluetooth))
                AudioDevice.Type.Headset,AudioDevice.Type.Headphones ->
                    named(context.getString(R.string.wired))
                else -> name.takeUnless { it.isBlank() } ?: device.id
            }
            val icon = when (device.type) {
                AudioDevice.Type.Speaker -> R.drawable.ic_speaker
                AudioDevice.Type.Bluetooth,AudioDevice.Type.BluetoothA2DP,AudioDevice.Type.HearingAid -> R.drawable.ic_bluetooth
                AudioDevice.Type.Headset,AudioDevice.Type.Headphones -> R.drawable.ic_headset
                else -> R.drawable.ic_earpiece
            }
            Output(device.id,label,device.id == selected,icon)
        }
    }

    val speakerEnabled get() = call?.outputAudioDevice?.type == AudioDevice.Type.Speaker
    val outputIconRes get() = audioOutputs().firstOrNull { it.selected }?.iconRes
        ?: if (speakerEnabled) R.drawable.ic_speaker else R.drawable.ic_earpiece

    fun sendDtmf(digit: Char): Boolean {
        val active = call ?: return false
        if (closing || active.state != Call.State.StreamsRunning || digit !in "0123456789*#") return false
        if (tones.size >= 32) return false
        tones.addLast(digit)
        if (tones.size == 1) handler.postAtTime(sendNextTone, maxOf(SystemClock.uptimeMillis(), nextToneAt))
        return true
    }

    fun refreshDevices() { engine?.reloadSoundDevices() }

    fun selectOutput(id: String): Boolean {
        val active = call ?: return false
        val output = outputs().find { it.id == id } ?: return false
        val input = engine?.extendedAudioDevices.orEmpty().filter {
            it.hasCapability(AudioDevice.Capabilities.CapabilityRecord)
        }
        val mic = input.find { it.id == id } ?: input.find {
            it.type == output.type && it.deviceName == output.deviceName
        } ?: input.find { it.type == AudioDevice.Type.Microphone }
        active.outputAudioDevice = output
        if (mic != null) active.inputAudioDevice = mic
        return true
    }

    fun end(reason: String? = null) {
        if (closing) return
        closing = true
        clearTones()
        session.cancelPendingCall()
        stopRecording()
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
