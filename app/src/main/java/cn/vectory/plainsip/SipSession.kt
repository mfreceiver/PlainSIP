package cn.vectory.plainsip

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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
    sealed interface CallTarget {
        data class Ready(val core: Core, val remote: String) : CallTarget
        data class Failed(val state: Registration, val detail: String) : CallTarget
    }
    private var waitingCall: ((CallTarget) -> Unit)? = null
    private var detail = ""
    private var refreshPosted = false
    private var wasOffline = false
    internal var callActive = false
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
        } else update(failureState,failure(code) + " · " + metadata(core))
    }

    private fun networkHelp(): String {
        val needsAccess = android.os.Build.VERSION.SDK_INT >= 37 &&
            context.checkSelfPermission(android.Manifest.permission.ACCESS_LOCAL_NETWORK) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
        return context.getString(if (needsAccess) R.string.lan_help else R.string.network_help)
    }

    private fun failure(code: Int): String {
        if (code <= 0) return networkHelp()
        if (code in listOf(401,403,407)) return context.getString(if (current?.password.isNullOrEmpty()) R.string.check_auth_empty else R.string.check_auth_vpn,code)
        val hint = when (code) {
            404 -> context.getString(R.string.unknown_account)
            408,504 -> networkHelp()
            423 -> context.getString(R.string.expiry_short)
            in 500..599 -> context.getString(R.string.busy_server)
            else -> context.getString(R.string.other_error)
        }
        return context.getString(R.string.sip_error,code,hint)
    }

    private fun metadata(core: Core): String {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val vpn = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        return context.getString(R.string.diag_meta,
            if (onBackup) "backup" else "primary",
            context.getString(if (vpn) R.string.diag_vpn else R.string.diag_no_vpn),
            core.transportsUsed.udpPort, if (core.isIpv6Enabled) "on" else "off")
    }

    fun isReady(s: Settings) = state == Registration.READY && current?.sameServer(s) == true && engine != null

    private fun update(state: Registration, detail: String = "") {
        if (state != Registration.WAITING) handler.removeCallbacks(timeout)
        else if (this.state != Registration.WAITING) handler.postDelayed(timeout,if (onBackup) 10_000L else 5_000L)
        this.state = state
        this.detail = detail
        val info = if (onBackup) context.getString(R.string.via_backup) else ""
        changed(state,listOf(info,detail).filter { it.isNotEmpty() }.joinToString(" · "))
        if (state != Registration.WAITING && state != Registration.IDLE) deliverCall()
    }

    fun connect(s: Settings, refresh: Boolean = false): Core {
        engine?.let {
            if (current?.sameServer(s) == true && !refresh &&
                state in listOf(Registration.READY, Registration.WAITING, Registration.OFFLINE)) return it
        }
        return start(s,s.primary)
    }

    fun prepareCall(s: Settings, ready: (CallTarget) -> Unit) {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val online = connectivity.activeNetwork != null
        if (!online) {
            waitingCall = ready
            update(Registration.OFFLINE, context.getString(R.string.offline_help))
            return
        }
        if (isReady(s)) {
            ready(CallTarget.Ready(engine!!,active!!.address))
            return
        }
        waitingCall = ready
        try {
            connect(s, refresh = current?.sameServer(s) == true && state == Registration.OFFLINE)
            if (state != Registration.WAITING && state != Registration.IDLE) deliverCall()
        } catch (_: Exception) {
            deliverCall()
        }
    }

    private fun deliverCall() {
        val callback = waitingCall ?: return
        val target = if (state == Registration.READY && engine != null && active != null)
            CallTarget.Ready(engine!!,active!!.address)
        else CallTarget.Failed(state,detail)
        waitingCall = null
        callback(target)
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
            check(core.setTransports(factory.createTransports().apply {
                udpPort = -1
                tcpPort = 0
                tlsPort = 0
            }) == 0)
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
        if (core != engine) return
        if (!reachable) {
            wasOffline = true
            update(Registration.OFFLINE,context.getString(R.string.offline_help))
        } else if (wasOffline && state != Registration.READY && !callActive && core.callsNb == 0 && !refreshPosted) {
            wasOffline = false
            refreshPosted = true
            handler.post {
                refreshPosted = false
                val settings = current
                if (core == engine && settings != null && state != Registration.READY && !callActive && core.callsNb == 0) {
                    try { connect(settings, refresh = true) } catch (_: Exception) { }
                }
            }
        }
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
        val core = engine
        engine = null
        if (core == null) {
            if (state != Registration.IDLE) update(Registration.IDLE)
            return
        }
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
