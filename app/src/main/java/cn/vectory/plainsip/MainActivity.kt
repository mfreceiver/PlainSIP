package cn.vectory.plainsip

import androidx.core.net.toUri
import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.os.Bundle
import android.text.InputType
import android.view.*
import android.widget.*

class MainActivity : Activity() {
    private val store by lazy { Store(this) }
    private val updates by lazy { Updates(this) { foreground && !hasCall && pending == null } }
    private val contacts by lazy { store.contacts() }
    private var tab = 1
    private var digits = ""
    private val phone: Phone? get() = SipRuntime.currentCall()?.let { SipRuntime.phone(it.id) }
    private val hasCall get() = SipRuntime.currentCall() != null
    private var pendingAnswerId: String? = null
    private var answerPermissionRequested = false
    private var resumed = false
    private var unsubscribeCall: (() -> Unit)? = null
    private var unsubscribeEnded: (() -> Unit)? = null
    private var renderedCallId: String? = null
    private var renderedRinging = false
    private var updateCallUi: ((CallUi) -> Unit)? = null
    private var callBack: android.window.OnBackInvokedCallback? = null
    private var callLayoutListener: View.OnLayoutChangeListener? = null
    private var callNoteDialog: AlertDialog? = null
    private var keypadDialog: AlertDialog? = null
    private val green get() = getColor(R.color.accent)
    private val mint get() = getColor(R.color.soft)
    private val ink get() = getColor(R.color.primary)
    private val gray get() = getColor(R.color.secondary)
    private val surface get() = getColor(R.color.surface)
    private val onAccent get() = getColor(R.color.on_accent)
    private val danger get() = getColor(R.color.danger)
    private val landscape get() = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    private var pendingTheme = false
    private var lastConfig = android.content.res.Configuration()
    private lateinit var root: SwipeTabs
    private lateinit var scene: GlassScene
    private lateinit var navigation: GlassNavigation
    private lateinit var bottomBar: LinearLayout
    private lateinit var dialpadToggle: FrameLayout
    private lateinit var sidePlus: ImageView
    private lateinit var sideDialpad: ImageView
    private var sideTab = -1
    private var sideColorAnimator: android.animation.ValueAnimator? = null
    private var sideColor: Int? = null
    private var pageTransition = false
    private var contactsStaggered = false
    private var transitionGeneration = 0
    private var swipeOffset = 0f
    private var swipeSnapAnimator: android.animation.ValueAnimator? = null
    private var callScreenMotion = CallScreenMotion()
    private var callsTab: CallsTab? = null
    private var callsState = CallsState()
    private var registrationSnapshot = RegistrationSnapshot(Registration.IDLE)
    private var safeBottom = 0
    private var screenPage: View? = null
    private var callsBack: android.window.OnBackInvokedCallback? = null
    private val connectionDialog by lazy {
        ConnectionStatusDialog(this, store, { configure(true) }, { permissionCheck.show() }, { register(refresh = true) })
    }
    private val permissionCheck by lazy { PermissionCheck(this) }
    private var historyDialog: AlertDialog? = null
    private lateinit var page: LinearLayout
    private val history by lazy { History(this) }
    private var player: android.media.MediaPlayer? = null
    private var pending: Request? = null
    private data class Request(val number: String, val title: String, val fromPad: Boolean)
    private var foreground = false
    private var registration = Registration.IDLE
    private var detail = ""
    private var badge: TextView? = null
    private var testing: TextView? = null
    private var testButton: Button? = null
    private var editor: AlertDialog? = null
    private var onBackup = false
    private var unsubscribe: (() -> Unit)? = null
    private var testedDraft: Settings? = null
    private var testActive = false

    private fun renderRegistration() {
        val color = when (registration) {
            Registration.READY -> green
            Registration.FAILED, Registration.TIMEOUT, Registration.OFFLINE -> danger
            else -> gray
        }
        badge?.apply {
            tooltipText = getString(if (color == danger || onBackup) R.string.diagnose else R.string.register)
            val label = if (registration == Registration.READY && onBackup) R.string.backup_ready else registration.label
            text = getString(R.string.registration_badge,getString(label))
            setTextColor(color)
            contentDescription = listOf(getString(label),detail).filter { it.isNotBlank() }.joinToString(" · ")
        }
        if (registrationSnapshot.testing) testing?.apply {
            text = listOf(getString(registration.label),detail).filter { it.isNotBlank() }.joinToString(" · ")
            setTextColor(color)
            if (registration != Registration.WAITING && registration != Registration.IDLE) {
                testing = null
                testActive = false
                testButton?.apply { isEnabled = true; alpha = 1f }
            }
        }
    }

    private fun register(s: Settings = store.read(), refresh: Boolean = false) {
        if (!foreground || hasCall || (store.unreadable && testing == null)) return
        try {
            if (testing != null) SipRuntime.startTest(this,s)
            else SipRuntime.reconcile(this,s,refresh)
        } catch (_: Exception) {
            if (testActive) {
                testActive = false
                testing?.apply { text = getString(R.string.retest); setTextColor(gray) }
                testing = null
                testButton?.apply { isEnabled = true; alpha = 1f }
            }
        }
    }
    private fun syncRegistration(s: Settings, notify: Boolean = false) {
        if (notify && s.persistent && !getSystemService(NotificationManager::class.java).areNotificationsEnabled())
            toast(getString(R.string.persistent_notifications_needed))
        runCatching { RegistrationService.sync(this,s) }
            .onFailure { toast(getString(R.string.service_failed)) }
    }
    override fun onStart() {
        super.onStart()
        foreground = true
        scene.setAmbientActive(!hasCall)
        SipRuntime.setUiVisible(this,true)
        unsubscribe = SipRuntime.observe(this) { snapshot ->
            registrationSnapshot = snapshot
            callsTab?.updateRegistration(snapshot)
            registration = snapshot.state
            detail = snapshot.detail
            onBackup = snapshot.onBackup
            renderRegistration()
        }
        callsTab?.setActive(true)
        connectionDialog.setActive(true)
        unsubscribeCall = SipRuntime.observeCall { call -> runOnUiThread { renderCall(call) } }
        unsubscribeEnded = SipRuntime.observeCallEnded { reason, _, _ ->
            runOnUiThread {
                if (SipRuntime.consumeClearDigits()) {
                    digits = ""; callsState = callsState.copy(digits = "")
                    if (tab == 1 && !hasCall) show(tab)
                }
                callsTab?.refreshHistory()
                if (!isDestroyed && !isFinishing) toast(reason)
            }
        }
        if (SipRuntime.consumeClearDigits()) {
            digits = ""; callsState = callsState.copy(digits = "")
            if (tab == 1 && !hasCall) show(tab)
        } else if (!hasCall) callsTab?.refreshHistory()
        maintainHistory()
        val saved = store.read()
        if (!store.unreadable && saved.error() == null && saved.persistent) syncRegistration(saved)
        register(saved)
    }
    private fun maintainHistory() {
        history.maintain {
            runOnUiThread {
                if (!isDestroyed && !isFinishing && tab == 1 && historyDialog == null && !hasCall && player == null) callsTab?.refreshHistory()
            }
        }
    }
    override fun onStop() {
        foreground = false
        scene.setAmbientActive(false)
        scene.clearAmbientPauses()
        callsTab?.setActive(false)
        connectionDialog.setActive(false)
        transitionGeneration++
        root.getChildAt(0)?.apply { animate().cancel(); alpha = 1f; translationX = 0f }
        swipeSnapAnimator?.cancel(); swipeSnapAnimator = null
        navigation.setPagePosition(tab.toFloat())
        sidePlus.animate().cancel(); sideDialpad.animate().cancel()
        sideTab = -1; updateSideButton(tab)
        sideColorAnimator?.cancel(); sideColorAnimator = null
        callScreenMotion.cancelAll()
        historyDialog?.dismiss()
        stopPlayer()
        if (SipRuntime.testing || testActive || testing != null || testedDraft != null) {
            val interrupted = testing.takeIf { testActive || it != null }
            testing = null
            testActive = false
            testedDraft = null
            val saved = store.read()
            SipRuntime.endTest(this,saved.takeUnless { store.unreadable })
            interrupted?.apply { text = getString(R.string.retest); setTextColor(gray) }
            testButton?.apply { isEnabled = true; alpha = 1f }
        }
        unsubscribe?.invoke()
        unsubscribe = null
        unsubscribeCall?.invoke(); unsubscribeCall = null
        unsubscribeEnded?.invoke(); unsubscribeEnded = null
        SipRuntime.setUiVisible(this,false)
        super.onStop()
    }

    private fun shape(color: Int, radius: Int = 18) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(color)
    }
    private fun ripple(color: Int, radius: Int = 14) = RippleDrawable(
        ColorStateList.valueOf((green and 0x00ffffff) or (if (resources.configuration.isNightModeActive) 0x50000000 else 0x30000000)),
        shape(color,radius),shape(Color.WHITE,radius))
    private fun icon(id: Int, label: String, tint: Int = green, bg: Int = Color.TRANSPARENT,
                     action: (ImageButton) -> Unit) = ImageButton(this).apply {
        setImageResource(id)
        setColorFilter(tint)
        contentDescription = label
        tooltipText = label
        minimumWidth = dp(48)
        minimumHeight = dp(48)
        scaleType = ImageView.ScaleType.CENTER
        background = ripple(bg,48)
        setOnClickListener { action(this) }
    }
    private fun statusHeader(title: String, container: LinearLayout = page, account: Settings? = null) {
        val line = row()
        line.put(single(title,26,ink,true),56,if (account == null) 1f else 0f)
        if (account != null) {
            line.put(column().apply {
                setPadding(dp(8),0,dp(10),0)
                put(single(account.user,15,ink,true).apply { gravity = Gravity.END })
                put(single(account.serverLabel,13,gray).apply { gravity = Gravity.END })
            },0,1f)
        }
        badge = text("",14,green,true).apply {
            setPadding(dp(12),0,dp(12),0)
            background = ripple(surface)
            setOnClickListener {
                when {
                    store.read().error() != null -> configure(true)
                    registration in listOf(Registration.FAILED,Registration.TIMEOUT,Registration.OFFLINE) || onBackup ->
                        AlertDialog.Builder(this@MainActivity).setTitle(R.string.diagnose)
                            .setMessage(listOf(getString(registration.label),detail).filter { it.isNotBlank() }.joinToString("\n\n"))
                            .setNeutralButton(R.string.permission_check) { _,_ -> permissionCheck.show() }
                            .setNegativeButton(R.string.sip_server) { _,_ -> configure(true) }
                            .setPositiveButton(R.string.retry) { _,_ -> register(refresh=true) }.create().let { GlassDialogs.show(it, DialogMotion.COMPACT) }
                    else -> register(refresh=true)
                }
            }
        }
        line.put(badge!!,48)
        container.put(line)
        renderRegistration()
    }
    private fun dp(n: Int) = (resources.displayMetrics.density * n).toInt()
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun LinearLayout.put(v: View, height: Int = 0, weight: Float = 0f) {
        val width = if (orientation == LinearLayout.VERTICAL) -1 else if (weight > 0) 0 else -2
        val cellHeight = when {
            height > 0 && (v is TextView || v is LinearLayout) -> {
                v.minimumHeight = maxOf(v.minimumHeight,dp(height))
                ViewGroup.LayoutParams.WRAP_CONTENT
            }
            height > 0 -> dp(height)
            weight > 0 && orientation == LinearLayout.VERTICAL -> 0
            else -> ViewGroup.LayoutParams.WRAP_CONTENT
        }
        addView(v, LinearLayout.LayoutParams(width,cellHeight,weight))
    }
    private fun text(label: String, size: Int = 16, color: Int = ink, bold: Boolean = false) =
        TextView(this).apply {
            text = label
            textSize = size.toFloat()
            setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER_VERTICAL
        }
    private fun button(label: String, bg: Int = surface, fg: Int = green, size: Int = 17,
                       click: (TextView) -> Unit) = text(label, size, fg, true).apply {
        gravity = Gravity.CENTER
        setPadding(dp(12),0,dp(12),0)
        minWidth = dp(48)
        minHeight = dp(48)
        background = ripple(bg)
        setOnClickListener { click(this) }
    }
    private fun LinearLayout.cell(view: View, h: Int = 58) {
        put(view,h,1f)
        (view.layoutParams as LinearLayout.LayoutParams).setMargins(dp(4),dp(4),dp(4),dp(4))
    }
    private fun toast(msg: String) = Toast.makeText(this,msg,Toast.LENGTH_SHORT).show()

    private fun applyBottomClearance() {
        root.setPadding(root.paddingLeft, root.paddingTop, root.paddingRight, if (hasCall) safeBottom + dp(8) else 0)
        if (hasCall) return
        when (tab) {
            1 -> callsTab?.setBottomInset(safeBottom + dp(78))
            0, 2 -> screenPage?.let { page ->
                page.setPadding(page.paddingLeft, page.paddingTop, page.paddingRight, safeBottom + dp(82))
            }
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        lastConfig.setTo(resources.configuration)
        scene = GlassScene(this)
        root = SwipeTabs(this)
        navigation = GlassNavigation(this) { index ->
            if (!hasCall && pending == null) {
                if (index != tab) show(index)
            }
        }
        sidePlus = ImageView(this).apply { setImageResource(R.drawable.ic_plus); scaleType = ImageView.ScaleType.CENTER; setColorFilter(green) }
        sideDialpad = ImageView(this).apply { setImageResource(R.drawable.ic_dialpad); scaleType = ImageView.ScaleType.CENTER }
        dialpadToggle = FrameLayout(this).apply {
            background = LiquidGlass.ripple(this@MainActivity, GlassRole.FLOATING, 23f)
            addView(sidePlus, FrameLayout.LayoutParams(-1, -1))
            addView(sideDialpad, FrameLayout.LayoutParams(-1, -1))
            setOnClickListener {
                when (tab) {
                    0 -> edit(null)
                    1 -> callsTab?.setCollapsed(!callsState.collapsed)
                }
            }
        }
        bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(navigation, LinearLayout.LayoutParams(dp(228), dp(56)))
            addView(dialpadToggle, LinearLayout.LayoutParams(dp(46), dp(46)).apply { marginStart = dp(10) })
        }
        scene.content.addView(root, FrameLayout.LayoutParams(-1, -1))
        scene.overlays.addView(bottomBar, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        scene.bindBackdrop(navigation, 28f)
        scene.bindBackdrop(dialpadToggle, 23f)
        root.canSwipe = { delta -> !hasCall && pending == null && historyDialog == null && editor == null && tab + delta in 0..2 }
        root.switch = { delta -> if (tab + delta in 0..2 && !hasCall && pending == null) show(tab + delta) }
        root.progress = { offset ->
            swipeSnapAnimator?.cancel(); swipeSnapAnimator = null
            swipeOffset = offset
            scene.setAmbientPaused(root, true)
            navigation.setPagePosition(tab + offset)
            root.getChildAt(0)?.apply {
                animate().cancel()
                translationX = -dp(22) * offset
                alpha = 1f - .18f * kotlin.math.abs(offset)
            }
        }
        root.settled = {
            val from = tab + swipeOffset
            swipeOffset = 0f
            swipeSnapAnimator?.cancel()
            swipeSnapAnimator = Motion.value(Motion.STATE, from, tab.toFloat(), Motion.standard,
                { navigation.setPagePosition(it) },
                { scene.setAmbientPaused(root, false) })
            root.getChildAt(0)?.animate()?.translationX(0f)?.alpha(1f)?.setDuration(Motion.STATE)?.setInterpolator(Motion.standard)?.start()
        }
        fun applyInsets(i: WindowInsets) {
            val bars = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val side = dp(if (resources.configuration.screenWidthDp < 370) 8 else 16)
            safeBottom = bars.bottom
            root.setPadding(side + bars.left, bars.top, side + bars.right, root.paddingBottom)
            (bottomBar.layoutParams as FrameLayout.LayoutParams).apply { bottomMargin = safeBottom + dp(12) }.also { bottomBar.layoutParams = it }
            applyBottomClearance()
        }
        applyInsets(windowManager.currentWindowMetrics.windowInsets)
        scene.setOnApplyWindowInsetsListener { _, i -> applyInsets(i); i }
        setContentView(scene)
        scene.requestApplyInsets()
        val savedTab = state?.getInt("tab") ?: 1
        tab = if (state != null && state.getInt("tabSchema", 1) < 2) when (savedTab) { 3 -> 2; 2 -> 1; else -> savedTab } else savedTab.coerceIn(0, 2)
        pendingAnswerId = state?.getString("pendingAnswerId")
        answerPermissionRequested = state?.getBoolean("answerPermissionRequested") ?: false
        digits = state?.getString("digits") ?: ""
        callsState = CallsState(state?.getString("callsDigits") ?: digits, state?.getBoolean("callsCollapsed") ?: false,
            state?.getString("callsFirstEntryId"), state?.getInt("callsFirstOffsetPx") ?: 0)
        show(tab)
        if (state == null && intent.action != QUICK_CALL && intent.action !in listOf(CallIntents.OPEN, CallIntents.ANSWER, CallIntents.DECLINE)) permissionCheck.firstLaunch()
        if (state == null && !intent.hasCategory(Intent.CATEGORY_LAUNCHER) &&
            intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) consume(intent)
    }

    override fun onConfigurationChanged(config: android.content.res.Configuration) {
        super.onConfigurationChanged(config)
        val themeChanged = config.isNightModeActive != lastConfig.isNightModeActive || config.fontScale != lastConfig.fontScale
        val rotated = config.orientation != lastConfig.orientation || config.screenWidthDp != lastConfig.screenWidthDp || config.screenHeightDp != lastConfig.screenHeightDp
        lastConfig.setTo(config)
        if (themeChanged) {
            if (!hasCall && pending == null) recreate() else pendingTheme = true
        } else if (rotated) {
            root.requestApplyInsets()
            if (!hasCall && pending == null && editor == null && historyDialog == null && tab in 1..2) show(tab)
        }
    }

    override fun onSaveInstanceState(out: Bundle) {
        val live = callsTab?.currentState() ?: callsState
        out.putInt("tab",tab)
        out.putInt("tabSchema",2)
        out.putString("callsDigits",live.digits)
        out.putBoolean("callsCollapsed",live.collapsed)
        out.putString("callsFirstEntryId",live.firstEntryId)
        out.putInt("callsFirstOffsetPx",live.firstOffsetPx)
        out.putString("digits",live.digits)
        out.putString("pendingAnswerId",pendingAnswerId)
        out.putBoolean("answerPermissionRequested",answerPermissionRequested)
        super.onSaveInstanceState(out)
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consume(intent)
    }
    override fun onPostResume() {
        super.onPostResume()
        resumed = true
        if (!answerPermissionRequested) pendingAnswerId?.let { requestAnswer(it) }
    }
    override fun onPause() {
        resumed = false
        super.onPause()
    }
    private fun consume(intent: Intent) {
        val action = intent.action
        when (action) {
            CallIntents.OPEN -> { intent.action = null; renderCall(SipRuntime.currentCall()) }
            CallIntents.ANSWER -> { pendingAnswerId = CallIntents.id(intent); intent.action = null }
            CallIntents.DECLINE -> { CallIntents.id(intent)?.let { SipRuntime.decline(it) }; intent.action = null }
            OPEN_CONTACTS, QUICK_CALL -> {
                if (hasCall || pending != null) { toast(getString(R.string.calling)); return }
                if (action == OPEN_CONTACTS) show(0) else {
                    intent.action = null
                    val id = intent.getIntExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID,-1)
                    if (id !in PickupWidget.ids(this)) return
                    val c = store.selected(id) ?: return
                    dial(c.dial(store.read()),c.name)
                }
            }
        }
    }
    private fun requestAnswer(id: String) {
        if (SipRuntime.currentCall()?.takeIf { it.id == id && it.phase == CallPhase.RINGING } == null) {
            pendingAnswerId = null
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingAnswerId = id
            answerPermissionRequested = true
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), PermissionCheck.ANSWER)
            return
        }
        pendingAnswerId = null
        if (!SipRuntime.answer(id)) toast(getString(R.string.answer_failed))
    }
    private fun updateDialpadToggle() {
        val targetColor = if (callsState.collapsed) ink else green
        val oldColor = sideColor
        if (oldColor != targetColor) {
            sideColorAnimator?.cancel()
            sideColor = targetColor
            if (oldColor == null || !Motion.enabled()) sideDialpad.setColorFilter(targetColor)
            else sideColorAnimator = Motion.value(130L, 0f, 1f, Motion.standard, { f ->
                sideDialpad.setColorFilter(LiquidGlass.colorBlend(oldColor, targetColor, f))
            })
        }
        dialpadToggle.contentDescription = getString(if (tab == 0) R.string.add_contact else if (callsState.collapsed) R.string.dialpad_expand else R.string.dialpad_collapse)
        dialpadToggle.tooltipText = dialpadToggle.contentDescription
    }

    private fun updateSideButton(target: Int) {
        if (sideTab == target) { updateDialpadToggle(); return }
        val previous = sideTab
        sideTab = target
        sidePlus.animate().cancel(); sideDialpad.animate().cancel()
        val visible = target != 2
        dialpadToggle.isEnabled = visible; dialpadToggle.isClickable = visible; dialpadToggle.isFocusable = visible
        dialpadToggle.importantForAccessibility = if (visible) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        updateDialpadToggle()
        if (previous < 0 || !Motion.enabled()) {
            dialpadToggle.visibility = if (visible) View.VISIBLE else View.INVISIBLE
            sidePlus.alpha = if (target == 0) 1f else 0f; sideDialpad.alpha = if (target == 1) 1f else 0f
            sidePlus.scaleX = 1f; sidePlus.scaleY = 1f; sidePlus.rotation = 0f
            sideDialpad.scaleX = 1f; sideDialpad.scaleY = 1f
            return
        }
        if (visible) dialpadToggle.visibility = View.VISIBLE
        val plusAlpha = if (target == 0) 1f else 0f
        val dialAlpha = if (target == 1) 1f else 0f
        val duration = if (previous == 2) 180L else Motion.STATE
        if (previous == 2) {
            val entering = if (target == 0) sidePlus else sideDialpad
            entering.scaleX = .82f; entering.scaleY = .82f; entering.alpha = 0f
        }
        sidePlus.animate().alpha(plusAlpha).scaleX(if (target == 0) 1f else if (target == 2) .82f else .72f)
            .scaleY(if (target == 0) 1f else if (target == 2) .82f else .72f).rotation(if (target == 1) 30f else 0f)
            .setDuration(duration).setInterpolator(Motion.standard).start()
        sideDialpad.animate().alpha(dialAlpha).scaleX(if (target == 1) 1f else if (target == 2) .82f else .8f)
            .scaleY(if (target == 1) 1f else if (target == 2) .82f else .8f).setDuration(duration).setInterpolator(Motion.standard)
            .withEndAction { if (sideTab == 2) dialpadToggle.visibility = View.INVISIBLE }.start()
    }

    private fun show(index: Int) {
        val previous = tab
        swipeSnapAnimator?.cancel(); swipeSnapAnimator = null
        if (currentFocus is EditText) window.insetsController?.hide(WindowInsets.Type.ime())
        callsBack?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
        callsBack = null
        callsTab?.dispose()
        callsTab = null
        screenPage = null
        root.enabledForTabs = true
        historyDialog?.dismiss()
        tab = index.coerceIn(0, 2)
        pageTransition = previous != tab && !hasCall && Motion.enabled()
        stopPlayer()
        root.removeAllViews()
        badge = null
        root.setBackgroundColor(Color.TRANSPARENT)
        bottomBar.visibility = if (!hasCall) View.VISIBLE else View.GONE
        updateSideButton(tab)
        navigation.select(tab, true)
        scene.setAmbientActive(foreground)
        val lightBars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(if (resources.configuration.isNightModeActive) 0 else lightBars, lightBars)
        if (tab == 1) {
            callsTab = CallsTab(this, scene, history, object : CallsActions {
                override fun dial(number: String, title: String, fromPad: Boolean) = this@MainActivity.dial(number, title, fromPad)
                override fun configureServer() = configure(true)
                override fun retryRegistration() = register(refresh = true)
                override fun showConnectionStatus() = connectionDialog.show()
                override fun openEntry(entry: Entry, changed: (Entry) -> Unit) {
                    val title = if (entry.pickup) getString(R.string.pickup_call) else entry.title
                    val status = entry.statusText(this@MainActivity)
                    entryDialog(entry, title, status, history.file(entry).length() > 44, changed)
                }
                override fun stateChanged(state: CallsState) { callsState = state; digits = state.digits; updateDialpadToggle() }
            }).also {
                root.addView(it.root, LinearLayout.LayoutParams(-1, 0, 1f))
                it.bind(callsState, store.read(), contacts, registrationSnapshot)
            }
            callsBack = android.window.OnBackInvokedCallback {
                if (callsTab?.onBack() != true) { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(callsBack!!); callsBack = null; onBackPressedDispatcherFallback() }
            }.also { onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, it) }
        } else {
            page = column().apply { setPadding(dp(4), dp(if (landscape) 2 else 12), dp(4), safeBottom + dp(82)) }
            screenPage = page
            root.put(MomentumScrollView(this).apply { isFillViewport = true; addView(page) }, 0, 1f)
            if (tab == 0) directory() else settings()
        }
        applyBottomClearance()
        val incoming = if (tab == 1) callsTab?.root else screenPage?.parent as? View
        transitionGeneration++
        val generation = transitionGeneration
        pageTransition = previous != tab && !hasCall && Motion.enabled()
        if (pageTransition && incoming != null) {
            scene.setAmbientPaused(root, true)
            incoming.alpha = .45f
            incoming.translationX = dp(if (previous < tab) 22 else -22).toFloat() * (1f - kotlin.math.abs(swipeOffset).coerceIn(0f, 1f) * .2f)
            incoming.animate().alpha(1f).translationX(0f).setDuration(Motion.PAGE)
                .setInterpolator(Motion.standard).withEndAction {
                    if (generation == transitionGeneration) {
                        pageTransition = false
                        scene.setAmbientPaused(root, false)
                        scene.requestFinalCapture()
                    }
                }.start()
        } else {
            pageTransition = false
            scene.setAmbientPaused(root, false)
        }
        swipeOffset = 0f
        scene.invalidateBackdrop()
    }
    @Suppress("DEPRECATION")
    private fun onBackPressedDispatcherFallback() { super.onBackPressed() }
    private fun keypad() {
        val s = store.read()
        val compact = landscape || resources.configuration.screenHeightDp < 690
        val left = if (landscape) column() else page
        val pad = if (landscape) column() else page
        if (landscape) {
            val split = row().apply { gravity = Gravity.TOP }
            left.setPadding(0,0,dp(12),0)
            split.put(left,0,1f)
            split.put(pad,0,1f)
            page.put(split)
        }
        val account = s.takeIf { it.error() == null }
        statusHeader(getString(R.string.dial),left,account)
        if (account == null) {
            if (!compact) left.put(text(getString(R.string.welcome),15,gray))
            left.put(button(getString(R.string.setup),mint) { configure(true) },48)
        }
        if (!landscape) left.put(View(this),0,1f)
        val display = text("",34,ink,true).apply {
            gravity = Gravity.CENTER
            setSingleLine()
            setAutoSizeTextTypeUniformWithConfiguration(14,34,1,android.util.TypedValue.COMPLEX_UNIT_SP)
            ellipsize = android.text.TextUtils.TruncateAt.START
        }
        val actions = row()
        val line = row()
        fun refresh() {
            display.text = digits
            line.visibility = if (digits.isEmpty()) View.INVISIBLE else View.VISIBLE
            val label = getString(if (digits.isEmpty()) R.string.redial else R.string.call)
            actions.getChildAt(0)?.let { it.contentDescription = label; it.tooltipText = label; it.alpha = if (digits.isEmpty()) 0.7f else 1f }
        }
        line.addView(View(this),dp(48),dp(48))
        line.put(display,if (compact) 48 else 60,1f)
        line.put(icon(R.drawable.ic_delete,getString(R.string.backspace),gray) {
            digits = digits.dropLast(1); refresh()
        }.apply {
            contentDescription = getString(R.string.backspace)
            setOnLongClickListener { performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); digits = ""; refresh(); true }
        })
        left.put(line)
        for (keys in listOf("123","456","789","*0#")) {
            val r = row()
            keys.forEach { k -> r.cell(button(k.toString(),surface,ink,25) { key ->
                key.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                if (digits.length < 20) { digits += k; refresh() } else toast(getString(R.string.digit_limit))
            },if (compact) 48 else 58) }
            pad.put(r)
        }
        actions.cell(icon(R.drawable.ic_call,getString(R.string.call),onAccent,green) {
            if (digits.isNotEmpty()) dial(digits,digits,true)
            else {
                digits = history.entries().firstOrNull()?.number.orEmpty()
                if (digits.isEmpty()) toast(getString(R.string.enter_number)) else refresh()
            }
        },if (compact) 48 else 58)
        left.put(actions)
        refresh()
    }

    private fun LinearLayout.favoriteStar(selected: Boolean) = ImageView(context).apply {
        setImageResource(R.drawable.ic_starred)
        setColorFilter(getColor(R.color.warning))
        contentDescription = getString(R.string.favorite)
        visibility = if (selected) View.VISIBLE else View.GONE
        setPadding(0,0,dp(4),0)
    }.also { addView(it,dp(20),dp(16)) }

    private fun cardBackground() = LiquidGlass.ripple(this, GlassRole.CARD, 22f)

    private fun categoryTag(category: Category): TextView {
        val tint = when (category) {
            Category.DIRECT -> green
            Category.INTERNAL -> getColor(R.color.internal_tag)
            Category.EXTERNAL -> getColor(R.color.interrupted)
            Category.CITY -> getColor(R.color.warning)
        }
        return text(getString(category.label),12,tint,true).apply {
            gravity = Gravity.CENTER
            background = shape((tint and 0xffffff) or 0x18000000,6)
            setPadding(dp(7),dp(1),dp(7),dp(1))
        }
    }

    private fun directory() {
        val header = row()
        header.put(text(getString(R.string.contacts),26,ink,true),56,1f)
        page.put(header)
        if (contacts.isEmpty()) emptyState(R.drawable.ic_contacts,R.string.empty_contacts,R.string.contact_help)
        val sorted = contacts.sortedForDisplay()
        val stagger = !contactsStaggered && !pageTransition && Motion.enabled()
        if (stagger && sorted.isNotEmpty()) contactsStaggered = true
        sorted.forEachIndexed { index, c ->
            val line = row().apply {
                background = cardBackground()
                setPadding(dp(16),dp(10),dp(8),dp(10))
                setOnClickListener { detail(c) }
            }
            line.put(column().apply {
                gravity = Gravity.CENTER_VERTICAL
                put(row().apply {
                    if (c.pinned) favoriteStar(true)
                    put(single(c.name,16,ink,true),0,1f)
                })
                val sub = row().apply {
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    addView(categoryTag(c.category),LinearLayout.LayoutParams(-2,-2))
                    put(single(c.number,14,gray).apply { setPadding(dp(8),0,0,0) },0,1f)
                }
                put(sub)
                (sub.layoutParams as LinearLayout.LayoutParams).topMargin = dp(4)
            },0,1f)
            Motion.attachPressScale(line, .985f)
            line.put(icon(R.drawable.ic_call,getString(R.string.call_name,c.name)) { dial(c.dial(store.read()),c.name) }.also { Motion.attachPressScale(it, .92f) })
            if (index < 5 && stagger) {
                line.alpha = 0f; line.translationY = dp(6).toFloat()
                line.animate().alpha(1f).translationY(0f).setStartDelay(index * 24L).setDuration(160L).setInterpolator(Motion.standard).start()
            }
            page.put(line)
            (line.layoutParams as LinearLayout.LayoutParams).topMargin = dp(8)
        }
    }
    private fun emptyState(image: Int, title: Int, help: Int) {
        page.put(View(this),0,1.5f)
        page.put(ImageView(this).apply {
            setImageResource(image)
            setColorFilter(green)
            setPadding(dp(18),dp(18),dp(18),dp(18))
            background = shape(mint,40)
        },76)
        (page.getChildAt(page.childCount-1).layoutParams as LinearLayout.LayoutParams).apply {
            width = dp(76)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        page.put(View(this),12)
        page.put(text(getString(title),18,ink,true).apply { gravity = Gravity.CENTER },34)
        page.put(text(getString(help),14,gray).apply { gravity = Gravity.CENTER })
        if (title == R.string.empty_contacts) page.put(button(getString(R.string.add_contact),mint) { edit(null) },48)
        page.put(View(this),0,1f)
    }

    private fun detail(c: Contact) {
        val content = column().apply {
            setPadding(dp(24),dp(8),dp(24),dp(24))
            put(row().apply {
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                addView(categoryTag(c.category),LinearLayout.LayoutParams(-2,-2))
                put(text(c.number,16,gray).apply { setPadding(dp(8),0,0,0) },0,1f)
            })
        }
        val actions = row().apply {
            gravity = Gravity.CENTER
            setPadding(0,dp(20),0,0)
        }
        lateinit var dialog: AlertDialog
        val editButton = icon(R.drawable.ic_edit,getString(R.string.edit)) {
            dialog.dismiss()
            edit(c)
        }.apply { background = LiquidGlass.ripple(this@MainActivity, GlassRole.CARD, 28f) }
        val callButton = icon(R.drawable.ic_call,getString(R.string.call_name,c.name),onAccent) {
            dialog.dismiss()
            dial(c.dial(store.read()),c.name)
        }.apply {
            background = RippleDrawable(ColorStateList.valueOf(0x66ffffff),shape(green,28),shape(Color.WHITE,28))
            elevation = dp(2).toFloat()
        }
        actions.addView(editButton,LinearLayout.LayoutParams(dp(56),dp(56)))
        actions.addView(View(this),LinearLayout.LayoutParams(dp(28),dp(56)))
        actions.addView(callButton,LinearLayout.LayoutParams(dp(56),dp(56)))
        content.put(actions)
        dialog = GlassDialogs.show(AlertDialog.Builder(this).setTitle(c.name).setView(content).create(), DialogMotion.STANDARD)
        dialog.setCanceledOnTouchOutside(true)
    }
    private fun saveDirectory() { store.saveContacts(contacts); show(tab) }
    private fun LinearLayout.field(label: String, value: String, type: Int = InputType.TYPE_CLASS_TEXT): EditText {
        put(text(label,14,gray),28)
        return EditText(this@MainActivity).apply {
            setSingleLine()
            inputType = type
            setText(value)
            contentDescription = label
            textSize = 17f
            put(this,50)
        }
    }
    private fun edit(c: Contact?) {
        var pinned = c?.pinned == true
        val form = column().apply { setPadding(dp(22),dp(12),dp(22),0) }
        if (c != null) {
            val header = row()
            header.put(text(getString(R.string.edit_contact),20,ink,true),48,1f)
            fun pinIcon(v: ImageButton) {
                v.setImageResource(if (pinned) R.drawable.ic_starred else R.drawable.ic_star)
                v.setColorFilter(if (pinned) getColor(R.color.warning) else gray)
                v.isSelected = pinned
                v.contentDescription = getString(if (pinned) R.string.unfavorite else R.string.pin)
                v.tooltipText = v.contentDescription
            }
            header.put(icon(R.drawable.ic_star,getString(R.string.pin)) {
                pinned = !pinned
                pinIcon(it)
                Motion.bounceStar(it, pinned)
            }.also { pinIcon(it) })
            form.put(header)
            form.put(View(this),6)
        }
        val categories = RadioGroup(this).apply {
            orientation = LinearLayout.HORIZONTAL
            contentDescription = getString(R.string.category)
            background = shape(mint,14)
            setPadding(dp(3),dp(3),dp(3),dp(3))
        }
        Category.entries.forEach { kind ->
            val choice = RadioButton(this).apply {
                id = View.generateViewId()
                buttonDrawable = null
                gravity = Gravity.CENTER
                setPadding(0,0,0,0)
                text = getString(when (kind) {
                    Category.INTERNAL -> R.string.category_local
                    Category.EXTERNAL -> R.string.category_external
                    else -> kind.label
                })
                contentDescription = getString(kind.label)
                textSize = 14f
                setOnCheckedChangeListener { _,checked ->
                    setTextColor(if (checked) onAccent else green)
                    background = ripple(if (checked) green else Color.TRANSPARENT,12)
                }
                setTextColor(green)
            }
            categories.put(choice,48,1f)
            if (kind == (c?.category ?: Category.DIRECT)) categories.check(choice.id)
        }
        form.put(categories)
        form.put(View(this),10)
        val name = form.field(getString(R.string.name),c?.name ?: "")
        val number = form.field(getString(R.string.number),c?.number ?: "",InputType.TYPE_CLASS_PHONE)
        val help = text("",14,gray)
        val preview = text("",14,gray)
        form.put(help)
        form.put(preview)
        fun selectedCategory() = Category.entries[categories.indexOfChild(categories.findViewById(categories.checkedRadioButtonId)).coerceAtLeast(0)]
        fun refreshDraft() {
            val kind = selectedCategory()
            help.text = getString(if (kind == Category.DIRECT) R.string.direct_help else R.string.prefix_help)
            val draft = Contact(name.value(),kind,number.value(),pinned,c?.id ?: "")
            preview.text = getString(R.string.dial_preview,draft.dial(store.read()))
        }
        val watcher = object: android.text.TextWatcher {
            override fun beforeTextChanged(t: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(t: CharSequence?, start: Int, before: Int, count: Int) { refreshDraft() }
            override fun afterTextChanged(t: android.text.Editable?) {}
        }
        name.addTextChangedListener(watcher)
        number.addTextChangedListener(watcher)
        categories.setOnCheckedChangeListener { _,_ -> name.error = null; number.error = null; refreshDraft() }
        refreshDraft()
        val builder = AlertDialog.Builder(this)
            .setView(ScrollView(this).apply { addView(form) })
            .setNegativeButton(getString(R.string.cancel),null).setPositiveButton(getString(R.string.save),null)
        if (c == null) builder.setTitle(getString(R.string.add_contact))
        if (c != null) builder.setNeutralButton(getString(R.string.delete),null)
        val dialog = GlassDialogs.show(builder.create(), DialogMotion.STANDARD)
        if (c != null) dialog.getButton(AlertDialog.BUTTON_NEUTRAL).apply {
            setTextColor(danger)
            setOnClickListener {
                AlertDialog.Builder(this@MainActivity).setMessage(listOf(getString(R.string.confirm_contact,c.name),
                    if (store.hasWidget(c.id)) getString(R.string.widget_delete_warning) else "").filter { it.isNotBlank() }.joinToString("\n\n"))
                    .setNegativeButton(getString(R.string.cancel),null).setPositiveButton(getString(R.string.delete)) { _,_ ->
                        contacts.remove(c); dialog.dismiss(); saveDirectory()
                    }.create().let { GlassDialogs.show(it, DialogMotion.COMPACT) }.also {
                        it.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(danger)
                    }
            }
        }
        editor = dialog
        dialog.setOnDismissListener { if (editor === dialog) editor = null }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val selected = categories.indexOfChild(categories.findViewById(categories.checkedRadioButtonId)).coerceAtLeast(0)
            val item = Contact(name.value(),Category.entries[selected],number.value(),
                pinned,c?.id ?: java.util.UUID.randomUUID().toString())
            name.error = if (item.name.isEmpty()) getString(R.string.enter_name) else null
            number.error = if (!item.validNumber()) getString(R.string.invalid_number) else null
            if (item.name.isNotEmpty() && item.validNumber()) {
                if (c == null) contacts.add(item) else contacts[contacts.indexOf(c)] = item
                dialog.dismiss()
                saveDirectory()
            }
        }
    }
    private fun EditText.value() = text.toString().trim()
    private fun option(image: Int, name: String, click: () -> Unit) {
        val item = row().apply {
            background = LiquidGlass.ripple(this@MainActivity, GlassRole.CARD, 22f)
            setPadding(dp(12),dp(14),dp(10),dp(14))
            setOnClickListener { click() }
        }
        fun glyph(id: Int) = ImageView(this).apply { setImageResource(id); setColorFilter(green) }
        item.addView(glyph(image),dp(34),dp(26))
        item.put(text(name,17,ink,true).apply { setPadding(dp(12),0,dp(4),0) },30,1f)
        item.addView(glyph(R.drawable.ic_next),dp(22),dp(22))
        page.put(View(this),10)
        page.put(item)
    }
    private fun settings() {
        page.put(text(getString(R.string.settings),26,ink,true),56)
        option(R.drawable.ic_server,getString(R.string.sip_server)) { configure(true) }
        option(R.drawable.ic_dialpad,getString(R.string.rules)) { configure(false) }
        option(R.drawable.ic_record,getString(R.string.auto_record)) { recordingOptions() }
        option(R.drawable.ic_permissions,getString(R.string.permission_check)) { permissionCheck.show() }
        option(R.drawable.ic_info,getString(R.string.about)) {
            val version = packageManager.getPackageInfo(packageName,0).versionName
            AlertDialog.Builder(this).setTitle("PlainSIP  $version").setIcon(R.mipmap.launcher)
                .setNeutralButton(R.string.source) { _,_ ->
                    val link = "https://github.com/mfreceiver/PlainSIP".toUri()
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW,link)) }.onFailure { toast(link.toString()) }
                }
                .setMessage(R.string.about_text)
                .setNegativeButton(R.string.close,null)
                .setPositiveButton(R.string.check_updates) { _,_ -> updates.check() }
                .create().let { GlassDialogs.show(it, DialogMotion.STANDARD) }
        }
    }

    private fun recordingOptions() {
        val form = column().apply { setPadding(dp(22),dp(8),dp(22),dp(8)) }
        val enabled = Switch(this).apply {
            text = getString(R.string.record_calls)
            textSize = 16f
            setTextColor(ink)
            isChecked = history.automatic
        }
        form.put(enabled,54)
        form.put(text(getString(R.string.expiry),15,green,true),40)
        val periods = listOf(24,48,72,0)
        val choices = RadioGroup(this).apply { orientation = LinearLayout.HORIZONTAL }
        periods.forEach { hours ->
            val choice = RadioButton(this).apply {
                id = View.generateViewId()
                text = if (hours == 0) getString(R.string.never) else hours.toString()
                textSize = 14f
                minWidth = 0
                setPadding(0,0,0,0)
            }
            choices.put(choice,48,1f)
            if (hours == history.hours) choices.check(choice.id)
        }
        form.put(choices)
        form.put(View(this),10)
        form.put(text(getString(R.string.cleanup_help),14,gray))
        form.put(View(this),8)
        form.put(text(getString(R.string.consent),14,gray))
        AlertDialog.Builder(this).setTitle(getString(R.string.auto_record))
            .setView(ScrollView(this).apply { addView(form) })
            .setNegativeButton(getString(R.string.cancel),null).setPositiveButton(getString(R.string.save)) { _,_ ->
                val hours = periods[choices.indexOfChild(choices.findViewById(choices.checkedRadioButtonId)).coerceAtLeast(0)]
                history.configure(enabled.isChecked,hours)
                maintainHistory()
                show(2)
            }.create().let { GlassDialogs.show(it, DialogMotion.STANDARD) }
    }

    private fun configure(server: Boolean) {
        val s = store.read()
        val form = column().apply { setPadding(dp(22),dp(8),dp(22),dp(12)) }
        val read: () -> Settings
        var validate: (Settings) -> Int? = { it.error(server) }
        val result = text("",14,gray)
        if (server) {
            val nickname = form.field(getString(R.string.nickname),s.nickname)
            val uri = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            val host = form.field(getString(R.string.server),s.primary.input,uri)
            val backup = form.field(getString(R.string.backup),s.backup?.input.orEmpty(),uri)
            form.put(text(getString(R.string.address_help),13,gray))
            val user = form.field(getString(R.string.account),s.user)
            val password = form.field(getString(R.string.password),s.password,InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
            password.isSaveEnabled = false
            password.transformationMethod = android.text.method.PasswordTransformationMethod.getInstance()
            password.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            read = {
                val primary = Endpoint.parse(host.value())
                s.copy(nickname=nickname.value(),host=primary.host,port=primary.port,
                    backup=backup.value().takeIf { it.isNotEmpty() }?.let(Endpoint::parse),
                    user=user.value(),password=password.text.toString())
            }
            validate = { draft ->
                val primaryError = draft.primary.error()
                val backupError = if (draft.backup?.error() != null) R.string.invalid_backup else null
                val userError = if (!draft.user.matches(Regex("[a-zA-Z0-9_.-]+"))) R.string.invalid_account else null
                host.error = primaryError?.let { getString(it) }
                backup.error = backupError?.let { getString(it) }
                user.error = userError?.let { getString(it) }
                primaryError ?: backupError ?: userError ?: draft.error()
            }
            var clearingPassword = false
            var passwordCleared = false
            fun changed(field: EditText?) {
                if (clearingPassword) return
                if (field === password) passwordCleared = false
                if (field === host || field === backup || field === user) {
                    if (password.text.isNotEmpty()) {
                        clearingPassword = true
                        password.text.clear()
                        clearingPassword = false
                        passwordCleared = true
                    }
                }
                if (passwordCleared) password.error = getString(R.string.password_cleared)
                if (testedDraft != null && testedDraft != read()) {
                    testedDraft = null
                    testActive = false
                    testing = null
                    val saved = store.read()
                    SipRuntime.endTest(this,saved.takeUnless { store.unreadable })
                    testButton?.apply { isEnabled = true; alpha = 1f }
                }
                result.text = getString(if (passwordCleared) R.string.password_cleared else R.string.changed)
                result.setTextColor(if (passwordCleared) danger else gray)
            }
            listOf(nickname,host,backup,user,password).forEach { field ->
                field.addTextChangedListener(object: android.text.TextWatcher {
                    override fun beforeTextChanged(t: CharSequence?,start: Int,count: Int,after: Int) {}
                    override fun onTextChanged(t: CharSequence?,start: Int,before: Int,count: Int) {}
                    override fun afterTextChanged(t: android.text.Editable?) { changed(field) }
                })
            }
            form.put(View(this),8)
            form.put(result)
        } else {
            val local = form.field(getString(R.string.internal_prefix),s.local,InputType.TYPE_CLASS_PHONE)
            val externalLine = form.field(getString(R.string.external_prefix),s.externalLine,InputType.TYPE_CLASS_PHONE)
            val city = form.field(getString(R.string.city_prefix),s.cityPrefix,InputType.TYPE_CLASS_PHONE)
            form.put(result)
            read = { s.copy(local=local.value(),externalLine=externalLine.value(),cityPrefix=city.value()) }
        }
        val builder = AlertDialog.Builder(this).setTitle(if (server) R.string.sip_server else R.string.rules)
            .setView(ScrollView(this).apply { addView(form) })
            .setNegativeButton(R.string.cancel,null).setPositiveButton(R.string.save,null)
        if (server) builder.setNeutralButton(R.string.test,null)
        val d = GlassDialogs.show(builder.create(), DialogMotion.STANDARD)
        if (server) d.getButton(AlertDialog.BUTTON_NEUTRAL).apply {
            testButton = this
            text = getString(R.string.test)
            setTextColor(green)
            setOnClickListener {
                val draft = read()
                val problem = validate(draft)
                if (problem != null) {
                    result.text = getString(problem)
                    result.setTextColor(danger)
                } else {
                    testedDraft = draft
                    testActive = true
                    testing = result
                    result.text = getString(R.string.testing_connection)
                    result.setTextColor(gray)
                    isEnabled = false
                    alpha = 0.55f
                    register(draft,true)
                }
                result.post { result.requestRectangleOnScreen(android.graphics.Rect(0,0,result.width,result.height)) }
            }
        }
        editor = d
        d.setOnDismissListener {
            if (testedDraft != null || testActive || SipRuntime.testing) {
                val saved = store.read()
                SipRuntime.endTest(this,saved.takeUnless { store.unreadable })
            }
            testedDraft = null
            testActive = false
            testing = null
            testButton = null
            if (editor === d) editor = null
            if (!hasCall && pending == null && !isDestroyed && !isFinishing) {
                show(tab)
                register()
            }
        }
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val next = read()
            val problem = validate(next)
            if (problem != null) { result.text = getString(problem); result.setTextColor(danger); result.requestFocus() }
            else if (store.unreadable && !server) toast(getString(R.string.resave_first))
            else if (!server) {
                runCatching { store.savePrefixes(next.local,next.externalLine,next.cityPrefix) }
                    .onSuccess { d.dismiss() }
                    .onFailure { toast(getString(R.string.save_failed)) }
            } else {
                val toSave = next.copy(persistent=store.read().persistent)
                runCatching { store.save(toSave) }.onSuccess {
                    d.dismiss()
                }.onFailure { toast(getString(R.string.save_failed)) }
            }
        }
    }

    private var playbackButton: ImageButton? = null
    private var playbackBar: View? = null
    private var playbackSeek: SeekBar? = null
    private var playbackTime: TextView? = null
    private var seeking = false
    private val playbackHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val playbackTick = object : Runnable {
        override fun run() {
            val media = player ?: return
            if (!seeking) {
                val pos = runCatching { media.currentPosition }.getOrDefault(0)
                val dur = runCatching { media.duration }.getOrDefault(0).coerceAtLeast(0)
                playbackSeek?.apply { max = dur.coerceAtLeast(1); progress = pos.coerceIn(0,max) }
                playbackTime?.text = "${android.text.format.DateUtils.formatElapsedTime(pos / 1000L)} / ${android.text.format.DateUtils.formatElapsedTime(dur / 1000L)}"
            }
            if (media.isPlaying) playbackHandler.postDelayed(this,200L)
        }
    }

    private fun stopPlayer() {
        playbackHandler.removeCallbacks(playbackTick)
        seeking = false
        player?.release()
        player = null
        playbackButton?.let {
            it.isEnabled = true
            it.alpha = 1f
            playTag(it,false)
        }
        playbackButton = null
        playbackSeek?.progress = 0
        playbackBar?.apply { animate().cancel(); visibility = View.GONE; alpha = 1f; translationY = 0f }
    }

    private fun togglePlayback(e: Entry, control: ImageButton) {
        fun failed() {
            stopPlayer()
            toast(getString(R.string.play_failed))
        }
        val current = player
        if (current != null && playbackButton === control) {
            runCatching {
                val pause = current.isPlaying
                if (pause) current.pause() else current.start()
                playTag(control,!pause)
                playbackHandler.removeCallbacks(playbackTick)
                if (!pause) playbackHandler.post(playbackTick)
            }.onFailure { failed() }
            return
        }
        stopPlayer()
        val media = android.media.MediaPlayer()
        player = media
        playbackButton = control
        control.isEnabled = false
        control.alpha = 0.55f
        runCatching {
            media.setDataSource(history.file(e).absolutePath)
            media.setOnCompletionListener {
                if (it === player) {
                    val bar = playbackBar
                    stopPlayer()
                    bar?.apply {
                        visibility = View.VISIBLE; alpha = 1f
                        animate().cancel()
                        animate().alpha(0f).setDuration(120L).withEndAction { visibility = View.GONE; alpha = 1f }.start()
                    }
                }
            }
            media.setOnErrorListener { _,_,_ -> if (media === player) failed(); true }
            media.setOnPreparedListener {
                if (it === player) runCatching {
                    it.start()
                    control.isEnabled = true
                    control.alpha = 1f
                    playTag(control,true)
                    playbackBar?.apply {
                        animate().cancel(); visibility = View.VISIBLE
                        alpha = 0f; translationY = dp(6).toFloat()
                        animate().alpha(1f).translationY(0f).setDuration(160L).setInterpolator(Motion.standard).start()
                    }
                    playbackHandler.post(playbackTick)
                }.onFailure { failed() }
            }
            media.prepareAsync()
        }.onFailure { failed() }
    }

    private fun single(label: String, size: Int, color: Int, bold: Boolean = false) =
        text(label,size,color,bold).apply {
            setSingleLine()
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

    private fun callLog() {
        page.put(text(getString(R.string.history),26,ink,true),56)
        val entries = history.entries()
        if (entries.isEmpty()) emptyState(R.drawable.ic_history,R.string.history_empty_title,R.string.empty_history)
        val stacked = resources.configuration.fontScale >= 1.3f || resources.configuration.screenWidthDp < 350
        val format = java.text.SimpleDateFormat(if (stacked) "MM/dd\nHH:mm" else "MM/dd  HH:mm",java.util.Locale.getDefault())
        for (entry in entries) {
            var e = entry
            val recorded = history.file(e).length() > 44
            val title = if (e.pickup) getString(R.string.pickup_call) else e.title
            val (image,color,label) = when (e.result) {
                "connected" -> Triple(R.drawable.ic_outgoing,green,R.string.connected)
                "cancelled" -> Triple(R.drawable.ic_cancelled,getColor(R.color.warning),R.string.cancelled)
                "interrupted" -> Triple(R.drawable.ic_interrupted,getColor(R.color.interrupted),R.string.interrupted)
                else -> Triple(R.drawable.ic_unanswered,danger,R.string.unanswered)
            }
            val status = if (e.result == "connected") android.text.format.DateUtils.formatElapsedTime(e.seconds)
                else getString(label)
            val card = column().apply {
                setPadding(dp(10),dp(6),dp(10),dp(6))
                background = cardBackground()
            }
            val line = row()
            line.addView(ImageView(this).apply {
                setImageResource(image)
                setColorFilter(color)
                contentDescription = getString(label)
                setPadding(0,0,dp(8),0)
            },dp(30),dp(22))
            val info = column()
            val headline = row()
            val star = headline.favoriteStar(e.favorite)
            headline.put(single(title,16,ink,true),26,1f)
            info.put(headline)
            val second = row()
            second.put(text(status,13,color),24)
            if (recorded) second.addView(ImageView(this).apply {
                setImageResource(R.drawable.ic_record)
                setColorFilter(green)
                contentDescription = getString(R.string.recorded)
                setPadding(dp(5),0,0,0)
            },dp(21),dp(16))
            val preview = text(e.note,13,gray).apply {
                visibility = if (e.note.isBlank()) View.GONE else View.VISIBLE
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(dp(8),0,0,0)
            }
            second.put(preview,0,1f)
            info.put(second)
            line.put(info,0,1f)
            val date = text(format.format(java.util.Date(e.time)),13,gray).apply {
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                setPadding(dp(8),0,0,0)
            }
            line.put(date)
            card.put(line)
            card.setOnClickListener {
                entryDialog(e,title,status,recorded) { updated ->
                    e = updated
                    star.visibility = if (e.favorite) View.VISIBLE else View.GONE
                    preview.text = e.note
                    preview.visibility = if (e.note.isBlank()) View.GONE else View.VISIBLE
                }
            }
            page.put(View(this),5)
            page.put(card)
        }
    }

    private fun entryDialog(entry: Entry, title: String, status: String, recorded: Boolean, changed: (Entry) -> Unit) {
        var e = entry
        val form = column().apply { setPadding(dp(18),dp(12),dp(18),dp(12)) }
        val header = row()
        header.put(text(title,20,ink,true),48,1f)
        fun favoriteIcon(v: ImageButton) {
            v.setImageResource(if (e.favorite) R.drawable.ic_starred else R.drawable.ic_star)
            v.setColorFilter(if (e.favorite) getColor(R.color.warning) else gray)
            v.isSelected = e.favorite
            v.contentDescription = getString(if (e.favorite) R.string.unfavorite else R.string.keep)
            v.tooltipText = v.contentDescription
        }
        header.put(icon(R.drawable.ic_star,getString(R.string.favorite)) {
            e = e.copy(favorite=!e.favorite)
            history.save(e)
            favoriteIcon(it)
            Motion.bounceStar(it, e.favorite)
            changed(e)
        }.also { favoriteIcon(it) })
        form.put(header)
        if (title != e.number) form.put(text(e.number,16,ink))
        val date = java.text.SimpleDateFormat("yyyy/MM/dd  HH:mm",java.util.Locale.getDefault()).format(java.util.Date(e.time))
        form.put(text("$date  ·  ${getString(e.directionLabel())}  ·  ${e.statusText(this)}",14,gray),32)
        val note = noteEditor(e.note)
        form.put(note)
        val dialog = AlertDialog.Builder(this)
            .setView(ScrollView(this).apply { addView(form) })
            .create().apply { setCanceledOnTouchOutside(true) }
        val controls = row()
        if (e.canCallBack()) controls.cell(icon(R.drawable.ic_call,getString(R.string.call_back,e.number)) {
            dialog.dismiss()
            dial(e.number,title)
        },48)
        if (recorded) {
            controls.cell(icon(R.drawable.ic_play,getString(R.string.play)) { togglePlayback(e,it) },48)
            controls.cell(icon(R.drawable.ic_share,getString(R.string.share)) {
                stopPlayer()
                runCatching { startActivity(RecordingProvider.share(this,e.id)) }
                    .onFailure { toast(getString(R.string.share_failed)) }
            },48)
        }
        form.put(controls)
        if (recorded) {
            val time = text("00:00 / 00:00",12,gray).apply {
                gravity = Gravity.END
                typeface = Typeface.MONOSPACE
                setPadding(dp(8),0,dp(8),0)
            }
            val seek = SeekBar(this).apply {
                progressTintList = ColorStateList.valueOf(green)
                thumbTintList = ColorStateList.valueOf(green)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onStartTrackingTouch(bar: SeekBar) { seeking = true }
                    override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                        if (fromUser) {
                            val dur = bar.max
                            time.text = "${android.text.format.DateUtils.formatElapsedTime(progress / 1000L)} / ${android.text.format.DateUtils.formatElapsedTime(dur / 1000L)}"
                            if (!seeking) try { player?.seekTo(progress) } catch (_: Exception) { }
                        }
                    }
                    override fun onStopTrackingTouch(bar: SeekBar) {
                        seeking = false
                        player?.let { try { it.seekTo(bar.progress) } catch (_: Exception) { } }
                        playbackHandler.removeCallbacks(playbackTick)
                        if (player?.isPlaying == true) playbackHandler.post(playbackTick)
                    }
                })
            }
            val bar = column().apply {
                visibility = View.GONE
                setPadding(0,dp(4),0,0)
                put(seek)
                put(time)
            }
            playbackBar = bar
            playbackSeek = seek
            playbackTime = time
            form.put(bar)
        }
        dialog.setOnDismissListener {
            if (historyDialog === dialog) historyDialog = null
            stopPlayer()
            playbackBar = null
            playbackSeek = null
            playbackTime = null
            val value = note.text.toString()
            if (value != e.note) {
                e = e.copy(note=value)
                history.save(e)
                changed(e)
            }
        }
        historyDialog = dialog
        GlassDialogs.show(dialog, DialogMotion.STANDARD)
    }

    private fun noteEditor(value: String) = EditText(this).apply {
        textSize = 15f
        contentDescription = getString(R.string.note)
        hint = getString(R.string.note_hint)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        gravity = Gravity.TOP or Gravity.START
        background = shape((ink and 0x00ffffff) or 0x0C000000,12)
        setPadding(dp(12),dp(10),dp(12),dp(10))
        minLines = 3
        maxLines = 8
        setText(value)
        setSelection(text.length)
    }

    private fun playTag(tag: ImageButton, active: Boolean) {
        tag.setImageResource(if (active) R.drawable.ic_pause else R.drawable.ic_play)
        tag.contentDescription = getString(if (active) R.string.pause else if (player != null) R.string.resume else R.string.play)
        tag.tooltipText = tag.contentDescription
    }

    private var routeChanged: (() -> Unit)? = null
    private var audioDialog: AlertDialog? = null
    private fun audioDevices() {
        val active = phone ?: return
        val devices = runCatching { active.audioOutputs() }.getOrElse {
            toast(getString(R.string.audio_failed))
            return
        }
        if (devices.isEmpty()) { toast(getString(R.string.audio_failed)); return }
        val builder = AlertDialog.Builder(this).setTitle(R.string.audio_route)
            .setNegativeButton(R.string.cancel,null)
            .setSingleChoiceItems(devices.map { it.label }.toTypedArray(),devices.indexOfFirst { it.selected }) { d,index ->
                d.dismiss()
                if (active !== phone) return@setSingleChoiceItems
                runCatching {
                    if (!active.selectOutput(devices[index].id)) toast(getString(R.string.route_gone))
                    routeChanged?.invoke()
                }.onFailure { toast(getString(R.string.audio_failed)) }
            }
        if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            builder.setNeutralButton(R.string.enable_bluetooth) { _,_ ->
                requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT),PermissionCheck.BLUETOOTH)
            }
        }
        val dialog = GlassDialogs.show(builder.create(), DialogMotion.QUICK)
        audioDialog = dialog
        dialog.setOnDismissListener { if (audioDialog === dialog) audioDialog = null }
    }

    private fun dial(number: String, title: String, fromPad: Boolean = false) {
        updates.cancel()
        if (hasCall || pending != null) { toast(getString(R.string.calling)); return }
        val s = store.read()
        if (store.unreadable) { show(2); toast(getString(R.string.resave_password)); return }
        s.error()?.let { toast(getString(it)); if (editor == null) configure(true); return }
        stopPlayer()
        editor?.dismiss()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pending = Request(number,title,fromPad)
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),1)
            return
        }
        if (!SipRuntime.dial(this,s,number,title,fromPad)) toast(getString(R.string.calling))
    }

    private fun renderCall(call: CallUi?) {
        if (call == null) {
            if (renderedCallId == null) return
            renderedCallId = null
            callScreenMotion.cancelAll()
            callLayoutListener?.let { root.removeOnLayoutChangeListener(it) }; callLayoutListener = null
            updateCallUi = null
            callNoteDialog?.dismiss(); callNoteDialog = null
            keypadDialog?.dismiss(); keypadDialog = null
            audioDialog?.dismiss(); audioDialog = null
            routeChanged = null
            callBack?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }; callBack = null
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            scene.bindBackdrop(navigation,28f); scene.bindBackdrop(dialpadToggle,23f)
            if (pendingTheme) recreate() else show(tab)
            return
        }
        val ringing = call.phase == CallPhase.RINGING
        if (renderedCallId == call.id) {
            updateCallUi?.invoke(call)
            return
        }
        callScreenMotion.cancelAll()
        callNoteDialog?.dismiss(); callNoteDialog = null
        keypadDialog?.dismiss(); keypadDialog = null
        audioDialog?.dismiss(); audioDialog = null
        callLayoutListener?.let { root.removeOnLayoutChangeListener(it) }; callLayoutListener = null
        callBack?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
        callsBack?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }; callsBack = null
        callsTab?.dispose(); callsTab = null
        historyDialog?.dismiss(); editor?.dismiss(); stopPlayer()
        scene.unbindBackdrop(navigation); scene.unbindBackdrop(dialpadToggle)
        renderedCallId = call.id; renderedRinging = ringing
        bottomBar.visibility = View.GONE
        scene.setAmbientActive(false)
        root.removeAllViews(); root.enabledForTabs = false
        applyBottomClearance()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val bars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(0,bars)
        root.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xff195d59.toInt(),0xff103d40.toInt(),0xff0c272e.toInt()))
        val pale = 0xffb7e9de.toInt()
        val panel = 0x2cffffff
        fun center(label: String, size: Int, color: Int = Color.WHITE, bold: Boolean = false) =
            text(label,size,color,bold).apply { gravity = Gravity.CENTER }
        val content = column().apply { gravity = Gravity.CENTER_HORIZONTAL }
        root.put(ScrollView(this).apply { isFillViewport = true; isVerticalScrollBarEnabled = false; addView(content) },0,1f)
        val account = center(call.accountLabel,14,pale)
        content.put(account,54); content.put(View(this),0,1f)
        val avatar = FrameLayout(this).apply {
            background = shape(0x143ce1bb,90)
            addView(ImageView(this@MainActivity).apply {
                background = shape(0x285ff7d8,80); setPadding(dp(23),dp(23),dp(23),dp(23))
                setImageResource(R.drawable.ic_call); setColorFilter(0xffadffea.toInt())
            },FrameLayout.LayoutParams(dp(88),dp(88),Gravity.CENTER))
        }
        val avatarArea = FrameLayout(this)
        val aura = View(this).apply { background = shape(0xff5ff7d8.toInt(), 90); alpha = 0f }
        avatarArea.addView(aura, FrameLayout.LayoutParams(dp(108),dp(108),Gravity.CENTER))
        avatarArea.addView(avatar, FrameLayout.LayoutParams(dp(108),dp(108),Gravity.CENTER))
        content.addView(avatarArea,dp(120),dp(120))
        val name = center(call.entry.title,30).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }
        val number = center(call.entry.number,16,pale)
        val status = center("",16,pale)
        val clock = Chronometer(this).apply { gravity = Gravity.CENTER; textSize = 20f; setTextColor(pale); typeface = Typeface.MONOSPACE }
        val recordingBadge = row().apply { gravity = Gravity.CENTER }
        val recordingDot = View(this).apply { background = shape(getColor(R.color.call_red), 8) }
        recordingBadge.addView(recordingDot, LinearLayout.LayoutParams(dp(7), dp(7)).apply { marginEnd = dp(6) })
        recordingBadge.put(center(getString(R.string.recording),14,Color.WHITE,true))
        val statusArea = FrameLayout(this)
        statusArea.addView(status, FrameLayout.LayoutParams(-1, dp(44)))
        statusArea.addView(clock, FrameLayout.LayoutParams(-1, dp(44)))
        content.put(name,60); content.put(number,30); content.put(statusArea,44); content.put(recordingBadge)
        content.put(View(this),0,1.75f)
        val controls = column()
        val upper = row(); val lower = row(); val incomingActions = row()
        fun background(color: Int) = LiquidGlass.ripple(this,GlassRole.CALL_CONTROL,48f,color)
        fun LinearLayout.control(id: Int, label: Int, size: Int = 62, color: Int = panel, action: (ImageButton) -> Unit): ImageButton {
            val cell = FrameLayout(this@MainActivity)
            val button = icon(id,getString(label),Color.WHITE,color,action).apply { background = background(color) }
            Motion.attachPressScale(button, if (size == 78) .97f else .94f)
            cell.addView(button,FrameLayout.LayoutParams(dp(size),dp(size),Gravity.CENTER))
            put(cell,if (size == 78) 90 else 78,1f)
            return button
        }
        fun toggle(button: ImageButton, on: Boolean, description: String) {
            button.isSelected = on; button.setColorFilter(if (on) 0xff103d40.toInt() else Color.WHITE)
            button.background = background(if (on) Color.WHITE else panel)
            button.contentDescription = description; button.tooltipText = description
        }
        var mute: ImageButton? = null; var record: ImageButton? = null; var note: ImageButton? = null
        var device: ImageButton? = null; var keypad: ImageButton? = null
        var noteDot: View? = null
        incomingActions.control(R.drawable.ic_hangup,R.string.decline,78,getColor(R.color.call_red)) { SipRuntime.decline(call.id) }
        incomingActions.control(R.drawable.ic_call,R.string.answer,78,green) { requestAnswer(call.id) }
        run {
            mute = upper.control(R.drawable.ic_mic,R.string.mute) { SipRuntime.setMuted(call.id,!it.isSelected) }
            record = upper.control(R.drawable.ic_record,R.string.recording) {
                if (!SipRuntime.toggleRecording(call.id)) toast(getString(R.string.record_failed))
            }
            val noteButton = upper.control(R.drawable.ic_note,R.string.note) {
                if (callNoteDialog != null) return@control
                val current = SipRuntime.currentCall()?.takeIf { it.id == call.id } ?: return@control
                val editor = noteEditor(current.entry.note)
                editor.addTextChangedListener(object : android.text.TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { SipRuntime.updateNote(call.id,s?.toString() ?: "") }
                    override fun afterTextChanged(s: android.text.Editable?) {}
                })
                val form = column().apply { setPadding(dp(22),dp(8),dp(22),0); put(editor) }
                val dialog = AlertDialog.Builder(this).setTitle(R.string.note).setView(ScrollView(this).apply { addView(form) }).setPositiveButton(R.string.save,null).create()
                dialog.setOnDismissListener { if (callNoteDialog === dialog) callNoteDialog = null }
                callNoteDialog = dialog; GlassDialogs.show(dialog, DialogMotion.STANDARD); editor.requestFocus()
            }
            note = noteButton
            noteDot = View(this).apply {
                background = shape(pale,8)
                visibility = View.GONE
            }
            (noteButton.parent as FrameLayout).addView(noteDot,FrameLayout.LayoutParams(dp(8),dp(8),Gravity.TOP or Gravity.END).apply {
                topMargin = dp(8); marginEnd = dp(18)
            })
            device = lower.control(R.drawable.ic_speaker,R.string.audio_route) { audioDevices() }
            lower.control(R.drawable.ic_hangup,R.string.hangup,78,getColor(R.color.call_red)) { SipRuntime.hangup(call.id) }
            keypad = lower.control(R.drawable.ic_dialpad,R.string.call_keypad) {
                if (keypadDialog != null) return@control
                val keys = column().apply { setPadding(dp(16),0,dp(16),dp(8)) }
                for (line in listOf("123","456","789","*0#")) {
                    val keyRow = row()
                    for (digit in line) {
                        val key = button(digit.toString(),mint,green,22) {
                            if (SipRuntime.phone(call.id)?.sendDtmf(digit) != true) toast(getString(R.string.tone_failed))
                        }.apply { background = ripple(mint, 24); setPadding(0,0,0,0) }
                        keyRow.cell(FrameLayout(this).apply {
                            addView(key, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER))
                        },48)
                    }
                    keys.put(keyRow)
                }
                val dialog = AlertDialog.Builder(this).setTitle(R.string.call_keypad).setView(ScrollView(this).apply { addView(keys) }).setPositiveButton(android.R.string.ok,null).create()
                dialog.setOnDismissListener { if (keypadDialog === dialog) keypadDialog = null }
                keypadDialog = dialog; GlassDialogs.show(dialog, DialogMotion.QUICK)
            }
        }
        controls.put(upper)
        val gap = View(this); controls.put(gap,34)
        controls.put(lower)
        val grid = FrameLayout(this)
        grid.addView(controls,FrameLayout.LayoutParams(-1,-2,Gravity.CENTER))
        grid.addView(incomingActions,FrameLayout.LayoutParams(-1,-2,Gravity.CENTER))
        root.put(grid)
        val bottom = View(this); root.put(bottom,0,0.28f)
        fun fitCall(width: Int) {
            val compact = landscape || resources.configuration.screenHeightDp < 480 || resources.configuration.fontScale >= 1.3f
            avatarArea.visibility = if (compact || resources.configuration.screenHeightDp < 630) View.GONE else View.VISIBLE
            callScreenMotion.ringing(aura, renderedRinging && avatarArea.visibility == View.VISIBLE)
            account.visibility = if (compact) View.GONE else View.VISIBLE
            number.visibility = if (compact || call.entry.title == call.entry.number) View.GONE else View.VISIBLE
            name.text = if (compact && call.entry.title != call.entry.number) "${call.entry.title}  ·  ${call.entry.number}" else call.entry.title
            name.textSize = if (compact) 20f else 30f
            name.minimumHeight = dp(if (compact) 34 else 60)
            name.layoutParams = name.layoutParams.apply { height = dp(if (compact) 34 else 60) }
            if (width > 0) controls.layoutParams = controls.layoutParams.apply { this.width = minOf(width,dp(356)) }
            gap.layoutParams = gap.layoutParams.apply { height = dp(if (compact) 4 else 34) }
            if (width > 0) incomingActions.layoutParams = incomingActions.layoutParams.apply { this.width = minOf(width,dp(356)) }
            bottom.visibility = if (compact) View.GONE else View.VISIBLE
        }
        fitCall(0)
        callLayoutListener = View.OnLayoutChangeListener { _,l,t,r,b,ol,ot,orr,ob ->
            if (r-l != orr-ol || b-t != ob-ot) grid.post { if (grid.isAttachedToWindow) fitCall(grid.width) }
        }.also { root.addOnLayoutChangeListener(it); grid.addOnLayoutChangeListener(it) }
        callBack = android.window.OnBackInvokedCallback { moveTaskToBack(true) }.also {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,it)
        }
        var shownRinging: Boolean? = null
        var clockBase = 0L
        var previousMute: Boolean? = null
        var previousRecord: Boolean? = null
        updateCallUi = { current ->
            val ending = current.phase == CallPhase.ENDING
            if (ending && shownRinging == null) {
                renderedRinging = false
                controls.animate().cancel(); incomingActions.animate().cancel()
                incomingActions.visibility = View.GONE
                controls.visibility = View.GONE
                callScreenMotion.ringing(aura, false)
            } else {
                val nowRinging = if (ending) shownRinging ?: ringing else current.phase == CallPhase.RINGING
                if (shownRinging == null || (!ending && shownRinging != nowRinging)) {
                    val previousRinging = shownRinging
                    shownRinging = nowRinging
                    renderedRinging = nowRinging
                    controls.animate().cancel(); incomingActions.animate().cancel()
                    incomingActions.visibility = if (nowRinging) View.VISIBLE else View.GONE
                    controls.visibility = if (nowRinging) View.GONE else View.VISIBLE
                    controls.alpha = 1f; controls.translationY = 0f; incomingActions.alpha = 1f
                    if (previousRinging == true && !nowRinging && Motion.enabled()) {
                        controls.alpha = 0f; controls.translationY = dp(8).toFloat()
                        controls.animate().alpha(1f).translationY(0f).setDuration(160L).setInterpolator(Motion.standard).start()
                    }
                    callScreenMotion.ringing(aura, nowRinging && avatarArea.visibility == View.VISIBLE)
                }
                if (!ending) callScreenMotion.ringing(aura, nowRinging && avatarArea.visibility == View.VISIBLE)
            }
            fun disableControls(group: ViewGroup) {
                for (i in 0 until group.childCount) {
                    val child = group.getChildAt(i)
                    child.isEnabled = false
                    if (child is ViewGroup) disableControls(child)
                }
            }
            if (ending) {
                renderedRinging = false
                callScreenMotion.ringing(aura, false)
                disableControls(grid)
                grid.animate().alpha(.65f).setDuration(100L).start()
            }
            status.text = current.status.ifBlank { if (current.phase == CallPhase.RINGING) getString(R.string.incoming_call) else "" }
            callScreenMotion.clock(status, clock, current.connectedAt > 0L)
            if (clockBase != current.connectedAt) {
                clockBase = current.connectedAt
                if (clockBase > 0L) { clock.base = clockBase; clock.start() } else clock.stop()
            }
            recordingBadge.visibility = if (current.recording) View.VISIBLE else View.GONE
            callScreenMotion.recording(recordingDot, current.recording && !ending)
            fun stateFeedback(view: View?, before: Boolean?, after: Boolean) {
                if (view != null && before != null && before != after && Motion.enabled()) {
                    view.animate().cancel(); view.scaleX = .94f; view.scaleY = .94f
                    view.animate().scaleX(1f).scaleY(1f).setDuration(Motion.STATE).setInterpolator(Motion.standard).start()
                }
            }
            stateFeedback(mute, previousMute, current.muted); previousMute = current.muted
            stateFeedback(record, previousRecord, current.recording); previousRecord = current.recording
            mute?.let { toggle(it,current.muted,getString(if (current.muted) R.string.unmute else R.string.mute)); it.setImageResource(if (current.muted) R.drawable.ic_muted else R.drawable.ic_mic); it.isEnabled = current.streamsReady; it.alpha = if (it.isEnabled) 1f else 0.55f }
            record?.let { it.isEnabled = current.recording || current.canRecord; it.alpha = if (it.isEnabled) 1f else 0.55f; it.setImageResource(if (current.recording) R.drawable.ic_stop else R.drawable.ic_record); it.setColorFilter(if (current.recording) getColor(R.color.call_red) else Color.WHITE); it.background = background(if (current.recording) Color.WHITE else panel); it.contentDescription = getString(if (current.recording) R.string.record_active else if (current.recordingStopped) R.string.record_stopped else R.string.start_recording); it.tooltipText = it.contentDescription }
            noteDot?.let { callScreenMotion.note(it, current.entry.note.isNotBlank()) }
            note?.let { it.contentDescription = getString(if (current.entry.note.isNotBlank()) R.string.note_present else R.string.note); it.tooltipText = it.contentDescription; it.setColorFilter(if (current.entry.note.isNotBlank()) pale else Color.WHITE) }
            keypad?.let { it.isEnabled = current.streamsReady; it.alpha = if (it.isEnabled) 1f else 0.55f; if (!it.isEnabled) keypadDialog?.dismiss() }
            routeChanged = { SipRuntime.phone(call.id)?.let { active -> device?.let { button -> button.setImageResource(R.drawable.ic_speaker); val route = runCatching { active.audioOutputs().firstOrNull { it.selected }?.label }.getOrNull(); toggle(button,active.speakerEnabled,listOfNotNull(getString(R.string.audio_route),route).joinToString(" · ")) } } }
            routeChanged?.invoke()
            if (ending) disableControls(grid)
        }
        updateCallUi?.invoke(call)
    }

    override fun onRequestPermissionsResult(code: Int, names: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code,names,results)
        if (code == PermissionCheck.ANSWER) {
            answerPermissionRequested = false
            val id = pendingAnswerId
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                if (id != null && resumed) requestAnswer(id)
            } else {
                pendingAnswerId = null
                toast(getString(R.string.mic_required))
            }
            return
        }
        if (code == PermissionCheck.BLUETOOTH) {
            if (hasCall) {
                if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED)
                    runCatching { phone?.refreshDevices() }.onFailure { toast(getString(R.string.audio_failed)) }
                audioDevices()
            }
            return
        }
        if (code == PermissionCheck.INITIAL || code == PermissionCheck.REVIEW) {
            if (code == PermissionCheck.REVIEW) permissionCheck.show()
            if (android.os.Build.VERSION.SDK_INT >= 37 && Manifest.permission.ACCESS_LOCAL_NETWORK in names &&
                checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED)
                register()
            return
        }
        if (code != 1) return
        val request = pending ?: return
        pending = null
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            if (!getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled())
                toast(getString(R.string.notifications_off))
            dial(request.number,request.title,request.fromPad)
        }
        else {
            if (pendingTheme) recreate()
            toast(getString(R.string.mic_required))
        }
    }

    override fun onDestroy() {
        transitionGeneration++
        root.getChildAt(0)?.animate()?.cancel()
        swipeSnapAnimator?.cancel()
        sidePlus.animate().cancel(); sideDialpad.animate().cancel()
        sideColorAnimator?.cancel()
        callScreenMotion.cancelAll()
        scene.setAmbientPaused(false)
        updates.cancel()
        callsBack?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
        callsTab?.dispose()
        connectionDialog.dismiss()
        scene.unbindBackdrop(navigation)
        scene.unbindBackdrop(dialpadToggle)
        unsubscribe?.invoke()
        unsubscribe = null
        unsubscribeCall?.invoke(); unsubscribeCall = null
        unsubscribeEnded?.invoke(); unsubscribeEnded = null
        callBack?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
        SipRuntime.setUiVisible(this,false)
        super.onDestroy()
    }
}
