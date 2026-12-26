package cn.vectory.plainsip

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.linphone.core.*

enum class Registration(val label: Int) {
    IDLE(R.string.idle), WAITING(R.string.waiting), READY(R.string.ready), FAILED(R.string.failed), TIMEOUT(R.string.timeout), OFFLINE(R.string.offline)
}

/** A single in-memory SIP account shared by the foreground UI and any active call. */
class SipSession(private val context: Context, val changed: (Registration,String) -> Unit) : CoreListenerStub() {
    private var engine: Core? = null
    private var current: Settings? = null
    private val handler = Handler(Looper.getMainLooper())
    private var active: Endpoint? = null
    val onBackup get() = active != null && active != current?.primary
    private var state = Registration.IDLE
    private var waitingCall: ((Core?,String) -> Unit)? = null
    private val timeout = Runnable { failed(0,Registration.TIMEOUT) }

    // Stop the old core outside its callback. Never move an INVITE or a live call.
    private fun failed(code: Int, failureState: Registration = Registration.FAILED) {
        val settings = current ?: return
        val core = engine ?: return
        val backup = settings.backup
        if (backup != null && active == settings.primary && backup != active &&
            connectionFailure(code) && core.callsNb == 0) {
            handler.removeCallbacks(timeout)
            state = Registration.WAITING
            handler.post {
                if (core != engine || state != Registration.WAITING || core.callsNb != 0) return@post
                try {
                    start(settings,backup)
                } catch (_: Exception) {
                    // start() has already reported the failure and released the core.
                }
            }
        } else update(failureState,failure(code))
    }

    private fun networkHelp(): String {
        val needsAccess = android.os.Build.VERSION.SDK_INT >= 37 &&
            context.checkSelfPermission(android.Manifest.permission.ACCESS_LOCAL_NETWORK) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
        return context.getString(if (needsAccess) R.string.lan_help else R.string.network_help)
    }

    private fun failure(code: Int): String {
        if (code <= 0) return networkHelp()
        if (code in listOf(401,403,407)) return context.getString(R.string.check_auth,code)
        val hint = when (code) {
            404 -> context.getString(R.string.unknown_account)
            408,504 -> networkHelp()
            423 -> context.getString(R.string.expiry_short)
            in 500..599 -> context.getString(R.string.busy_server)
            else -> context.getString(R.string.other_error)
        }
        return context.getString(R.string.sip_error,code,hint)
    }

    private fun update(state: Registration, detail: String = "") {
        if (state != Registration.WAITING) handler.removeCallbacks(timeout)
        else if (this.state != Registration.WAITING) handler.postDelayed(timeout,if (onBackup) 10_000L else 5_000L)
        this.state = state
        val info = if (onBackup) context.getString(R.string.via_backup) else ""
        changed(state,listOf(info,detail).filter { it.isNotEmpty() }.joinToString(" · "))
        if (state != Registration.WAITING && state != Registration.IDLE) deliverCall()
    }

    fun connect(s: Settings, refresh: Boolean = false): Core {
        engine?.let {
            if (current?.sameServer(s) == true && !refresh) return it
        }
        return start(s,s.primary)
    }

    fun prepareCall(s: Settings, ready: (Core?,String) -> Unit) {
        val core = connect(s)
        // Preserve immediate dialing for a single address. With two, wait for registration
        // so a cold widget launch cannot send an INVITE to the wrong address.
        if (s.backup == null) {
            ready(core,s.primary.address)
            return
        }
        waitingCall = ready
        if (state != Registration.WAITING) deliverCall()
    }

    private fun deliverCall() {
        val ready = waitingCall ?: return
        waitingCall = null
        ready(engine.takeIf { state == Registration.READY },active?.address.orEmpty())
    }

    fun cancelPendingCall() { waitingCall = null }

    private fun start(s: Settings, endpoint: Endpoint): Core {
        stopCore()
        current = s
        active = endpoint
        update(Registration.WAITING)
        try {
            val factory = Factory.instance()
            val core = factory.createCoreWithConfig(factory.createConfigFromString(""), context.applicationContext)
            engine = core
            core.isDatabaseEnabled = false
            core.isPushNotificationEnabled = false
            core.isVideoCaptureEnabled = false
            core.isVideoDisplayEnabled = false
            core.maxCalls = 1
            core.setTransports(factory.createTransports().apply {
                udpPort = -1
                tcpPort = 0
                tlsPort = 0
            })
            val remote = endpoint.address
            if (s.password.isNotEmpty()) {
                core.addAuthInfo(factory.createAuthInfo(s.user,null,s.password,null,null,endpoint.host))
            }
            val params = core.createAccountParams()
            check(params.setIdentityAddress(factory.createAddress("sip:${s.user}@$remote")!!) == 0)
            check(params.setServerAddress(factory.createAddress("sip:$remote;transport=udp")!!) == 0)
            params.isRegisterEnabled = true
            params.isUnregisterAtStopEnabled = true
            params.expires = 120
            val account = core.createAccount(params)
            check(core.addAccount(account) == 0)
            core.defaultAccount = account
            core.addListener(this)
            check(core.start() == 0)
            core.audioPayloadTypes.forEach { it.enable(it.mimeType in listOf("PCMU","PCMA")) }
            return core
        } catch (e: Exception) {
            stopCore()
            update(Registration.FAILED,context.getString(R.string.check_server))
            throw e
        }
    }

    override fun onAccountRegistrationStateChanged(core: Core, account: Account, state: RegistrationState, message: String) {
        if (core != engine) return
        when (state) {
            RegistrationState.Ok -> update(Registration.READY)
            RegistrationState.Progress, RegistrationState.Refreshing -> update(Registration.WAITING)
            RegistrationState.Failed -> failed(account.errorInfo.protocolCode)
            else -> update(Registration.IDLE)
        }
    }

    override fun onNetworkReachable(core: Core, reachable: Boolean) {
        if (core == engine && !reachable) update(Registration.OFFLINE,context.getString(R.string.offline_help))
    }

    override fun onCallStateChanged(core: Core, call: Call, state: Call.State, message: String) {
        if (state == Call.State.IncomingReceived) call.decline(Reason.Busy)
    }

    fun close() {
        cancelPendingCall()
        stopCore()
    }

    private fun stopCore() {
        handler.removeCallbacks(timeout)
        current = null
        active = null
        val core = engine ?: return
        engine = null
        core.removeListener(this)
        core.defaultAccount?.let { account ->
            val params = account.params.clone()
            params.isRegisterEnabled = false
            account.setParams(params)
            core.iterate()
        }
        core.stop()
        update(Registration.IDLE)
    }
}
