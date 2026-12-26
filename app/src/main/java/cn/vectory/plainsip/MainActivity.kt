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
import android.os.SystemClock
import android.text.InputType
import android.view.*
import android.widget.*

class MainActivity : Activity() {
    private val store by lazy { Store(this) }
    private val updates by lazy { Updates(this) { foreground && phone == null && pending == null } }
    private val contacts by lazy { store.contacts() }
    private var tab = 1
    private var digits = ""
    private var phone: Phone? = null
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
    private lateinit var dialpadToggle: ImageView
    private var callsTab: CallsTab? = null
    private var callsState = CallsState()
    private var registrationSnapshot = RegistrationSnapshot(Registration.IDLE)
    private var safeBottom = 0
    private var contactsFab: View? = null
    private var screenPage: View? = null
    private var callsBack: android.window.OnBackInvokedCallback? = null
    private val connectionDialog by lazy {
        ConnectionStatusDialog(this, store, { configure(true) }, { permissionCheck.show() }, { register(refresh = true) })
    }
    private val permissionCheck by lazy { PermissionCheck(this) }
    private var historyDialog: AlertDialog? = null
    private lateinit var page: LinearLayout
    private val overlay by lazy { CallOverlay(applicationContext) }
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
        if (!foreground || phone != null || (store.unreadable && testing == null)) return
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
        scene.setAmbientActive(phone == null)
        SipRuntime.setUiVisible(this,true)
        unsubscribe = SipRuntime.observe(this) { snapshot ->
            registrationSnapshot = snapshot
            callsTab?.updateRegistration(snapshot)
            registration = snapshot.state
            detail = snapshot.detail
            onBackup = snapshot.onBackup
            renderRegistration()
        }
        overlay.hide()
        maintainHistory()
        val saved = store.read()
        if (!store.unreadable && saved.error() == null && saved.persistent) syncRegistration(saved)
        register(saved)
    }
    private fun maintainHistory() {
        history.maintain {
            runOnUiThread {
                if (!isDestroyed && !isFinishing && tab == 1 && historyDialog == null && phone == null && player == null) callsTab?.refreshHistory()
            }
        }
    }
    override fun onStop() {
        foreground = false
        scene.setAmbientActive(false)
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
        SipRuntime.setUiVisible(this,false)
        if (phone != null) overlay.show()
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
                            .setPositiveButton(R.string.retry) { _,_ -> register(refresh=true) }.show()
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
        root.setPadding(root.paddingLeft, root.paddingTop, root.paddingRight, if (phone != null) safeBottom + dp(8) else 0)
        if (phone != null) return
        when (tab) {
            1 -> callsTab?.setBottomInset(safeBottom + dp(78))
            0, 2 -> screenPage?.let { page ->
                page.setPadding(page.paddingLeft, page.paddingTop, page.paddingRight, safeBottom + dp(if (tab == 0) 152 else 82))
            }
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        lastConfig.setTo(resources.configuration)
        scene = GlassScene(this)
        root = SwipeTabs(this)
        navigation = GlassNavigation(this) { index ->
            if (phone == null && pending == null) {
                if (index != tab) show(index)
            }
        }
        dialpadToggle = ImageView(this).apply {
            setImageResource(R.drawable.ic_dialpad)
            scaleType = ImageView.ScaleType.CENTER
            background = LiquidGlass.ripple(this@MainActivity, GlassRole.FLOATING, 23f)
            setOnClickListener { callsTab?.setCollapsed(!callsState.collapsed) }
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
        root.canSwipe = { delta -> phone == null && pending == null && historyDialog == null && editor == null && tab + delta in 0..2 }
        root.switch = { delta -> if (tab + delta in 0..2 && phone == null && pending == null) show(tab + delta) }
        root.progress = { offset -> navigation.setPagePosition(tab + offset) }
        root.settled = { navigation.select(tab, true) }
        fun applyInsets(i: WindowInsets) {
            val bars = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val side = dp(if (resources.configuration.screenWidthDp < 370) 8 else 16)
            safeBottom = bars.bottom
            root.setPadding(side + bars.left, bars.top, side + bars.right, root.paddingBottom)
            (bottomBar.layoutParams as FrameLayout.LayoutParams).apply { bottomMargin = safeBottom + dp(12) }.also { bottomBar.layoutParams = it }
            contactsFab?.let { fab -> (fab.layoutParams as FrameLayout.LayoutParams).apply { bottomMargin = safeBottom + dp(82); rightMargin = side + bars.right }.also { fab.layoutParams = it } }
            applyBottomClearance()
        }
        applyInsets(windowManager.currentWindowMetrics.windowInsets)
        scene.setOnApplyWindowInsetsListener { _, i -> applyInsets(i); i }
        setContentView(scene)
        scene.requestApplyInsets()
        val savedTab = state?.getInt("tab") ?: 1
        tab = if (state != null && state.getInt("tabSchema", 1) < 2) when (savedTab) { 3 -> 2; 2 -> 1; else -> savedTab } else savedTab.coerceIn(0, 2)
        digits = state?.getString("digits") ?: ""
        callsState = CallsState(state?.getString("callsDigits") ?: digits, state?.getBoolean("callsCollapsed") ?: false,
            state?.getString("callsFirstEntryId"), state?.getInt("callsFirstOffsetPx") ?: 0)
        show(tab)
        if (state == null && intent.action != QUICK_CALL) permissionCheck.firstLaunch()
        if (state == null && !intent.hasCategory(Intent.CATEGORY_LAUNCHER) &&
            intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) consume(intent)
    }

    override fun onConfigurationChanged(config: android.content.res.Configuration) {
        super.onConfigurationChanged(config)
        val themeChanged = config.isNightModeActive != lastConfig.isNightModeActive || config.fontScale != lastConfig.fontScale
        val rotated = config.orientation != lastConfig.orientation || config.screenWidthDp != lastConfig.screenWidthDp || config.screenHeightDp != lastConfig.screenHeightDp
        lastConfig.setTo(config)
        if (themeChanged) {
            if (phone == null && pending == null) recreate() else pendingTheme = true
        } else if (rotated) {
            root.requestApplyInsets()
            if (phone == null && pending == null && editor == null && historyDialog == null && tab in 1..2) show(tab)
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
        super.onSaveInstanceState(out)
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        consume(intent)
    }
    private fun consume(intent: Intent) {
        if (phone != null || pending != null) { toast(getString(R.string.calling)); return }
        when (intent.action) {
            OPEN_CONTACTS -> show(0)
            QUICK_CALL -> {
                intent.action = null
                val id = intent.getIntExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID,-1)
                if (id !in PickupWidget.ids(this)) return
                val c = store.selected(id) ?: return
                dial(c.dial(store.read()),c.name)
            }
        }
    }
    private fun updateDialpadToggle() {
        dialpadToggle.setColorFilter(if (callsState.collapsed) ink else green)
        dialpadToggle.contentDescription = getString(if (callsState.collapsed) R.string.dialpad_expand else R.string.dialpad_collapse)
        dialpadToggle.tooltipText = dialpadToggle.contentDescription
    }

    private fun show(index: Int) {
        val previous = tab
        if (currentFocus is EditText) window.insetsController?.hide(WindowInsets.Type.ime())
        callsBack?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
        callsBack = null
        callsTab?.dispose()
        callsTab = null
        screenPage = null
        contactsFab?.let { scene.unbindBackdrop(it); scene.overlays.removeView(it) }
        contactsFab = null
        root.enabledForTabs = true
        historyDialog?.dismiss()
        tab = index.coerceIn(0, 2)
        stopPlayer()
        root.removeAllViews()
        badge = null
        root.setBackgroundColor(Color.TRANSPARENT)
        bottomBar.visibility = if (phone == null) View.VISIBLE else View.GONE
        dialpadToggle.visibility = if (tab == 1) View.VISIBLE else View.INVISIBLE
        dialpadToggle.isEnabled = tab == 1
        dialpadToggle.isClickable = tab == 1
        dialpadToggle.isFocusable = tab == 1
        updateDialpadToggle()
        navigation.select(tab, true)
        scene.setAmbientActive(foreground)
        val lightBars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(if (resources.configuration.isNightModeActive) 0 else lightBars, lightBars)
        if (tab == 1) {
            callsTab = CallsTab(this, scene, history, object : CallsActions {
                override fun dial(number: String, title: String, fromPad: Boolean) = this@MainActivity.dial(number, title, fromPad)
                override fun configureServer() = configure(true)
                override fun showConnectionStatus() = connectionDialog.show()
                override fun openEntry(entry: Entry, changed: (Entry) -> Unit) {
                    val title = if (entry.pickup) getString(R.string.pickup_call) else entry.title
                    val label = when (entry.result) { "cancelled" -> R.string.cancelled; "interrupted" -> R.string.interrupted; else -> R.string.unanswered }
                    val status = if (entry.result == "connected") android.text.format.DateUtils.formatElapsedTime(entry.seconds) else getString(label)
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
            page = column().apply { setPadding(dp(4), dp(if (landscape) 2 else 12), dp(4), safeBottom + dp(if (tab == 0) 152 else 82)) }
            screenPage = page
            root.put(ScrollView(this).apply { isFillViewport = true; addView(page) }, 0, 1f)
            if (tab == 0) directory() else settings()
        }
        applyBottomClearance()
        val incoming = if (tab == 1) callsTab?.root else screenPage?.parent as? View
        if (previous != tab && phone == null && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            incoming?.apply {
                alpha = 0.25f
                translationX = dp(if (previous < tab) 22 else -22).toFloat()
                animate().alpha(1f).translationX(0f).setDuration(190L)
                    .setInterpolator(android.view.animation.DecelerateInterpolator())
                    .withEndAction { scene.invalidateBackdrop() }.start()
            }
        }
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

    private fun directory() {
        val header = row()
        header.put(text(getString(R.string.contacts),26,ink,true),56,1f)
        val fab = icon(R.drawable.ic_plus,getString(R.string.add_contact)) { edit(null) }.apply {
            background = LiquidGlass.ripple(this@MainActivity, GlassRole.FLOATING, 28f)
        }
        contactsFab = fab
        scene.overlays.addView(fab, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.BOTTOM or Gravity.END).apply {
            bottomMargin = safeBottom + dp(82); rightMargin = dp(16)
        })
        scene.bindBackdrop(fab, 28f)
        page.put(header)
        if (contacts.isEmpty()) emptyState(R.drawable.ic_contacts,R.string.empty_contacts,R.string.contact_help)
        val sorted = contacts.sortedForDisplay()
        sorted.forEach { c ->
            val line = row().apply {
                background = cardBackground()
                setPadding(dp(12),0,dp(6),0)
                setOnClickListener { detail(c) }
            }
            line.put(column().apply {
                gravity = Gravity.CENTER_VERTICAL
                put(row().apply {
                    if (c.pinned) favoriteStar(true)
                    put(single(c.name,18,ink,true),0,1f)
                })
                val tint = when (c.category) {
                    Category.DIRECT -> green
                    Category.INTERNAL -> getColor(R.color.internal_tag)
                    Category.EXTERNAL -> getColor(R.color.interrupted)
                    Category.CITY -> getColor(R.color.warning)
                }
                put(row().apply {
                    put(text(getString(c.category.label),12,tint,true).apply {
                        background = shape((tint and 0xffffff) or 0x18000000,6)
                        setPadding(dp(6),0,dp(6),0)
                    },20)
                    put(single(c.number,15,gray).apply { setPadding(dp(8),0,0,0) },0,1f)
                })
            },58,1f)
            line.put(icon(R.drawable.ic_call,getString(R.string.call_name,c.name)) { dial(c.dial(store.read()),c.name) })
            page.put(line)
            (line.layoutParams as LinearLayout.LayoutParams).topMargin = dp(5)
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
            setPadding(dp(22),dp(12),dp(22),dp(24))
            put(text("${getString(c.category.label)} · ${c.number}",16,gray).apply {
                gravity = Gravity.CENTER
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
        dialog = AlertDialog.Builder(this).setTitle(c.name).setView(content).show()
        dialog.setCanceledOnTouchOutside(true)
        LiquidGlass.styleDialog(dialog)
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
        val form = column().apply { setPadding(dp(22),dp(12),dp(22),0) }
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
            val draft = Contact(name.value(),kind,number.value(),c?.pinned == true,c?.id ?: "")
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
        val pin = CheckBox(this).apply {
            text = getString(R.string.pin)
            isChecked = c?.pinned == true
        }
        form.put(pin,52)
        val builder = AlertDialog.Builder(this).setTitle(if (c == null) getString(R.string.add_contact) else getString(R.string.edit_contact))
            .setView(ScrollView(this).apply { addView(form) })
            .setNegativeButton(getString(R.string.cancel),null).setPositiveButton(getString(R.string.save),null)
        if (c != null) builder.setNeutralButton(getString(R.string.delete),null)
        val dialog = builder.show().also { LiquidGlass.styleDialog(it) }
        if (c != null) dialog.getButton(AlertDialog.BUTTON_NEUTRAL).apply {
            setTextColor(danger)
            setOnClickListener {
                AlertDialog.Builder(this@MainActivity).setMessage(listOf(getString(R.string.confirm_contact,c.name),
                    if (store.hasWidget(c.id)) getString(R.string.widget_delete_warning) else "").filter { it.isNotBlank() }.joinToString("\n\n"))
                    .setNegativeButton(getString(R.string.cancel),null).setPositiveButton(getString(R.string.delete)) { _,_ ->
                        contacts.remove(c); dialog.dismiss(); saveDirectory()
                    }.show().also {
                        LiquidGlass.styleDialog(it)
                        it.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(danger)
                    }
            }
        }
        editor = dialog
        dialog.setOnDismissListener { if (editor === dialog) editor = null }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val selected = categories.indexOfChild(categories.findViewById(categories.checkedRadioButtonId)).coerceAtLeast(0)
            val item = Contact(name.value(),Category.entries[selected],number.value(),
                pin.isChecked,c?.id ?: java.util.UUID.randomUUID().toString())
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
                .show().also { LiquidGlass.styleDialog(it) }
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
            }.show().also { LiquidGlass.styleDialog(it) }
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
            form.put(text(getString(R.string.test_help),13,gray))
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
        val d = builder.show().also { LiquidGlass.styleDialog(it) }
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
            if (phone == null && pending == null && !isDestroyed && !isFinishing) {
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
        playbackBar?.visibility = View.GONE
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
            media.setOnCompletionListener { if (it === player) stopPlayer() }
            media.setOnErrorListener { _,_,_ -> if (media === player) failed(); true }
            media.setOnPreparedListener {
                if (it === player) runCatching {
                    it.start()
                    control.isEnabled = true
                    control.alpha = 1f
                    playTag(control,true)
                    playbackBar?.visibility = View.VISIBLE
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
            changed(e)
        }.also { favoriteIcon(it) })
        form.put(header)
        if (title != e.number) form.put(text(e.number,16,ink))
        val date = java.text.SimpleDateFormat("yyyy/MM/dd  HH:mm",java.util.Locale.getDefault()).format(java.util.Date(e.time))
        form.put(text("$date  ·  $status",14,gray),32)
        val note = noteEditor(e.note)
        form.put(note)
        val dialog = AlertDialog.Builder(this)
            .setView(ScrollView(this).apply { addView(form) })
            .create().apply { setCanceledOnTouchOutside(true) }
        val controls = row()
        controls.cell(icon(R.drawable.ic_call,getString(R.string.call_back,e.number)) {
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
        dialog.show()
        LiquidGlass.styleDialog(dialog)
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
        val dialog = builder.show().also { LiquidGlass.styleDialog(it) }
        audioDialog = dialog
        dialog.setOnDismissListener { if (audioDialog === dialog) audioDialog = null }
    }

    private fun dial(number: String, title: String, fromPad: Boolean = false) {
        if (phone != null || pending != null) { toast(getString(R.string.calling)); return }
        updates.cancel()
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
        overlay.update(getString(R.string.calling),0L)
        var entry = history.begin(title,number,false)
        var openNote: EditText? = null
        var callNoteDialog: AlertDialog? = null
        var keypadDialog: AlertDialog? = null
        val automatic = history.automatic
        val audio = history.capture(entry)
        callsBack?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
        callsBack = null
        callsTab?.dispose(); callsTab = null
        screenPage = null
        contactsFab?.let { scene.unbindBackdrop(it); scene.overlays.removeView(it) }; contactsFab = null
        scene.unbindBackdrop(navigation)
        scene.unbindBackdrop(dialpadToggle)
        bottomBar.visibility = View.GONE
        scene.setAmbientActive(false)
        root.removeAllViews()
        root.enabledForTabs = false
        root.setPadding(root.paddingLeft, root.paddingTop, root.paddingRight, safeBottom + dp(8))
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val lightBars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(0,lightBars)
        root.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xff195d59.toInt(),0xff103d40.toInt(),0xff0c272e.toInt()))
        val pale = 0xffb7e9de.toInt()
        val panel = 0x2cffffff
        fun center(label: String,size: Int,color: Int = Color.WHITE,bold: Boolean = false) =
            text(label,size,color,bold).apply { gravity = Gravity.CENTER }
        val state = center(getString(R.string.calling_progress),16,pale)
        val clock = Chronometer(this).apply {
            gravity = Gravity.CENTER
            textSize = 20f
            setTextColor(pale)
            typeface = Typeface.MONOSPACE
            visibility = View.GONE
        }
        val content = column().apply { gravity = Gravity.CENTER_HORIZONTAL }
        root.put(ScrollView(this).apply { isFillViewport = true; addView(content) },0,1f)
        val account = center("${s.serverLabel}   ·   ${s.user}",14,pale)
        content.put(account,54)
        content.put(View(this),0,1f)
        val avatar = FrameLayout(this).apply {
            background = shape(0x143ce1bb,90)
            val inner = ImageView(this@MainActivity).apply {
                background = shape(0x285ff7d8,80)
                setPadding(dp(23),dp(23),dp(23),dp(23))
                setImageResource(R.drawable.ic_call)
                setColorFilter(0xffadffea.toInt())
            }
            addView(inner,FrameLayout.LayoutParams(dp(88),dp(88),Gravity.CENTER))
        }
        content.addView(avatar,dp(108),dp(108))
        val name = center(title,30).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }
        val numberLabel = center(number,16,pale)
        content.put(name,60)
        content.put(numberLabel,30)
        content.put(state,44)
        content.put(clock,44)
        val recordingBadge = center(getString(R.string.recording),14,Color.WHITE,true).apply { visibility = View.GONE }
        content.put(recordingBadge)
        content.put(View(this),0,1.75f)
        val controls = column()
        fun controlBackground(color: Int) = LiquidGlass.ripple(this, GlassRole.CALL_CONTROL, 48f, color)
        val upper = row()
        val lower = row()
        fun LinearLayout.control(id: Int, label: Int, size: Int = 62, color: Int = panel,
                                 action: (ImageButton) -> Unit): ImageButton {
            val cell = FrameLayout(this@MainActivity)
            val button = icon(id,getString(label),Color.WHITE,color,action).apply {
                background = controlBackground(color)
            }
            cell.addView(button,FrameLayout.LayoutParams(dp(size),dp(size),Gravity.CENTER))
            put(cell,if (this === upper) 64 else 78,1f)
            return button
        }
        fun toggle(v: ImageButton,on: Boolean,description: String) {
            v.isSelected = on
            v.setColorFilter(if (on) 0xff103d40.toInt() else Color.WHITE)
            v.background = controlBackground(if (on) Color.WHITE else panel)
            v.contentDescription = description
            v.tooltipText = description
        }
        val mute = upper.control(R.drawable.ic_mic,R.string.mute) {
            val on = !it.isSelected
            if (phone?.mute(on) == true) {
                toggle(it,on,if (on) getString(R.string.unmute) else getString(R.string.mute))
                it.setImageResource(if (on) R.drawable.ic_muted else R.drawable.ic_mic)
            }
        }
        mute.isEnabled = false
        mute.alpha = 0.55f
        val record = upper.control(R.drawable.ic_record,R.string.recording) {}
        lateinit var noteButton: ImageButton
        noteButton = upper.control(R.drawable.ic_note,R.string.note) {
            if (callNoteDialog != null) return@control
            val note = noteEditor(entry.note)
            openNote = note
            val form = column().apply {
                setPadding(dp(22),dp(8),dp(22),0)
                put(note)
            }
            val dialog = AlertDialog.Builder(this).setTitle(R.string.note)
                .setView(ScrollView(this).apply { addView(form) }).setPositiveButton(R.string.save,null).create()
            dialog.setOnDismissListener {
                if (openNote === note) {
                    val value = note.text.toString()
                    if (value != entry.note) {
                        entry = entry.copy(note=value)
                        history.save(entry)
                    }
                    openNote = null
                    noteButton.contentDescription = getString(if (entry.note.isNotBlank()) R.string.note_present else R.string.note)
                    noteButton.tooltipText = noteButton.contentDescription
                    noteButton.setColorFilter(if (entry.note.isNotBlank()) pale else Color.WHITE)
                }
                callNoteDialog = null
            }
            callNoteDialog = dialog
            note.requestFocus()
            dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
            dialog.show()
            LiquidGlass.styleDialog(dialog)
        }
        val device = lower.control(R.drawable.ic_headset,R.string.audio_route) { audioDevices() }
        routeChanged = {
            phone?.let { active ->
                device.setImageResource(active.outputIconRes)
                val route = runCatching { active.audioOutputs().firstOrNull { it.selected }?.label }.getOrNull()
                toggle(device,active.speakerEnabled,listOfNotNull(getString(R.string.audio_route),route).joinToString(" · "))
            }
        }
        lower.control(R.drawable.ic_hangup,R.string.hangup,78,getColor(R.color.call_red)) { phone?.end() }
        val keypad = lower.control(R.drawable.ic_dialpad,R.string.call_keypad) {
            if (keypadDialog != null) return@control
            val keys = column().apply { setPadding(dp(16),0,dp(16),dp(8)) }
            for (line in listOf("123","456","789","*0#")) {
                val keyRow = row()
                for (digit in line) {
                    keyRow.cell(button(digit.toString(),mint,green,22) {
                        if (phone?.sendDtmf(digit) != true) toast(getString(R.string.tone_failed))
                    },48)
                }
                keys.put(keyRow)
            }
            val dialog = AlertDialog.Builder(this).setTitle(R.string.call_keypad)
                .setView(ScrollView(this).apply { addView(keys) }).setPositiveButton(android.R.string.ok,null).create()
            dialog.setOnDismissListener { keypadDialog = null }
            keypadDialog = dialog
            dialog.show()
            LiquidGlass.styleDialog(dialog)
        }
        keypad.isEnabled = false
        keypad.alpha = 0.55f
        controls.put(upper)
        val gap = View(this)
        controls.put(gap,34)
        controls.put(lower)
        // Both rows share the same three columns, even on wide screens.
        val grid = FrameLayout(this)
        grid.addView(controls,FrameLayout.LayoutParams(-1,-2,Gravity.CENTER))
        root.put(grid)
        val bottom = View(this)
        root.put(bottom,0,0.28f)
        fun fitCall(width: Int) {
            val compact = landscape || resources.configuration.screenHeightDp < 480 || resources.configuration.fontScale >= 1.3f
            avatar.visibility = if (compact || resources.configuration.screenHeightDp < 630) View.GONE else View.VISIBLE
            account.visibility = if (compact) View.GONE else View.VISIBLE
            numberLabel.visibility = if (compact || title == number) View.GONE else View.VISIBLE
            name.text = if (compact && title != number) "$title  ·  $number" else title
            name.textSize = if (compact) 20f else 30f
            name.minimumHeight = dp(if (compact) 34 else 60)
            name.layoutParams = name.layoutParams.apply { height = dp(if (compact) 34 else 60) }
            if (width > 0) controls.layoutParams = controls.layoutParams.apply { this.width = minOf(width,dp(356)) }
            gap.layoutParams = gap.layoutParams.apply { height = dp(if (compact) 4 else 34) }
            bottom.visibility = if (compact) View.GONE else View.VISIBLE
        }
        fitCall(0)
        val callLayoutListener = View.OnLayoutChangeListener { _,left,top,right,bottom,oldLeft,oldTop,oldRight,oldBottom ->
            if (right-left != oldRight-oldLeft || bottom-top != oldBottom-oldTop)
                grid.post { if (grid.isAttachedToWindow) fitCall(grid.width) }
        }
        root.addOnLayoutChangeListener(callLayoutListener)
        grid.addOnLayoutChangeListener(callLayoutListener)
        var connectedAt = 0L
        val back = android.window.OnBackInvokedCallback { moveTaskToBack(true) }
        onBackInvokedDispatcher.registerOnBackInvokedCallback(
            android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,back)
        var stopped = false
        var failed = automatic && audio == null
        fun finishAudio() {
            if (audio == null || stopped) return
            stopped = true
            failed = audio.length() <= 44
            history.finishCapture(audio) { ok ->
                if (ok) runOnUiThread {
                    if (!isDestroyed && tab == 1 && historyDialog == null && phone == null && player == null) callsTab?.refreshHistory()
                } else runOnUiThread {
                    if (!isDestroyed) toast(getString(R.string.aac_failed))
                }
            }
        }
        var recorded = false
        fun updateRecordButton() {
            val active = phone?.isRecording == true
            record.isEnabled = active || (!stopped && audio != null && phone?.streamsReady == true)
            record.alpha = if (record.isEnabled) 1f else 0.55f
            recordingBadge.visibility = if (active) View.VISIBLE else View.GONE
            record.isSelected = active
            record.setImageResource(if (active) R.drawable.ic_stop else R.drawable.ic_record)
            record.setColorFilter(if (active) getColor(R.color.call_red) else Color.WHITE)
            record.background = controlBackground(if (active) Color.WHITE else panel)
            record.contentDescription = getString(when {
                active -> R.string.record_active
                stopped -> R.string.record_stopped
                else -> R.string.start_recording
            })
            record.tooltipText = record.contentDescription
        }
        updateRecordButton()
        record.setOnClickListener {
            val activePhone = phone ?: return@setOnClickListener
            if (activePhone.isRecording) {
                activePhone.stopRecording()
                finishAudio()
            } else if (activePhone.startRecording()) {
                recorded = true
            } else toast(getString(R.string.record_failed))
            updateRecordButton()
            overlay.update(state.text.toString(),connectedAt,activePhone.isRecording)
            CallService.update(this,entry.id,getString(R.string.in_call),true,activePhone.isRecording)
        }
        phone = Phone(applicationContext,SipRuntime.session(this),audio,automatic,{ routeChanged?.invoke() },{ msg,connected ->
            state.text = msg
            if (connected && connectedAt == 0L) {
                connectedAt = SystemClock.elapsedRealtime()
                state.visibility = View.GONE
                clock.visibility = View.VISIBLE
                clock.base = connectedAt
                clock.start()
            }
            if (connected) {
                routeChanged?.invoke()
                recorded = recorded || phone?.isRecording == true
            }
            mute.isEnabled = connected && phone != null
            mute.alpha = if (mute.isEnabled) 1f else 0.55f
            keypad.isEnabled = phone?.streamsReady == true
            keypad.alpha = if (keypad.isEnabled) 1f else 0.55f
            if (!keypad.isEnabled) keypadDialog?.dismiss()
            updateRecordButton()
            overlay.update(msg,connectedAt,phone?.isRecording == true)
            CallService.update(this,entry.id,msg,connected,phone?.isRecording == true)
        }, { reason,cancelled ->
            overlay.hide()
            // Dismiss callbacks are asynchronous. Include any open draft in the final history write.
            openNote?.let { entry = entry.copy(note=it.text.toString()) }
            openNote = null
            (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(window.decorView.windowToken,0)
            callNoteDialog?.dismiss()
            keypadDialog?.dismiss()
            audioDialog?.dismiss()
            audioDialog = null
            routeChanged = null
            CallService.finish(this,entry.id)
            clock.stop()
            val seconds = if (connectedAt == 0L) 0 else (SystemClock.elapsedRealtime()-connectedAt)/1000
            val result = when {
                connectedAt != 0L -> "connected"
                cancelled -> "cancelled"
                else -> "unanswered"
            }
            history.save(entry.copy(seconds=seconds,result=result))
            finishAudio()
            onBackInvokedDispatcher.unregisterOnBackInvokedCallback(back)
            root.removeOnLayoutChangeListener(callLayoutListener)
            grid.removeOnLayoutChangeListener(callLayoutListener)
            phone = null
            SipRuntime.setCallActive(this,false)
            if (!isDestroyed && !isFinishing) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                scene.bindBackdrop(navigation, 28f)
                scene.bindBackdrop(dialpadToggle, 23f)
                if (fromPad && connectedAt != 0L) { digits = ""; callsState = callsState.copy(digits = "") }
                if (pendingTheme) recreate() else show(tab)
                toast(if (connectedAt != 0L && (automatic || recorded) && (failed || !recorded)) "$reason · ${getString(R.string.recording_not_saved)}" else reason)
            }
        })
        applyBottomClearance()
        val currentPhone = checkNotNull(phone)
        SipRuntime.setCallActive(this,true)
        runCatching {
            CallService.begin(this,entry.id,currentPhone) { ok ->
                if (phone !== currentPhone) return@begin
                if (ok) currentPhone.dial(s,number)
                else currentPhone.end(getString(R.string.service_failed))
            }
        }.onFailure {
            currentPhone.end(getString(R.string.service_failed))
        }
    }

    override fun onRequestPermissionsResult(code: Int, names: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code,names,results)
        if (code == PermissionCheck.BLUETOOTH) {
            if (phone != null) {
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
        updates.cancel()
        callsBack?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
        callsTab?.dispose()
        connectionDialog.dismiss()
        scene.unbindBackdrop(navigation)
        scene.unbindBackdrop(dialpadToggle)
        contactsFab?.let { scene.unbindBackdrop(it) }
        overlay.hide()
        unsubscribe?.invoke()
        unsubscribe = null
        SipRuntime.setUiVisible(this,false)
        phone?.end()
        super.onDestroy()
    }
}
