package cn.vectory.plainsip

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.linphone.core.Call
import org.linphone.core.Core
import org.linphone.core.Reason
import java.io.File

internal interface CallHandle {
    val isClosing: Boolean
    val isRecording: Boolean
    val streamsReady: Boolean
    fun owns(candidate: Call): Boolean
    fun attachIncoming(core: Core, incoming: Call)
    fun dial(s: Settings, number: String)
    fun accept(audioFile: File?): Boolean
    fun decline(reason: Reason = Reason.Declined): Boolean
    fun mute(on: Boolean): Boolean
    fun startRecording(): Boolean
    fun stopRecording()
    fun end(reason: String? = null)
    fun asPhone(): Phone? = null
}

internal interface CallGateway {
    val isTesting: Boolean
    val automaticRecording: Boolean
    val hasMicPermission: Boolean
    fun elapsedRealtime(): Long
    fun text(resId: Int): String
    fun beginHistory(title: String, number: String, direction: String, result: String): Entry
    fun saveHistory(entry: Entry, sync: Boolean = false)
    fun capture(entry: Entry): File?
    fun finishCapture(file: File, done: (Boolean) -> Unit)
    fun aacFailed()
    fun resolveIncoming(call: Call): Pair<CallerIdentity, Settings>
    fun createPhone(
        file: File?,
        automatic: Boolean,
        routeChanged: () -> Unit,
        status: (String, Boolean) -> Unit,
        finished: (String, Boolean) -> Unit
    ): CallHandle
    fun beginService(id: String, phone: CallHandle, ready: (Boolean) -> Unit)
    fun updateService(id: String, message: String, connected: Boolean, recording: Boolean)
    fun finishService(id: String)
    fun renderOverlay(call: CallUi?, uiVisible: Boolean)
    fun hideOverlay()
    fun publishCall(call: CallUi?)
    fun setCallActive(active: Boolean)
    fun publishCallEnded(reason: String, fromPad: Boolean, connected: Boolean)
    fun showIncoming(call: CallUi)
    fun cancelIncoming(id: String)
}

private class AndroidCallGateway(private val context: Context) : CallGateway {
    private val history = History(context)
    private val overlay = CallOverlay(context)
    private val handler = Handler(Looper.getMainLooper())
    override val isTesting get() = SipRuntime.testing
    override val automaticRecording get() = history.automatic
    override val hasMicPermission get() = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    override fun elapsedRealtime() = SystemClock.elapsedRealtime()
    override fun text(resId: Int) = context.getString(resId)
    override fun beginHistory(title: String, number: String, direction: String, result: String) =
        history.begin(title, number, false, direction = direction, result = result)
    override fun saveHistory(entry: Entry, sync: Boolean) = history.save(entry, sync)
    override fun capture(entry: Entry) = history.capture(entry)
    override fun finishCapture(file: File, done: (Boolean) -> Unit) = history.finishCapture(file, done)
    override fun aacFailed() {
        handler.post { android.widget.Toast.makeText(context, R.string.aac_failed, android.widget.Toast.LENGTH_SHORT).show() }
    }
    override fun resolveIncoming(call: Call): Pair<CallerIdentity, Settings> {
        val store = Store(context)
        val settings = store.read()
        val identity = resolveCaller(call.remoteAddress.username, call.remoteAddress.displayName,
            store.contacts(), settings, context.getString(R.string.unknown_caller))
        return identity to settings
    }
    override fun createPhone(
        file: File?,
        automatic: Boolean,
        routeChanged: () -> Unit,
        status: (String, Boolean) -> Unit,
        finished: (String, Boolean) -> Unit
    ): CallHandle = Phone(context, SipRuntime.session(context), file, automatic, routeChanged, status, finished)
    override fun beginService(id: String, phone: CallHandle, ready: (Boolean) -> Unit) {
        val actual = phone.asPhone() ?: run { ready(false); return }
        CallService.begin(context, id, actual, ready)
    }
    override fun updateService(id: String, message: String, connected: Boolean, recording: Boolean) =
        CallService.update(context, id, message, connected, recording)
    override fun finishService(id: String) = CallService.finish(context, id)
    override fun renderOverlay(call: CallUi?, uiVisible: Boolean) = overlay.render(call, uiVisible)
    override fun hideOverlay() = overlay.hide()
    override fun publishCall(call: CallUi?) = SipRuntime.publishCall(call)
    override fun setCallActive(active: Boolean) = SipRuntime.setCallActive(context, active)
    override fun publishCallEnded(reason: String, fromPad: Boolean, connected: Boolean) =
        SipRuntime.publishCallEnded(reason, fromPad, connected)
    override fun showIncoming(call: CallUi) { IncomingNotification.show(context, call) }
    override fun cancelIncoming(id: String) = IncomingNotification.cancel(context, id)
}

/** Owns the call independently of the activity. All callbacks run on the main thread. */
internal class CallController(private val gateway: CallGateway) {
    constructor(context: Context) : this(AndroidCallGateway(context))

    private var uiVisible = false
    private var current: CallUi? = null
    private var activePhone: CallHandle? = null
    private var audio: File? = null
    private var captureFinished = false
    private var serviceStarted = false
    private var declined = false
    private var localHangup = false
    private var recorded = false
    private var recordingExpected = false
    private var recordingFailed = false
    private var finishing = false

    fun currentCall() = current
    fun phone(id: String): Phone? = activePhone.takeIf { current?.id == id }?.asPhone()
    fun setUiVisible(visible: Boolean) { uiVisible = visible; gateway.renderOverlay(current, visible) }
    fun hideOverlay() = gateway.hideOverlay()

    private fun publish(value: CallUi?) {
        current = value
        gateway.renderOverlay(value, uiVisible)
        gateway.publishCall(value)
        if (value != null && serviceStarted)
            gateway.updateService(value.id, value.status, value.connectedAt != 0L, value.recording)
    }

    private fun makePhone(file: File?): CallHandle = gateway.createPhone(file, gateway.automaticRecording,
        { refresh() }, { message, connected ->
            val old = current
            if (old != null && !finishing) {
                val p = activePhone
                val firstConnect = connected && old.connectedAt == 0L
                val at = if (firstConnect) gateway.elapsedRealtime() else old.connectedAt
                val entry = if (firstConnect) old.entry.copy(result = "connected").also { gateway.saveHistory(it, sync = true) } else old.entry
                val isRecording = p?.isRecording == true
                recorded = recorded || isRecording
                publish(old.copy(entry = entry, phase = if (connected) CallPhase.CONNECTED else old.phase,
                    status = message, connectedAt = at, streamsReady = p?.streamsReady == true,
                    recording = isRecording, canRecord = p?.streamsReady == true && audio != null && !captureFinished))
            }
        }, { reason, cancelled -> finish(reason, cancelled) })

    private fun refresh() {
        val c = current ?: return
        val p = activePhone ?: return
        val recording = p.isRecording
        recorded = recorded || recording
        publish(c.copy(streamsReady = p.streamsReady, recording = recording,
            canRecord = p.streamsReady && audio != null && !captureFinished))
    }

    private fun reset() {
        audio = null; captureFinished = false; serviceStarted = false; declined = false
        localHangup = false; recorded = false; recordingExpected = false; recordingFailed = false; finishing = false
    }

    fun dial(settings: Settings, number: String, title: String, fromPad: Boolean): Boolean {
        if (current != null || gateway.isTesting) return false
        reset()
        val entry = gateway.beginHistory(title, number, direction = "outgoing", result = "interrupted")
        audio = gateway.capture(entry)
        recordingExpected = gateway.automaticRecording
        recordingFailed = recordingExpected && audio == null
        val p = makePhone(audio)
        activePhone = p
        gateway.setCallActive(true)
        publish(CallUi(entry, CallPhase.DIALING, gateway.text(R.string.calling_progress),
            "${settings.serverLabel}   ·   ${settings.user}", fromPad = fromPad))
        startService(entry.id, p) { ok ->
            if (current?.id != entry.id || finishing) return@startService
            if (ok) p.dial(settings, number) else p.end(gateway.text(R.string.service_failed))
        }
        return true
    }

    fun handleIncoming(core: Core, call: Call) {
        if (activePhone?.owns(call) == true) return
        if (current != null || gateway.isTesting) { call.decline(Reason.Busy); return }
        val (identity, settings) = gateway.resolveIncoming(call)
        startIncoming(identity, settings) { phone -> phone.attachIncoming(core, call) }
    }

    internal fun startIncoming(identity: CallerIdentity, settings: Settings, attach: (CallHandle) -> Unit): Boolean {
        if (current != null || gateway.isTesting) return false
        reset()
        val entry = gateway.beginHistory(identity.title, identity.number, direction = "incoming", result = "missed")
        activePhone = makePhone(null).also(attach)
        gateway.setCallActive(true)
        val value = CallUi(entry, CallPhase.RINGING, gateway.text(R.string.incoming_call),
            "${settings.serverLabel}   ·   ${settings.user}")
        publish(value)
        gateway.showIncoming(value)
        return true
    }

    private fun startService(id: String, phone: CallHandle, ready: (Boolean) -> Unit) {
        serviceStarted = true
        try { gateway.beginService(id, phone) { ready(it) } }
        catch (_: Exception) { ready(false) }
    }

    fun answer(id: String): Boolean {
        val c = current ?: return false
        if (c.id != id || c.phase != CallPhase.RINGING || finishing || !gateway.hasMicPermission) return false
        val p = activePhone ?: return false
        if (p.isClosing) return false
        publish(c.copy(phase = CallPhase.ANSWERING, status = gateway.text(R.string.answering)))
        gateway.cancelIncoming(id)
        audio = gateway.capture(c.entry)
        captureFinished = false
        recordingExpected = gateway.automaticRecording
        recordingFailed = recordingExpected && audio == null
        startService(id, p) { ok ->
            val now = current
            if (now?.id != id || now.phase != CallPhase.ANSWERING || finishing || p.isClosing) return@startService
            val accepted = ok && p.accept(audio)
            if (p.isClosing || current?.id != id || finishing) return@startService
            if (!accepted) {
                gateway.finishService(id)
                serviceStarted = false
                finishCapture()
                audio = null
                val ringing = now.copy(phase = CallPhase.RINGING, status = gateway.text(R.string.answer_failed))
                publish(ringing)
                gateway.showIncoming(ringing)
            }
        }
        return true
    }

    fun decline(id: String): Boolean {
        val c = current ?: return false
        if (c.id != id || c.phase != CallPhase.RINGING || finishing) return false
        val p = activePhone
        if (p != null) {
            if (p.isClosing || !p.decline(Reason.Declined)) return false
            declined = true
            publish(c.copy(phase = CallPhase.ENDING))
            gateway.cancelIncoming(id)
            return true
        }
        declined = true
        publish(c.copy(phase = CallPhase.ENDING))
        gateway.cancelIncoming(id)
        finish(gateway.text(R.string.declined), false)
        return true
    }

    fun hangup(id: String): Boolean {
        val c = current ?: return false
        if (c.id != id || finishing || c.phase == CallPhase.ENDING) return false
        if (c.phase == CallPhase.RINGING) return decline(id)
        localHangup = true
        publish(c.copy(phase = CallPhase.ENDING))
        activePhone?.end() ?: finish(gateway.text(R.string.hung_up), true)
        return true
    }

    fun setMuted(id: String, muted: Boolean): Boolean {
        val c = current ?: return false
        if (c.id != id || c.phase != CallPhase.CONNECTED || activePhone?.mute(muted) != true) return false
        publish(c.copy(muted = muted)); return true
    }

    fun toggleRecording(id: String): Boolean {
        val c = current ?: return false
        val p = activePhone.takeIf { c.id == id } ?: return false
        if (p.isRecording) {
            p.stopRecording(); finishCapture()
            publish(c.copy(recording = false, canRecord = false, recordingStopped = true))
            return true
        }
        if (captureFinished || !p.startRecording()) return false
        recorded = true; recordingExpected = true
        publish(c.copy(recording = true)); return true
    }

    fun updateNote(id: String, note: String) {
        val c = current ?: return
        if (c.id != id) return
        val updated = c.copy(entry = c.entry.copy(note = note))
        gateway.saveHistory(updated.entry); publish(updated)
    }

    private fun finishCapture() {
        val file = audio ?: return
        if (captureFinished) return
        captureFinished = true
        if (recordingExpected && file.length() <= 44) recordingFailed = true
        gateway.finishCapture(file) { ok ->
            if (!ok) gateway.aacFailed()
        }
    }

    private fun finish(reason: String, cancelled: Boolean) {
        val c = current ?: return
        if (finishing) return
        finishing = true
        gateway.cancelIncoming(c.id)
        if (serviceStarted) gateway.finishService(c.id)
        activePhone?.stopRecording()
        finishCapture()
        val connected = c.connectedAt != 0L
        val result = when {
            connected -> "connected"
            declined -> "declined"
            c.entry.direction == "incoming" -> "missed"
            localHangup || cancelled -> "cancelled"
            else -> "unanswered"
        }
        val seconds = if (connected) (gateway.elapsedRealtime() - c.connectedAt) / 1000 else 0L
        gateway.saveHistory(c.entry.copy(seconds = seconds, result = result))
        val message = if (connected && recordingExpected && (recordingFailed || !recorded))
            "$reason · ${gateway.text(R.string.recording_not_saved)}" else reason
        activePhone = null
        publish(null)
        gateway.setCallActive(false)
        gateway.publishCallEnded(message, c.fromPad, connected)
    }
}
