package cn.vectory.plainsip

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.linphone.core.*

enum class Registration(val label: Int) {
    IDLE(R.string.idle), WAITING(R.string.waiting), READY(R.string.ready), FAILED(R.string.failed), TIMEOUT(R.string.timeout), OFFLINE(R.string.offline)
}

/** A single in-memory SIP account shared by the foreground UI and any active call. */
class SipSession(context: Context, val changed: (Registration,String) -> Unit) : CoreListenerStub() {
    private val appContext = context.applicationContext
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
    internal var onIncomingCall: ((Core, Call) -> Unit)? = null
    internal var testing = false
    private var measuredServer: Settings? = null
    private var metrics = RegistrationSnapshot(Registration.IDLE)
    private var attemptStarted = 0L
    private var everConnected = false
    private var generation = 0
    private var retryTask: Runnable? = null
    private var retryAfter = 0L
    private var terminalFailure = false
    internal fun snapshot(state: Registration, detail: String) = metrics.copy(
        state = state, detail = detail, testing = testing,
        activeEndpoint = active?.let {
            if (it == current?.primary) EndpointRole.PRIMARY else EndpointRole.BACKUP
        })
    private fun publish() { changed(state, detail) }
    private fun cancelRetry(clear: Boolean = false) {
        generation++
        retryTask?.let(handler::removeCallbacks)
        retryTask = null
        if (clear) terminalFailure = false
        if (clear) metrics = metrics.copy(retryAttempt = 0, nextRetryAt = null,
            retryDeadlineAt = null, retryExhausted = false)
        else metrics = metrics.copy(nextRetryAt = null)
    }
    internal fun suspendRetries(silent: Boolean = false) {
        val pending = retryTask != null || metrics.retryDeadlineAt != null
        cancelRetry()
        if (pending) engine?.defaultAccount?.pauseRegister()
        if (!silent) publish()
    }
    private var savedTestMetrics: RegistrationSnapshot? = null
    private var savedTestTerminal = false
    private var savedTestState = Registration.IDLE
    private var savedTestDetail = ""
    private var savedRetryAfter = 0L
    internal fun beginTest() {
        if (testing) return
        suspendRetries(silent = true)
        savedTestMetrics = metrics
        savedTestTerminal = terminalFailure
        savedTestState = state
        savedTestDetail = detail
        savedRetryAfter = retryAfter
        testing = true
        retryAfter = 0L
        metrics = RegistrationSnapshot(Registration.IDLE)
        terminalFailure = false
    }
    internal fun endTest() {
        if (!testing) return
        stopCore()
        testing = false
        metrics = savedTestMetrics ?: metrics
        savedTestMetrics = null
        terminalFailure = savedTestTerminal
        state = savedTestState
        detail = savedTestDetail
        retryAfter = savedRetryAfter
        savedRetryAfter = 0L
        metrics = metrics.copy(connectedAt = null, connectedWallTime = null)
        if (state == Registration.READY || state == Registration.WAITING) state = Registration.IDLE
        publish()
    }
    internal fun resumeRetries() {
        if (!testing && !callActive && !terminalFailure && metrics.retryDeadlineAt != null && !metrics.retryExhausted && state != Registration.READY)
            scheduleRetry()
    }
    internal fun networkAvailable() {
        if (testing || callActive || terminalFailure || metrics.retryExhausted) return
        if (metrics.retryDeadlineAt != null) resumeRetries()
        else if (state != Registration.READY && (engine?.callsNb ?: 0) == 0)
            (current ?: measuredServer)?.let { try { start(it, it.primary) } catch (_: Exception) { } }
    }
    private fun budgetExpired(): Boolean {
        val deadline = metrics.retryDeadlineAt ?: return false
        if (testing || SystemClock.elapsedRealtime() < deadline) return false
        cancelRetry()
        metrics = metrics.copy(retryExhausted = true)
        engine?.defaultAccount?.pauseRegister()
        if (state == Registration.WAITING) update(Registration.TIMEOUT, networkHelp()) else publish()
        return true
    }
    private fun scheduleRetry() {
        if (testing || callActive || terminalFailure || metrics.retryExhausted || retryTask != null) return
        val now = SystemClock.elapsedRealtime()
        val deadline = metrics.retryDeadlineAt ?: (now + RegistrationRetry.BUDGET_MS)
        val delay = RegistrationRetry.nextDelayMs(metrics.retryAttempt, deadline - now, retryAfter)
        cancelRetry()
        if (delay == null) {
            metrics = metrics.copy(retryDeadlineAt = deadline, retryExhausted = true)
            engine?.defaultAccount?.pauseRegister()
            publish()
            return
        }
        val token = generation
        metrics = metrics.copy(retryDeadlineAt = deadline, nextRetryAt = now + delay)
        val task = Runnable {
            if (token != generation || testing || callActive) return@Runnable
            retryTask = null
            if (SystemClock.elapsedRealtime() >= deadline) {
                metrics = metrics.copy(nextRetryAt = null, retryExhausted = true)
                engine?.defaultAccount?.pauseRegister()
                publish()
                return@Runnable
            }
            metrics = metrics.copy(retryAttempt = metrics.retryAttempt + 1, nextRetryAt = null)
            (current ?: measuredServer)?.let { try { start(it, it.primary) } catch (_: Exception) { } }
        }
        retryTask = task
        handler.postDelayed(task, delay)
        publish()
    }
    private val timeout = Runnable { retryAfter = 0; failed(0,Registration.TIMEOUT) }

    // Stop the old core outside its callback. Never move an INVITE or a live call.
    private fun failed(code: Int, failureState: Registration = Registration.FAILED) {
        val settings = current ?: return
        val core = engine ?: return
        if (state in listOf(Registration.FAILED, Registration.TIMEOUT) && (retryTask != null || terminalFailure || metrics.retryExhausted)) return
        if (!testing) {
            metrics = metrics.copy(lastFailureWallTime = System.currentTimeMillis(), lastFailureCode = code,
                failureCount = metrics.failureCount + 1, connectedAt = null, connectedWallTime = null)
        }
        if (!testing && RegistrationRetry.retryable(code) && metrics.retryDeadlineAt == null)
            metrics = metrics.copy(retryDeadlineAt = SystemClock.elapsedRealtime() + RegistrationRetry.BUDGET_MS)
        if (budgetExpired()) return
        val backup = settings.backup
        if (backup != null && active == settings.primary && backup != active &&
            connectionFailure(code) && core.callsNb == 0) {
            handler.removeCallbacks(timeout)
            state = Registration.WAITING
            if (!testing) {
                if (metrics.retryDeadlineAt == null) metrics = metrics.copy(retryDeadlineAt = SystemClock.elapsedRealtime() + RegistrationRetry.BUDGET_MS)
                metrics = metrics.copy(failoverCount = metrics.failoverCount + 1)
            }
            val token = generation
            handler.post {
                if (token != generation || core != engine || state != Registration.WAITING || core.callsNb != 0 || budgetExpired()) return@post
                try {
                    start(settings,backup)
                } catch (_: Exception) {
                    // start() has already reported the failure and released the core.
                }
            }
        } else {
            core.defaultAccount?.pauseRegister()
            if (!RegistrationRetry.retryable(code)) terminalFailure = true
            update(failureState,failure(code) + " · " + metadata(core))
            if (!testing && RegistrationRetry.retryable(code)) scheduleRetry()
        }
    }

    private fun networkHelp(): String {
        val needsAccess = android.os.Build.VERSION.SDK_INT >= 37 &&
            appContext.checkSelfPermission(android.Manifest.permission.ACCESS_LOCAL_NETWORK) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
        return appContext.getString(if (needsAccess) R.string.lan_help else R.string.network_help)
    }

    private fun failure(code: Int): String {
        if (code <= 0) return networkHelp()
        if (code in listOf(401,403,407)) return appContext.getString(if (current?.password.isNullOrEmpty()) R.string.check_auth_empty else R.string.check_auth_vpn,code)
        val hint = when (code) {
            404 -> appContext.getString(R.string.unknown_account)
            408,504 -> networkHelp()
            423 -> appContext.getString(R.string.expiry_short)
            in 500..599 -> appContext.getString(R.string.busy_server)
            else -> appContext.getString(R.string.other_error)
        }
        return appContext.getString(R.string.sip_error,code,hint)
    }

    private fun metadata(core: Core): String {
        val connectivity = appContext.getSystemService(ConnectivityManager::class.java)
        val vpn = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        return appContext.getString(R.string.diag_meta,
            if (onBackup) "backup" else "primary",
            appContext.getString(if (vpn) R.string.diag_vpn else R.string.diag_no_vpn),
            core.transportsUsed.udpPort, if (core.isIpv6Enabled) "on" else "off")
    }

    fun isReady(s: Settings) = state == Registration.READY && current?.sameServer(s) == true && engine != null

    private fun update(state: Registration, detail: String = "") {
        if (state != Registration.WAITING) handler.removeCallbacks(timeout)
        else if (this.state != Registration.WAITING) {
            val limit = if (onBackup) 10_000L else 5_000L
            val remaining = if (testing) limit else metrics.retryDeadlineAt?.let { (it - SystemClock.elapsedRealtime()).coerceAtLeast(0) } ?: limit
            handler.postDelayed(timeout, minOf(limit, remaining))
        }
        this.state = state
        this.detail = detail
        val info = if (onBackup) appContext.getString(R.string.via_backup) else ""
        changed(state,listOf(info,detail).filter { it.isNotEmpty() }.joinToString(" · "))
        if (state != Registration.WAITING && state != Registration.IDLE) deliverCall()
    }

    fun connect(s: Settings, refresh: Boolean = false): Core {
        if (!testing) {
            if (measuredServer?.sameServer(s) != true) {
                cancelRetry(true)
                metrics = RegistrationSnapshot(Registration.IDLE)
                everConnected = false
                measuredServer = s
            } else if (refresh) cancelRetry(true)
            else if (retryTask != null || metrics.retryExhausted || terminalFailure || metrics.retryDeadlineAt != null) {
                if (retryTask == null && metrics.retryDeadlineAt != null && !metrics.retryExhausted && !terminalFailure)
                    scheduleRetry()
                return engine ?: throw IllegalStateException("Registration is paused")
            }
        }
        engine?.let {
            if (current?.sameServer(s) == true && !refresh &&
                state in listOf(Registration.READY, Registration.WAITING, Registration.OFFLINE)) return it
        }
        return start(s,s.primary)
    }

    fun prepareCall(s: Settings, ready: (CallTarget) -> Unit) {
        val connectivity = appContext.getSystemService(ConnectivityManager::class.java)
        val online = connectivity.activeNetwork != null
        if (!online) {
            waitingCall = ready
            update(Registration.OFFLINE, appContext.getString(R.string.offline_help))
            return
        }
        if (isReady(s)) {
            ready(CallTarget.Ready(engine!!,active!!.address))
            return
        }
        waitingCall = ready
        try {
            connect(s)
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
        if (!testing) metrics = metrics.copy(connectedAt = null, connectedWallTime = null)
        current = s
        active = endpoint
        attemptStarted = SystemClock.elapsedRealtime()
        update(Registration.WAITING)
        try {
            val factory = Factory.instance()
            val core = factory.createCoreWithConfig(factory.createConfigFromString(""), appContext)
            engine = core
            core.isDatabaseEnabled = false
            core.isPushNotificationEnabled = false
            core.isVideoCaptureEnabled = false
            core.isVideoDisplayEnabled = false
            core.disableCallRinging(true)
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
            update(Registration.FAILED,appContext.getString(R.string.check_server))
            if (!testing) {
                metrics = metrics.copy(lastFailureWallTime = System.currentTimeMillis(), lastFailureCode = 0, failureCount = metrics.failureCount + 1)
                current = s
                if (metrics.retryDeadlineAt == null)
                    metrics = metrics.copy(retryDeadlineAt = SystemClock.elapsedRealtime() + RegistrationRetry.BUDGET_MS)
                scheduleRetry()
            }
            throw e
        }
    }

    override fun onAccountRegistrationStateChanged(core: Core, account: Account, state: RegistrationState, message: String) {
        if (core != engine) return
        if (!testing && (terminalFailure || metrics.retryExhausted || budgetExpired())) {
            core.defaultAccount?.pauseRegister()
            return
        }
        when (state) {
            RegistrationState.Ok -> {
                if (!testing) {
                    val now = SystemClock.elapsedRealtime()
                    val started = attemptStarted
                    attemptStarted = 0L
                    val wasConnected = metrics.connectedAt != null
                    val hadPriorConnection = metrics.connectedWallTime != null || metrics.reconnectCount > 0 || everConnected
                    cancelRetry(true)
                    metrics = metrics.copy(connectedAt = metrics.connectedAt ?: now,
                        connectedWallTime = metrics.connectedWallTime ?: System.currentTimeMillis(),
                        lastLatencyMs = if (started > 0L) (now - started).coerceAtLeast(0) else metrics.lastLatencyMs,
                        reconnectCount = metrics.reconnectCount + if (!wasConnected && hadPriorConnection) 1 else 0)
                    everConnected = true
                }
                update(Registration.READY)
            }
            RegistrationState.Progress, RegistrationState.Refreshing -> {
                if (attemptStarted == 0L) attemptStarted = SystemClock.elapsedRealtime()
                update(Registration.WAITING)
            }
            RegistrationState.Failed -> {
                attemptStarted = 0L
                retryAfter = account.errorInfo.retryAfter.toLong().coerceAtLeast(0) * 1000L
                failed(account.errorInfo.protocolCode)
            }
            else -> if (this.state != Registration.FAILED && this.state != Registration.TIMEOUT &&
                retryTask == null && !terminalFailure && !metrics.retryExhausted) update(Registration.IDLE)
        }
    }

    override fun onNetworkReachable(core: Core, reachable: Boolean) {
        if (core != engine) return
        if (!testing && (terminalFailure || metrics.retryExhausted || budgetExpired())) return
        if (!reachable) {
            wasOffline = true
            if (!testing) metrics = metrics.copy(connectedAt = null, connectedWallTime = null)
            update(Registration.OFFLINE,appContext.getString(R.string.offline_help))
        } else if (wasOffline && state != Registration.READY && !callActive && !testing && core.callsNb == 0 && !refreshPosted) {
            wasOffline = false
            refreshPosted = true
            handler.post {
                refreshPosted = false
                val settings = current
                if (core == engine && settings != null && state != Registration.READY && !callActive && core.callsNb == 0) {
                    networkAvailable()
                }
            }
        }
    }

    override fun onCallStateChanged(core: Core, call: Call, state: Call.State, message: String) {
        if (core !== engine || state != Call.State.IncomingReceived) return
        val incoming = onIncomingCall
        if (testing || incoming == null) call.decline(Reason.Busy)
        else incoming(core, call)
    }

    fun close() {
        cancelPendingCall()
        cancelRetry()
        val keepFailure = terminalFailure || metrics.retryExhausted
        val savedState = state
        val savedDetail = detail
        stopCore()
        if (keepFailure) {
            state = savedState
            detail = savedDetail
            publish()
        } else update(Registration.IDLE)
    }

    private fun stopCore() {
        handler.removeCallbacks(timeout)
        attemptStarted = 0L
        current = null
        active = null
        val core = engine
        engine = null
        if (core == null) {
            state = Registration.IDLE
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
        state = Registration.IDLE
    }
}
