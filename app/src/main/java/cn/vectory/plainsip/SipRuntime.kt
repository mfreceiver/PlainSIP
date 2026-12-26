package cn.vectory.plainsip

import android.content.Context

/** Process-wide owner of the registration core. All methods run on the main thread. */
data class RegistrationSnapshot(val state: Registration, val detail: String, val onBackup: Boolean)

object SipRuntime {
    private var instance: SipSession? = null
    private var current = RegistrationSnapshot(Registration.IDLE, "", false)
    private val listeners = mutableSetOf<(RegistrationSnapshot) -> Unit>()
    private var uiVisible = false
    private var serviceActive = false
    private var callActive = false
    private var deferred: Pair<Settings, Boolean>? = null
    var testing = false
        private set
    private val keepCore get() = uiVisible || serviceActive || callActive

    fun session(context: Context): SipSession = instance ?: SipSession(context.applicationContext) { state, detail ->
        current = RegistrationSnapshot(state, detail, instance?.onBackup == true)
        listeners.toList().forEach { it(current) }
    }.also { it.callActive = callActive; instance = it }

    fun observe(context: Context, listener: (RegistrationSnapshot) -> Unit): () -> Unit {
        session(context)
        listeners.add(listener)
        listener(current)
        return { listeners.remove(listener) }
    }

    fun snapshot() = current

    private fun releaseIfUnused() {
        if (!keepCore) {
            deferred = null
            instance?.close()
        }
    }
    fun setUiVisible(context: Context, visible: Boolean) { uiVisible = visible; releaseIfUnused() }
    fun setServiceActive(context: Context, active: Boolean) { serviceActive = active; releaseIfUnused() }
    fun setCallActive(context: Context, active: Boolean) {
        callActive = active
        instance?.callActive = active
        if (!active) {
            val pending = deferred
            deferred = null
            if (pending != null && keepCore && !testing) reconcile(context, pending.first, pending.second)
        }
        releaseIfUnused()
    }

    fun reconcile(context: Context, settings: Settings, refresh: Boolean = false) {
        if (testing || !keepCore) return
        if (callActive) {
            deferred = settings to (deferred?.second == true || refresh)
            return
        }
        if (settings.error() != null) { instance?.close(); return }
        try { session(context).connect(settings, refresh) } catch (_: Exception) { }
    }

    fun startTest(context: Context, draft: Settings) {
        if (callActive) return
        testing = true
        try { session(context).connect(draft, refresh = true) } catch (_: Exception) { }
    }

    fun endTest(context: Context, saved: Settings?) {
        if (!testing) return
        testing = false
        if (keepCore && saved != null && saved.error() == null) reconcile(context, saved, refresh = true)
        else if (!callActive) instance?.close()
    }
}
