package cn.vectory.plainsip

import android.os.Handler
import android.os.Looper
import org.linphone.core.*

/** One outbound call on the foreground SIP account. */
class Phone(private val context: android.content.Context, private val session: SipSession, private val recording: java.io.File?,
            private val routeChanged: () -> Unit,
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
        handler.postDelayed(timeout,35000)
        try {
            session.prepareCall(s) { core,remote ->
                if (core == null) end(context.getString(R.string.dial_failed))
                else if (!closing) invite(core,remote,number)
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

    override fun onAudioDeviceChanged(core: Core, audioDevice: AudioDevice) {
        if (!closing && core == engine) routeChanged()
    }

    fun mute(on: Boolean) { call?.microphoneMuted = on }
    data class Output(val id: String, val label: String, val selected: Boolean)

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
            val label = when (device.type) {
                AudioDevice.Type.Speaker -> context.getString(R.string.speaker)
                AudioDevice.Type.Earpiece -> context.getString(R.string.earpiece_name)
                AudioDevice.Type.Bluetooth,AudioDevice.Type.BluetoothA2DP,AudioDevice.Type.HearingAid ->
                    context.getString(R.string.bluetooth) + " · " + device.deviceName
                AudioDevice.Type.Headset,AudioDevice.Type.Headphones ->
                    context.getString(R.string.wired) + " · " + device.deviceName
                else -> device.deviceName.ifBlank { device.id }
            }
            Output(device.id,label,device.id == selected)
        }
    }

    fun speakerEnabled() = call?.outputAudioDevice?.type == AudioDevice.Type.Speaker

    fun toggleSpeaker(): Boolean {
        val type = if (speakerEnabled()) AudioDevice.Type.Earpiece else AudioDevice.Type.Speaker
        val device = outputs().find { it.type == type } ?: return false
        return selectOutput(device.id)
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
        session.cancelPendingCall()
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
