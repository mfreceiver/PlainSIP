package cn.vectory.plainsip

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.Handler
import android.os.Looper

enum class EndpointRole { PRIMARY, BACKUP }

data class RegistrationSnapshot(
    val state: Registration,
    val detail: String = "",
    val activeEndpoint: EndpointRole? = null,
    val connectedAt: Long? = null,
    val connectedWallTime: Long? = null,
    val lastFailureWallTime: Long? = null,
    val lastFailureCode: Int? = null,
    val lastLatencyMs: Long? = null,
    val retryAttempt: Int = 0,
    val nextRetryAt: Long? = null,
    val retryDeadlineAt: Long? = null,
    val retryExhausted: Boolean = false,
    val failoverCount: Int = 0,
    val failureCount: Int = 0,
    val reconnectCount: Int = 0,
    val testing: Boolean = false
) { val onBackup get() = activeEndpoint == EndpointRole.BACKUP }

internal fun RegistrationSnapshot.canRetry(configured: Boolean) =
    configured && !testing && when (state) {
        Registration.IDLE, Registration.FAILED, Registration.TIMEOUT, Registration.OFFLINE -> true
        Registration.READY, Registration.WAITING -> false
    }

object SipRuntime {
    private var instance: SipSession? = null
    private var controller: CallController? = null
    private fun calls(context: Context): CallController = controller ?: CallController(context.applicationContext).also { controller = it; it.setUiVisible(uiVisible) }
    internal fun currentCall(): CallUi? = controller?.currentCall()
    internal fun observeCall(listener: (CallUi?) -> Unit): () -> Unit {
        callObservers.add(listener)
        listener(currentCall())
        return { callObservers.remove(listener) }
    }
    internal fun observeCallEnded(listener: (String, Boolean, Boolean) -> Unit): () -> Unit {
        endedObservers.add(listener)
        return { endedObservers.remove(listener) }
    }
    private val callObservers = mutableSetOf<(CallUi?) -> Unit>()
    private val endedObservers = mutableSetOf<(String, Boolean, Boolean) -> Unit>()
    internal fun publishCall(call: CallUi?) { callObservers.toList().forEach { it(call) } }
    private var pendingClearDigits = false
    internal fun publishCallEnded(reason: String, fromPad: Boolean, connected: Boolean) {
        if (fromPad && connected) pendingClearDigits = true
        endedObservers.toList().forEach { it(reason, fromPad, connected) }
    }
    internal fun consumeClearDigits(): Boolean {
        val clear = pendingClearDigits
        pendingClearDigits = false
        return clear
    }
    internal fun dial(context: Context, settings: Settings, number: String, title: String, fromPad: Boolean) = calls(context).dial(settings, number, title, fromPad)
    internal fun answer(id: String) = controller?.answer(id) == true
    internal fun decline(id: String) = controller?.decline(id) == true
    internal fun hangup(id: String) = controller?.hangup(id) == true
    internal fun phone(id: String) = controller?.phone(id)
    internal fun setMuted(id: String, muted: Boolean) = controller?.setMuted(id, muted) == true
    internal fun toggleRecording(id: String) = controller?.toggleRecording(id) == true
    internal fun updateNote(id: String, note: String) { controller?.updateNote(id, note) }
    internal fun hideOverlay() { controller?.hideOverlay() }
    private var current = RegistrationSnapshot(Registration.IDLE)
    private val listeners = mutableSetOf<(RegistrationSnapshot) -> Unit>()
    private var uiVisible = false
    private var serviceActive = false
    private var callActive = false
    private var deferred: Pair<Settings, Boolean>? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var wasOffline = false
    private val handler = Handler(Looper.getMainLooper())
    var testing = false
        private set
    private val keepCore get() = uiVisible || serviceActive || callActive

    fun session(context: Context): SipSession {
        instance?.let { return it }
        val app = context.applicationContext
        return SipSession(app) { state, detail ->
            current = instance?.snapshot(state, detail) ?: RegistrationSnapshot(state, detail)
            listeners.toList().forEach { it(current) }
        }.also {
            it.callActive = callActive
            instance = it
            it.onIncomingCall = { core, call -> calls(app).handleIncoming(core, call) }
        }
    }

    fun observe(context: Context, listener: (RegistrationSnapshot) -> Unit): () -> Unit {
        session(context)
        listeners.add(listener)
        listener(current)
        return { listeners.remove(listener) }
    }
    fun snapshot() = current

    private fun updateNetwork(context: Context) {
        val appContext = context.applicationContext
        val manager = appContext.getSystemService(ConnectivityManager::class.java)
        if (keepCore && networkCallback == null) {
            wasOffline = manager.activeNetwork == null
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onLost(network: Network) { handler.post { if (networkCallback === this && manager.activeNetwork == null) wasOffline = true } }
                override fun onAvailable(network: Network) { handler.post {
                    if (networkCallback === this && wasOffline) {
                        wasOffline = false
                        instance?.networkAvailable()
                    }
                } }
            }
            try { manager.registerDefaultNetworkCallback(callback); networkCallback = callback } catch (_: Exception) { }
        } else if (!keepCore) {
            val oldCallback = networkCallback
            networkCallback = null
            if (oldCallback != null) {
                try { manager.unregisterNetworkCallback(oldCallback) } catch (_: Exception) { }
            }
        }
    }
    private fun releaseIfUnused(context: Context) {
        updateNetwork(context)
        if (!keepCore) { deferred = null; instance?.close() }
    }
    fun setUiVisible(context: Context, visible: Boolean) { uiVisible = visible; controller?.setUiVisible(visible); releaseIfUnused(context) }
    fun setServiceActive(context: Context, active: Boolean) { serviceActive = active; releaseIfUnused(context) }
    fun setCallActive(context: Context, active: Boolean) {
        callActive = active
        instance?.callActive = active
        if (active) instance?.suspendRetries() else {
            val pending = deferred
            deferred = null
            if (pending != null && keepCore && !testing) reconcile(context, pending.first, pending.second)
            else instance?.resumeRetries()
        }
        releaseIfUnused(context)
    }
    fun reconcile(context: Context, settings: Settings, refresh: Boolean = false) {
        if (testing || !keepCore) return
        if (callActive) { deferred = settings to (deferred?.second == true || refresh); return }
        if (settings.error() != null) { instance?.close(); return }
        try { session(context).connect(settings, refresh) } catch (_: Exception) { }
    }
    fun startTest(context: Context, draft: Settings) {
        if (callActive) return
        val wasTesting = testing
        testing = true
        if (!wasTesting) session(context).beginTest()
        try { session(context).connect(draft, refresh = true) } catch (_: Exception) { }
    }
    fun endTest(context: Context, saved: Settings?) {
        if (!testing) return
        testing = false
        instance?.endTest()
        if (keepCore && saved != null && saved.error() == null) {
            reconcile(context, saved)
            instance?.resumeRetries()
        }
        else if (!callActive) instance?.close()
    }
}
