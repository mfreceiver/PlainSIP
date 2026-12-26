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
    private val timeout = Runnable { update(Registration.TIMEOUT,networkHelp()) }

    private fun networkHelp(): String {
        val needsAccess = android.os.Build.VERSION.SDK_INT >= 37 &&
            context.checkSelfPermission(android.Manifest.permission.ACCESS_LOCAL_NETWORK) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
        return context.getString(if (needsAccess) R.string.lan_help else R.string.network_help)
    }

    private fun failure(code: Int): String {
        if (code == 0) return networkHelp()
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
        handler.removeCallbacks(timeout)
        if (state == Registration.WAITING) handler.postDelayed(timeout,10000)
        changed(state, detail)
    }

    fun connect(s: Settings, refresh: Boolean = false): Core {
        engine?.let {
            if (current?.sameServer(s) == true && !refresh) return it
        }
        close()
        update(Registration.WAITING)
        try {
            val factory = Factory.instance()
            val core = factory.createCoreWithConfig(factory.createConfigFromString(""), context.applicationContext)
            engine = core
            current = s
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
            val remote = "${s.host}:${s.port}"
            if (s.password.isNotEmpty()) {
                core.addAuthInfo(factory.createAuthInfo(s.user,null,s.password,null,null,s.host))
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
            close()
            update(Registration.FAILED,context.getString(R.string.check_server))
            throw e
        }
    }

    override fun onAccountRegistrationStateChanged(core: Core, account: Account, state: RegistrationState, message: String) {
        if (core != engine) return
        when (state) {
            RegistrationState.Ok -> update(Registration.READY)
            RegistrationState.Progress, RegistrationState.Refreshing -> update(Registration.WAITING)
            RegistrationState.Failed -> update(Registration.FAILED,failure(account.errorInfo.protocolCode))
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
        val core = engine ?: return
        engine = null
        current = null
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
