package cn.vectory.plainsip

import androidx.core.net.toUri
import android.Manifest
import android.app.Activity
import android.app.AlertDialog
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
    private val permissionCheck by lazy { PermissionCheck(this) }
    private var expandedEntry: String? = null
    private lateinit var page: LinearLayout
    private val overlay by lazy { CallOverlay(applicationContext) }
    private val history by lazy { History(this) }
    private var player: android.media.MediaPlayer? = null
    private var pending: Request? = null
    private data class Request(val number: String, val title: String)
    private var foreground = false
    private var registration = Registration.IDLE
    private var detail = ""
    private var badge: TextView? = null
    private var testing: TextView? = null
    private var editor: AlertDialog? = null
    private val session by lazy {
        SipSession(applicationContext) { state, message ->
            registration = state
            detail = message
            renderRegistration()
        }
    }

    private fun renderRegistration() {
        val color = when (registration) {
            Registration.READY -> green
            Registration.FAILED, Registration.TIMEOUT, Registration.OFFLINE -> danger
            else -> gray
        }
        badge?.apply {
            tooltipText = getString(if (color == danger) R.string.diagnose else R.string.register)
            text = getString(R.string.registration_badge,getString(registration.label))
            setTextColor(color)
            contentDescription = "SIP ${getString(registration.label)} $detail"
        }
        testing?.apply {
            text = listOf(getString(registration.label),detail).filter { it.isNotBlank() }.joinToString(" · ")
            setTextColor(color)
        }
    }

    private fun register(s: Settings = store.read(), refresh: Boolean = false) {
        if (s.error() != null) { session.close(); return }
        if (!foreground || phone != null) return
        if (store.unreadable && testing == null) {
            toast(getString(R.string.password_error))
            return
        }
        try {
            session.connect(s,refresh)
        } catch (_: Exception) {
            // SipSession reports the failure via its listener.
        }
    }
    override fun onStart() {
        super.onStart()
        foreground = true
        overlay.hide()
        maintainHistory()
        register()
    }
    override fun onResume() {
        super.onResume()
        if (phone == null && tab == 3 && editor == null) show(3)
    }
    private fun maintainHistory() {
        history.maintain {
            runOnUiThread {
                if (!isDestroyed && !isFinishing && tab == 2 && expandedEntry == null && phone == null && player == null) show(2)
            }
        }
    }
    override fun onStop() {
        foreground = false
        stopPlayer()
        testing?.text = getString(R.string.retest)
        testing = null
        if (phone == null) session.close() else overlay.show()
        super.onStop()
    }

    private fun shape(color: Int, radius: Int = 18) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(color)
    }
    private fun icon(id: Int, label: String, tint: Int = green, bg: Int = Color.TRANSPARENT,
                     action: (ImageButton) -> Unit) = ImageButton(this).apply {
        setImageResource(id)
        setColorFilter(tint)
        contentDescription = label
        tooltipText = label
        minimumWidth = dp(48)
        minimumHeight = dp(48)
        scaleType = ImageView.ScaleType.CENTER
        background = RippleDrawable(ColorStateList.valueOf(0x28008076),shape(bg,48),null)
        setOnClickListener { action(this) }
    }
    private fun statusHeader(title: String, container: LinearLayout = page) {
        val line = row()
        line.put(single(title,26,ink,true),54,1f)
        badge = text("",14,green,true).apply {
            setPadding(dp(12),0,dp(12),0)
            background = shape(surface)
            setOnClickListener {
                when {
                    store.read().error() != null -> configure(true)
                    registration in listOf(Registration.FAILED,Registration.TIMEOUT,Registration.OFFLINE) ->
                        AlertDialog.Builder(this@MainActivity).setTitle(R.string.diagnose)
                            .setMessage(listOf(getString(registration.label),detail).joinToString("\n\n"))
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
        val shape = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(bg) }
        background = RippleDrawable(ColorStateList.valueOf(0x24007266),shape,null)
        setOnClickListener { click(this) }
    }
    private fun LinearLayout.cell(view: View, h: Int = 58) {
        put(view,h,1f)
        (view.layoutParams as LinearLayout.LayoutParams).setMargins(dp(4),dp(4),dp(4),dp(4))
    }
    private fun toast(msg: String) = Toast.makeText(this,msg,Toast.LENGTH_SHORT).show()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        lastConfig.setTo(resources.configuration)
        root = SwipeTabs(this)
        root.switch = { delta ->
            val next = tab + delta
            if (next in 0..3 && phone == null && pending == null) show(next)
        }
        fun applyInsets(i: WindowInsets) {
            val bars = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            val side = dp(if (resources.configuration.screenWidthDp < 370) 8 else 16)
            root.setPadding(side+bars.left,bars.top,side+bars.right,bars.bottom+dp(8))
        }
        applyInsets(windowManager.currentWindowMetrics.windowInsets)
        root.setOnApplyWindowInsetsListener { _,i -> applyInsets(i); i }
        setContentView(root)
        root.requestApplyInsets()
        tab = state?.getInt("tab") ?: 1
        digits = state?.getString("digits") ?: ""
        show(tab)
        if (state == null && intent.action != QUICK_CALL) permissionCheck.firstLaunch()
        if (state == null && !intent.hasCategory(Intent.CATEGORY_LAUNCHER) &&
            intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) consume(intent)
    }

    override fun onConfigurationChanged(config: android.content.res.Configuration) {
        super.onConfigurationChanged(config)
        val themeChanged = config.isNightModeActive != lastConfig.isNightModeActive || config.fontScale != lastConfig.fontScale
        val rotated = config.orientation != lastConfig.orientation
        lastConfig.setTo(config)
        if (themeChanged) {
            if (phone == null && pending == null) recreate() else pendingTheme = true
        } else if (rotated && phone == null && tab == 1) show(tab)
    }

    override fun onSaveInstanceState(out: Bundle) {
        out.putInt("tab",tab)
        out.putString("digits",digits)
        super.onSaveInstanceState(out)
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        consume(intent)
    }
    private fun consume(intent: Intent) {
        if (phone != null || pending != null) return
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
    private fun show(index: Int) {
        val previous = tab
        if (currentFocus is EditText) window.insetsController?.hide(WindowInsets.Type.ime())
        root.enabledForTabs = true
        expandedEntry = null
        tab = index
        stopPlayer()
        root.removeAllViews()
        page = column().apply { setPadding(dp(4),dp(if (landscape) 2 else 12),dp(4),dp(8)) }
        root.put(ScrollView(this).apply { isFillViewport = true; addView(page) },0,1f)
        badge = null
        root.setBackgroundColor(Color.TRANSPARENT)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (resources.configuration.isNightModeActive) 0 else
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        val nav = row()
        val icons = listOf(R.drawable.ic_contacts,R.drawable.ic_dialpad,R.drawable.ic_history,R.drawable.ic_settings)
        listOf(getString(R.string.contacts),getString(R.string.dial),getString(R.string.history),getString(R.string.settings)).forEachIndexed { i, title ->
            nav.cell(icon(icons[i],title,if (i == tab) green else gray,
                if (i == tab) mint else Color.TRANSPARENT) { if (tab != i) show(i) }.apply {
                    isSelected = i == tab
                },50)
        }
        root.put(nav)
        when (index) {
            0 -> directory()
            1 -> keypad()
            2 -> callLog()
            else -> settings()
        }
        if (previous != index && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            page.alpha = 0.3f
            page.translationX = dp(if (previous < index) 16 else -16).toFloat()
            page.animate().alpha(1f).translationX(0f).setDuration(170)
                .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        }
    }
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
        statusHeader(getString(R.string.dial),left)
        if (s.error() != null) {
            if (!compact) left.put(text(getString(R.string.welcome),15,gray))
            left.put(button(getString(R.string.setup),mint) { configure(true) },48)
        } else left.put(single("${s.user}  ·  ${s.serverLabel}",14,gray),26)
        if (!landscape) left.put(View(this),0,1f)
        val display = text("",34,ink,true).apply {
            gravity = Gravity.CENTER
            setSingleLine()
            setAutoSizeTextTypeUniformWithConfiguration(14,34,1,android.util.TypedValue.COMPLEX_UNIT_SP)
            ellipsize = android.text.TextUtils.TruncateAt.START
        }
        val actions = row()
        fun refresh() {
            display.text = digits
            val label = getString(if (digits.isEmpty()) R.string.redial else R.string.call)
            actions.getChildAt(0)?.let { it.contentDescription = label; it.tooltipText = label }
        }
        val line = row()
        if (!compact) line.addView(View(this),dp(48),dp(48))
        line.put(display,if (compact) 48 else 60,1f)
        line.put(icon(R.drawable.ic_delete,getString(R.string.backspace),gray) {
            digits = digits.dropLast(1); refresh()
        }.apply {
            contentDescription = getString(R.string.backspace)
            setOnLongClickListener { digits = ""; refresh(); true }
        })
        left.put(line)
        for (keys in listOf("123","456","789","*0#")) {
            val r = row()
            keys.forEach { k -> r.cell(button(k.toString(),surface,ink,25) {
                if (digits.length < 20) { digits += k; refresh() }
            },if (compact) 48 else 58) }
            pad.put(r)
        }
        actions.cell(icon(R.drawable.ic_call,getString(R.string.call),onAccent,green) {
            if (digits.isNotEmpty()) dial(digits,digits)
            else {
                digits = history.entries().firstOrNull()?.number.orEmpty()
                if (digits.isEmpty()) toast(getString(R.string.enter_number)) else refresh()
            }
        },if (compact) 48 else 58)
        left.put(actions)
        refresh()
        val pins = contacts.filter { it.pinned }
        if (pins.isNotEmpty()) {
            val bar = row()
            pins.forEach { c ->
                bar.cell(button(c.name,mint,green,15) { dial(c.dial(s),c.name) }.apply {
                    setSingleLine()
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setOnLongClickListener { detail(c); true }
                },48)
            }
            left.put(bar)
        }
    }

    private fun directory() {
        val header = row()
        header.put(text(getString(R.string.contacts),28,ink,true),60,1f)
        header.put(icon(R.drawable.ic_plus,getString(R.string.add_contact),green,mint) { edit(null) })
        page.put(header)
        if (contacts.isEmpty()) emptyState(R.drawable.ic_contacts,R.string.empty_contacts,R.string.contact_help)
        for (category in Category.entries) {
            val group = contacts.filter { it.category == category }.sortedBy { it.name }
            if (group.isEmpty()) continue
            page.put(text(getString(category.label),15,green,true),48)
            group.forEach { c ->
                val line = row()
                line.put(column().apply {
                    put(single(if (c.pinned) "★  ${c.name}" else c.name,18,ink,true))
                    put(text(c.number,15,gray))
                    setOnClickListener { detail(c) }
                },68,1f)
                line.put(icon(R.drawable.ic_call,getString(R.string.call_name,c.name),green,mint) { dial(c.dial(store.read()),c.name) })
                page.put(line)
                page.put(View(this).apply { setBackgroundColor(getColor(R.color.divider)) },1)
            }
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
        page.put(View(this),0,1f)
    }

    private fun detail(c: Contact) {
        val category = getString(c.category.label)
        AlertDialog.Builder(this).setTitle(c.name)
            .setMessage(getString(R.string.contact_preview,category,c.number,c.dial(store.read())))
            .setPositiveButton(getString(R.string.close),null).setNeutralButton(getString(R.string.edit)) { _,_ -> edit(c) }
            .setNegativeButton(getString(R.string.delete)) { _,_ ->
                AlertDialog.Builder(this).setMessage(getString(R.string.confirm_contact,c.name))
                    .setNegativeButton(getString(R.string.cancel),null).setPositiveButton(getString(R.string.delete)) { _,_ ->
                        contacts.remove(c); saveDirectory()
                    }.show()
            }.show()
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
        val form = column().apply { setPadding(dp(24),dp(12),dp(24),0) }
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
                    background = shape(if (checked) green else Color.TRANSPARENT,12)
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
        form.put(text(getString(R.string.direct_help),14,gray))
        val pin = CheckBox(this).apply {
            text = getString(R.string.pin)
            isChecked = c?.pinned == true
        }
        form.put(pin,52)
        val dialog = AlertDialog.Builder(this).setTitle(if (c == null) getString(R.string.add_contact) else getString(R.string.edit_contact))
            .setView(ScrollView(this).apply { addView(form) })
            .setNegativeButton(getString(R.string.cancel),null).setPositiveButton(getString(R.string.save),null).show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val selected = categories.indexOfChild(categories.findViewById(categories.checkedRadioButtonId))
            val item = Contact(name.value(),Category.entries[selected],number.value(),
                pin.isChecked,c?.id ?: java.util.UUID.randomUUID().toString())
            when {
                item.name.isEmpty() -> name.error = getString(R.string.enter_name)
                !item.validNumber() -> number.error = getString(R.string.invalid_number)
                item.pinned && contacts.count { it.pinned && it.id != item.id } >= 3 -> toast(getString(R.string.pin_full))
                else -> {
                    if (c == null) contacts.add(item) else contacts[contacts.indexOf(c)] = item
                    dialog.dismiss()
                    saveDirectory()
                }
            }
        }
    }
    private fun EditText.value() = text.toString().trim()
    private fun option(image: Int, name: String, summary: String, click: () -> Unit) {
        val item = row().apply {
            background = RippleDrawable(ColorStateList.valueOf(0x20007063),shape(surface),null)
            setPadding(dp(12),dp(14),dp(10),dp(14))
            setOnClickListener { click() }
        }
        fun glyph(id: Int) = ImageView(this).apply { setImageResource(id); setColorFilter(green) }
        item.addView(glyph(image),dp(34),dp(26))
        item.put(column().apply {
            setPadding(dp(12),0,dp(4),0)
            put(text(name,17,ink,true),28)
            put(text(summary,14,gray))
        },0,1f)
        item.addView(glyph(R.drawable.ic_next),dp(22),dp(22))
        page.put(View(this),10)
        page.put(item)
    }
    private fun settings() {
        val s = store.read()
        statusHeader(getString(R.string.settings))
        option(R.drawable.ic_server,getString(R.string.sip_server),if (s.host.isBlank()) getString(R.string.unset) else "${s.serverLabel}  ·  ${s.user}") { configure(true) }
        option(R.drawable.ic_dialpad,getString(R.string.rules),getString(R.string.rule_summary,
            s.local.ifEmpty { getString(R.string.direct) },s.externalLine.ifEmpty { getString(R.string.direct) },
            s.cityPrefix.ifEmpty { getString(R.string.direct) })) { configure(false) }
        option(R.drawable.ic_permissions,getString(R.string.permission_check),getString(R.string.permission_summary)) {
            permissionCheck.show()
        }
        val retention = if (history.hours == 0) getString(R.string.no_limit) else getString(R.string.hours,history.hours)
        val size = if (history.maxMB == 0) getString(R.string.no_size) else "${history.maxMB} MB"
        option(R.drawable.ic_record,getString(R.string.auto_record),(if (history.automatic) getString(R.string.enabled) else getString(R.string.disabled)) + " · $retention · $size") {
            recordingOptions()
        }
        val overlayStatus = when {
            !overlay.enabled -> getString(R.string.disabled)
            !overlay.allowed -> getString(R.string.waiting_permission)
            else -> getString(R.string.overlay_enabled)
        }
        option(R.drawable.ic_overlay,getString(R.string.overlay),overlayStatus) {
            if (overlay.enabled && overlay.allowed) {
                overlay.enabled = false
                show(3)
            } else if (overlay.allowed) {
                overlay.enabled = true
                show(3)
            } else {
                AlertDialog.Builder(this).setTitle(getString(R.string.overlay_question))
                    .setMessage(getString(R.string.overlay_help))
                    .setNegativeButton(getString(R.string.cancel)) { _,_ -> overlay.enabled = false; show(3) }
                    .setPositiveButton(getString(R.string.grant)) { _,_ ->
                        overlay.enabled = true
                        val intent = Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            "package:$packageName".toUri())
                        runCatching { startActivity(intent) }.onFailure {
                            overlay.enabled = false
                            toast(getString(R.string.grant_overlay))
                        }
                    }.show()
            }
        }
        val version = packageManager.getPackageInfo(packageName,0).versionName
        option(R.drawable.ic_update,getString(R.string.check_updates),getString(R.string.manual_only)) { updates.check() }
        option(R.drawable.ic_info,getString(R.string.about),"PlainSIP  ·  $version") {
            AlertDialog.Builder(this).setTitle("PlainSIP  $version").setIcon(R.drawable.phone)
                .setNeutralButton(R.string.source) { _,_ ->
                    val link = "https://github.com/mfreceiver/PlainSIP".toUri()
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW,link)) }.onFailure { toast(link.toString()) }
                }
                .setMessage(getString(R.string.about_text))
                .setPositiveButton(getString(R.string.close),null).show()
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
                text = if (hours == 0) getString(R.string.never) else "${hours}h"
                textSize = 14f
                minWidth = 0
                setPadding(0,0,0,0)
            }
            choices.put(choice,48,1f)
            if (hours == history.hours) choices.check(choice.id)
        }
        form.put(choices)
        form.put(text(getString(R.string.size_limit),15,green,true),42)
        var selectedMB = history.maxMB
        val limits = mutableMapOf<Int,TextView>()
        fun select(limit: Int) {
            selectedMB = limit
            limits.forEach { (mb,view) ->
                view.isSelected = mb == limit
                view.setTextColor(if (view.isSelected) onAccent else ink)
                view.background = RippleDrawable(ColorStateList.valueOf(0x28007063),
                    shape(if (view.isSelected) green else mint,12),null)
            }
        }
        storageLimits.chunked(3).forEach { group ->
            val line = row()
            group.forEach { mb ->
                val label = if (mb == 0) getString(R.string.unlimited) else "$mb MB"
                val choice = button(label,size=14) { select(mb) }
                choice.setPadding(0,0,0,0)
                limits[mb] = choice
                line.cell(choice,48)
            }
            form.put(line)
        }
        select(selectedMB)
        form.put(View(this),12)
        form.put(text(getString(R.string.cleanup_help),14,gray))
        form.put(View(this),10)
        form.put(text(getString(R.string.consent),14,gray))
        AlertDialog.Builder(this).setTitle(getString(R.string.auto_record))
            .setView(ScrollView(this).apply { addView(form) })
            .setNegativeButton(getString(R.string.cancel),null).setPositiveButton(getString(R.string.save)) { _,_ ->
                val hours = periods[choices.indexOfChild(choices.findViewById(choices.checkedRadioButtonId))]
                history.configure(enabled.isChecked,hours,selectedMB)
                maintainHistory()
                show(3)
            }.show()
    }

    private fun configure(server: Boolean) {
        val s = store.read()
        val form = column().apply { setPadding(dp(22),dp(8),dp(22),dp(12)) }
        val read: () -> Settings
        val result = text("",14,gray)
        if (server) {
            val nickname = form.field(getString(R.string.nickname),s.nickname)
            val host = form.field(getString(R.string.server),s.host,InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
            val port = form.field(getString(R.string.port),s.port,InputType.TYPE_CLASS_NUMBER)
            val user = form.field(getString(R.string.account),s.user)
            val password = form.field(getString(R.string.password),s.password,InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
            password.isSaveEnabled = false
            password.transformationMethod = android.text.method.PasswordTransformationMethod.getInstance()
            password.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            read = { s.copy(nickname=nickname.value(),host=host.value(),port=port.value(),user=user.value(),password=password.text.toString()) }
            listOf(host,port,user,password).forEach { field ->
                field.addTextChangedListener(object: android.text.TextWatcher {
                    override fun beforeTextChanged(t: CharSequence?,start: Int,count: Int,after: Int) {}
                    override fun onTextChanged(t: CharSequence?,start: Int,before: Int,count: Int) {}
                    override fun afterTextChanged(t: android.text.Editable?) {
                        testing = null
                        result.text = getString(R.string.changed)
                        result.setTextColor(gray)
                        if (field != password && password.text.isNotEmpty()) password.text.clear()
                    }
                })
            }
            form.put(View(this),8)
            form.put(button(getString(R.string.test),mint) {
                val draft = read()
                draft.error()?.let { problem -> result.text = getString(problem); return@button }
                testing = result
                register(draft,true)
            },48)
            form.put(result,48)
            form.put(text(getString(R.string.test_help),13,gray))
        } else {
            val local = form.field(getString(R.string.internal_prefix),s.local,InputType.TYPE_CLASS_PHONE)
            val externalLine = form.field(getString(R.string.external_prefix),s.externalLine,InputType.TYPE_CLASS_PHONE)
            val city = form.field(getString(R.string.city_prefix),s.cityPrefix,InputType.TYPE_CLASS_PHONE)
            form.put(text(getString(R.string.rule_help),14,gray))
            read = { s.copy(local=local.value(),externalLine=externalLine.value(),cityPrefix=city.value()) }
        }
        val d = AlertDialog.Builder(this).setTitle(if (server) getString(R.string.sip_server) else getString(R.string.rules))
            .setView(ScrollView(this).apply { addView(form) })
            .setNegativeButton(getString(R.string.cancel),null).setPositiveButton(getString(R.string.save),null).show()
        editor = d
        d.setOnDismissListener {
            testing = null
            editor = null
            if (phone == null && pending == null && !isDestroyed && !isFinishing) {
                show(tab)
                register()
            }
        }
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val next = read()
            val problem = next.error(server)
            if (problem != null) toast(getString(problem))
            else if (store.unreadable && !server) toast(getString(R.string.resave_first))
            else runCatching { store.save(next) }.onSuccess { d.dismiss() }
                .onFailure { toast(getString(R.string.save_failed)) }
        }
    }

    private var playbackPanel: LinearLayout? = null
    private var progressTick: Runnable? = null
    private fun stopPlayer() {
        progressTick?.let { root.removeCallbacks(it) }
        progressTick = null
        playbackPanel?.let { root.removeView(it) }
        playbackPanel = null
        player?.release()
        player = null
        playing?.let { playTag(it,false) }
        playing = null
    }
    private var playing: TextView? = null
    private fun play(e: Entry, control: TextView) {
        val stop = playing == control
        stopPlayer()
        if (stop) return
        val media = android.media.MediaPlayer()
        player = media
        playing = control
        playTag(control,true)
        fun failed() {
            if (media == player) {
                stopPlayer()
                toast(getString(R.string.play_failed))
            }
        }
        runCatching {
            media.setDataSource(history.file(e).absolutePath)
            media.setOnCompletionListener { if (it == player) stopPlayer() }
            media.setOnErrorListener { _,_,_ -> failed(); true }
            media.setOnPreparedListener {
                if (it == player) runCatching {
                    it.start()
                    playbackControls(it)
                }.onFailure { failed() }
            }
            media.prepareAsync()
        }.onFailure { failed() }
    }

    private fun playbackControls(media: android.media.MediaPlayer) {
        val panel = column().apply { background = shape(surface) }
        val duration = media.duration.coerceAtLeast(1)
        fun time(ms: Int) = android.text.format.DateUtils.formatElapsedTime(ms / 1000L)
        val progress = row()
        val elapsed = text(time(0),13,gray)
        val seek = SeekBar(this).apply {
            max = duration
            contentDescription = getString(R.string.seek)
        }
        var dragging = false
        fun jump(position: Int) {
            val target = position.coerceIn(0,duration)
            media.seekTo(target.toLong(),android.media.MediaPlayer.SEEK_CLOSEST)
            seek.progress = target
            elapsed.text = time(target)
        }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(bar: SeekBar) { dragging = true }
            override fun onStopTrackingTouch(bar: SeekBar) {
                dragging = false
                if (player === media) jump(bar.progress)
            }
            override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                if (fromUser && player === media) {
                    elapsed.text = time(value)
                    if (!dragging) jump(value)
                }
            }
        })
        progress.setPadding(dp(12),0,dp(12),0)
        progress.put(elapsed)
        progress.put(seek,48,1f)
        progress.put(text(time(duration),13,gray))
        panel.put(progress)
        val controls = row().apply { gravity = Gravity.CENTER }
        val tick = object : Runnable {
            override fun run() {
                if (player !== media) return
                if (!dragging) {
                    seek.progress = media.currentPosition
                    elapsed.text = time(seek.progress)
                }
                if (media.isPlaying) root.postDelayed(this,300)
            }
        }
        progressTick = tick
        controls.put(icon(R.drawable.ic_rewind,getString(R.string.rewind)) { jump(media.currentPosition-10000) })
        controls.put(icon(R.drawable.ic_pause,getString(R.string.pause),onAccent,green) {
            val paused = media.isPlaying
            if (paused) media.pause() else media.start()
            it.setImageResource(if (paused) R.drawable.ic_play else R.drawable.ic_pause)
            it.contentDescription = getString(if (paused) R.string.resume else R.string.pause)
            it.tooltipText = it.contentDescription
            root.removeCallbacks(tick)
            tick.run()
        })
        controls.put(icon(R.drawable.ic_skip,getString(R.string.skip)) { jump(media.currentPosition+10000) })
        val rates = floatArrayOf(1f,1.25f,1.5f,2f,0.75f)
        var rate = 0
        val speed = button("1×",size=14) {
            val next = (rate+1) % rates.size
            val wasPlaying = media.isPlaying
            runCatching {
                media.playbackParams = media.playbackParams.setSpeed(rates[next])
                if (!wasPlaying) media.pause()
                rate = next
                it.text = getString(R.string.rate,java.text.NumberFormat.getNumberInstance().format(rates[rate]))
                it.contentDescription = getString(R.string.speed,it.text)
            }.onFailure { toast(getString(R.string.play_failed)) }
        }
        speed.setPadding(dp(4),0,dp(4),0)
        speed.contentDescription = getString(R.string.speed,speed.text)
        controls.put(speed)
        controls.put(icon(R.drawable.ic_stop,getString(R.string.stop_play)) { stopPlayer() })
        panel.put(controls)
        playbackPanel = panel
        root.addView(panel,1,LinearLayout.LayoutParams(-1,-2))
        tick.run()
    }

    private fun single(label: String, size: Int, color: Int, bold: Boolean = false) =
        text(label,size,color,bold).apply {
            setSingleLine()
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

    private fun callLog() {
        page.put(text(getString(R.string.history),28,ink,true),60)
        val entries = history.entries()
        if (entries.isEmpty()) emptyState(R.drawable.ic_history,R.string.history_empty_title,R.string.empty_history)
        val format = java.text.SimpleDateFormat("MM/dd  HH:mm",java.util.Locale.getDefault())
        var collapse: (() -> Unit)? = null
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
                background = RippleDrawable(ColorStateList.valueOf(0x20007063),shape(surface,14),null)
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
            val star = ImageView(this).apply {
                setImageResource(R.drawable.ic_starred)
                setColorFilter(getColor(R.color.warning))
                contentDescription = getString(R.string.favorite)
                visibility = if (e.favorite) View.VISIBLE else View.GONE
                setPadding(0,0,dp(4),0)
            }
            headline.addView(star,dp(20),dp(16))
            headline.put(single(title,16,ink,true),26,1f)
            val date = text(format.format(java.util.Date(e.time)),12,gray)
            val stacked = resources.configuration.fontScale >= 1.3f || resources.configuration.screenWidthDp < 350
            if (!stacked) headline.put(date,26)
            info.put(headline)
            val second = row()
            second.put(text(status,13,color),24)
            val preview = single(e.note,13,gray).apply { setPadding(dp(8),0,0,0) }
            second.put(preview,24,1f)
            info.put(second)
            if (stacked) info.put(date)
            line.put(info,0,1f)
            val callback = icon(R.drawable.ic_call,getString(R.string.call_back,e.number),green) {
                dial(e.number,title)
            }
            card.put(line)
            val playback = if (recorded) {
                val tag = text("",12,green,true).apply {
                    setPadding(dp(6),0,dp(6),0)
                    background = shape(mint,9)
                }
                val hit = FrameLayout(this)
                hit.addView(tag,FrameLayout.LayoutParams(-2,dp(26),Gravity.CENTER))
                hit.setOnClickListener { play(e,tag) }
                hit.minimumWidth = dp(48)
                hit.setPadding(dp(6),0,0,0)
                playTag(tag,false)
                line.put(hit,50)
                hit
            } else null
            line.put(callback,48)
            card.setOnClickListener {
                val wasOpen = expandedEntry == e.id
                collapse?.invoke()
                if (wasOpen) return@setOnClickListener
                expandedEntry = e.id
                callback.visibility = View.GONE
                date.visibility = View.GONE
                star.visibility = View.GONE
                preview.text = ""
                val form = column()
                val actions = row()
                headline.put(actions,48)
                card.put(form)
                if (playback != null) line.removeView(playback)
                val note = entryNote(form,e,playback)
                collapse = {
                    if (note.hasFocus()) window.insetsController?.hide(WindowInsets.Type.ime())
                    if (playback != null) {
                        (playback.parent as LinearLayout).removeView(playback)
                        line.addView(playback,line.indexOfChild(callback))
                    }
                    card.removeView(form)
                    headline.removeView(actions)
                    callback.visibility = View.VISIBLE
                    date.visibility = View.VISIBLE
                    star.visibility = if (e.favorite) View.VISIBLE else View.GONE
                    preview.text = e.note
                    expandedEntry = null
                    collapse = null
                }
                fun favoriteIcon(v: ImageButton) {
                    v.setImageResource(if (e.favorite) R.drawable.ic_starred else R.drawable.ic_star)
                    v.setColorFilter(if (e.favorite) getColor(R.color.warning) else gray)
                    v.isSelected = e.favorite
                    v.contentDescription = getString(if (e.favorite) R.string.unfavorite else R.string.keep)
                    v.tooltipText = v.contentDescription
                }
                actions.put(icon(R.drawable.ic_star,getString(R.string.favorite)) {
                    e = e.copy(favorite=!e.favorite)
                    history.save(e)
                    favoriteIcon(it)
                }.also { favoriteIcon(it) })
                actions.put(icon(R.drawable.ic_trash,getString(R.string.remove_entry),danger) { remove(e,false) })
                actions.put(icon(R.drawable.ic_save,getString(R.string.save)) {
                    e = e.copy(note=note.value().replace(Regex("[\\r\\n]+")," "))
                    history.save(e)
                    collapse?.invoke()
                })
            }
            page.put(View(this),5)
            page.put(card)
        }
    }

    private fun entryNote(form: LinearLayout, e: Entry, playback: FrameLayout?): EditText {
        val date = java.text.SimpleDateFormat("yyyy/MM/dd  HH:mm",java.util.Locale.getDefault()).format(java.util.Date(e.time))
        val metadata = row()
        metadata.put(text("$date  ·  ${e.number}",14,gray),0,1f)
        if (playback != null) metadata.put(playback,48)
        form.put(metadata)
        val line = row()
        val label = getString(R.string.note)
        line.put(text(label,14,gray).apply { setPadding(0,0,dp(8),0) },48)
        val note = EditText(this).apply {
            setSingleLine()
            textSize = 15f
            contentDescription = label
            hint = getString(R.string.note_hint)
            filters = arrayOf(android.text.InputFilter.LengthFilter(100))
            setText(e.note)
        }
        line.put(note,48,1f)
        form.put(line)
        if (playback != null) {
            val buttons = row()
            buttons.cell(button(getString(R.string.share),mint,green,14) {
                stopPlayer()
                runCatching { startActivity(RecordingProvider.share(this,e.id)) }
                    .onFailure { toast(getString(R.string.share_failed)) }
            },48)
            buttons.cell(button(getString(R.string.remove_audio),surface,danger,14) {
                remove(e,true)
            },48)
            form.put(buttons)
        }
        return note
    }

    private fun playTag(tag: TextView, active: Boolean) {
        val graphic = getDrawable(if (active) R.drawable.ic_stop else R.drawable.ic_play)!!.mutate()
        graphic.setTint(green)
        graphic.setBounds(0,0,dp(15),dp(15))
        tag.setCompoundDrawables(graphic,null,null,null)
        tag.compoundDrawablePadding = dp(3)
        tag.text = if (resources.configuration.screenWidthDp < 400 || resources.configuration.fontScale > 1.15f) ""
            else getString(if (active) R.string.playing else R.string.recorded)
        (tag.parent as View).contentDescription = if (active) getString(R.string.stop_play) else getString(R.string.play)
    }

    private fun remove(e: Entry, audioOnly: Boolean) {
        AlertDialog.Builder(this).setMessage(if (audioOnly) getString(R.string.confirm_audio) else getString(R.string.confirm_entry))
            .setNegativeButton(getString(R.string.cancel),null).setPositiveButton(getString(R.string.delete)) { _,_ ->
                stopPlayer()
                val ok = if (audioOnly) history.deleteAudio(e) else history.delete(e)
                if (!ok) toast(getString(R.string.delete_failed))
                show(2)
            }.show()
    }

    private var routeChanged: (() -> Unit)? = null
    private var audioDialog: AlertDialog? = null
    private fun audioDevices() {
        val active = phone ?: return
        val devices = runCatching { active.audioOutputs() }.getOrElse {
            toast(getString(R.string.audio_failed))
            return
        }
        if (devices.isEmpty()) toast(getString(R.string.audio_failed))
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
        audioDialog = builder.show()
    }

    private fun dial(number: String, title: String) {
        if (phone != null || pending != null) return
        val s = store.read()
        if (store.unreadable) { show(3); toast(getString(R.string.resave_password)); return }
        s.error()?.let { if (editor == null) configure(true); return }
        stopPlayer()
        editor?.dismiss()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pending = Request(number,title)
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),1)
            return
        }
        overlay.update(getString(R.string.calling),0L)
        val entry = history.begin(title,number,false)
        val audio = if (history.automatic) history.capture(entry) else null
        root.removeAllViews()
        root.enabledForTabs = false
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = 0
        root.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xff195d59.toInt(),0xff103d40.toInt(),0xff0c272e.toInt()))
        val pale = 0xffb7e9de.toInt()
        val panel = 0xff305155.toInt()
        fun center(label: String,size: Int,color: Int = Color.WHITE,bold: Boolean = false) =
            text(label,size,color,bold).apply { gravity = Gravity.CENTER }
        val state = center(getString(R.string.calling_progress),16,pale)
        val clock = Chronometer(this).apply {
            gravity = Gravity.CENTER
            textSize = 26f
            setTextColor(Color.WHITE)
            typeface = Typeface.MONOSPACE
            visibility = View.INVISIBLE
        }
        val content = column().apply { gravity = Gravity.CENTER_HORIZONTAL }
        root.put(ScrollView(this).apply { isFillViewport = true; addView(content) },0,1f)
        content.put(center("${s.serverLabel}   ·   ${s.user}",14,pale),54)
        content.put(View(this),0,1f)
        val avatar = FrameLayout(this).apply {
            background = shape(0x143ce1bb,90)
            val inner = ImageView(this@MainActivity).apply {
                background = shape(0x285ff7d8,80)
                setPadding(dp(30),dp(30),dp(30),dp(30))
                setImageResource(R.drawable.ic_call)
                setColorFilter(0xffadffea.toInt())
            }
            addView(inner,FrameLayout.LayoutParams(dp(108),dp(108),Gravity.CENTER))
        }
        content.addView(avatar,dp(140),dp(140))
        content.addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ ->
            avatar.visibility = if (landscape || resources.configuration.screenHeightDp < 630) View.GONE else View.VISIBLE
        }
        content.put(center(title,30,Color.WHITE,true),56)
        if (number != title) content.put(center(number,16,pale),30)
        content.put(state,34)
        content.put(clock,44)
        val indicator = center("",14,0xffffb4a9.toInt())
        content.put(indicator,44)
        content.put(View(this),0,1.4f)
        val controls = row().apply { gravity = Gravity.CENTER }
        fun control(id: Int, label: String, color: Int, size: Int, action: (ImageButton) -> Unit): ImageButton {
            val wrap = FrameLayout(this)
            val button = icon(id,label,Color.WHITE,color,action)
            val width = minOf(dp(size), (resources.displayMetrics.widthPixels-dp(40))/4)
            wrap.addView(button,FrameLayout.LayoutParams(width,width,Gravity.CENTER))
            controls.put(wrap,90,1f)
            return button
        }
        fun toggle(v: ImageButton,on: Boolean,description: String) {
            v.isSelected = on
            v.setColorFilter(if (on) onAccent else Color.WHITE)
            v.background = shape(if (on) green else panel,48)
            v.contentDescription = description
            v.tooltipText = description
        }
        control(R.drawable.ic_mic,getString(R.string.mute),panel,64) {
            val on = !it.isSelected
            phone?.mute(on)
            toggle(it,on,if (on) getString(R.string.unmute) else getString(R.string.mute))
            it.setImageResource(if (on) R.drawable.ic_muted else R.drawable.ic_mic)
        }
        control(R.drawable.ic_hangup,getString(R.string.hangup),0xffeb4759.toInt(),78) { phone?.end() }
        val speaker = control(R.drawable.ic_speaker,getString(R.string.speaker),panel,60) {
            if (!runCatching { phone?.toggleSpeaker() == true }.getOrDefault(false)) audioDevices()
            else toggle(it,phone?.speakerEnabled() == true,getString(R.string.speaker))
        }
        control(R.drawable.ic_headset,getString(R.string.audio_route),panel,60) { audioDevices() }
        routeChanged = { toggle(speaker,phone?.speakerEnabled() == true,getString(R.string.speaker)) }
        root.put(controls)
        var connectedAt = 0L
        val back = android.window.OnBackInvokedCallback { moveTaskToBack(true) }
        onBackInvokedDispatcher.registerOnBackInvokedCallback(
            android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,back)
        var stopped = false
        var failed = history.automatic && audio == null
        fun finishAudio() {
            if (audio == null || stopped) return
            stopped = true
            failed = audio.length() <= 44
            history.finishCapture(audio) { ok ->
                if (ok) runOnUiThread {
                    if (!isDestroyed && tab == 2 && expandedEntry == null && phone == null && player == null) show(2)
                } else runOnUiThread {
                    if (!isDestroyed) toast(getString(R.string.aac_failed))
                }
            }
        }
        var recorded = false
        indicator.setOnClickListener {
            if (phone?.isRecording == true) {
                phone?.stopRecording()
                finishAudio()
                indicator.text = getString(R.string.record_stopped)
                CallService.update(this,entry.id,getString(R.string.in_call),true,false)
            }
        }
        phone = Phone(applicationContext,session,audio,{ routeChanged?.invoke() },{ msg,connected ->
            state.text = msg
            if (connected && connectedAt == 0L) {
                connectedAt = SystemClock.elapsedRealtime()
                clock.visibility = View.VISIBLE
                clock.base = connectedAt
                clock.start()
            }
            if (connected && history.automatic && !stopped) {
                recorded = recorded || phone?.isRecording == true
                indicator.text = if (recorded) getString(R.string.record_active) else getString(R.string.record_failed)
            }
            overlay.update(msg,connectedAt)
            CallService.update(this,entry.id,msg,connected,recorded && !stopped)
        }, { reason,cancelled ->
            overlay.hide()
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
            phone = null
            if (!foreground || isDestroyed || isFinishing) session.close()
            if (!isDestroyed && !isFinishing) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                digits = ""
                if (pendingTheme) recreate() else show(tab)
                toast(if (connectedAt != 0L && history.automatic && (failed || !recorded)) getString(R.string.not_saved) else reason)
            }
        })
        runCatching { CallService.begin(this,entry.id,checkNotNull(phone)) }
            .onFailure { toast(getString(R.string.service_failed)) }
        phone?.dial(s,number)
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
                register(refresh=true)
            return
        }
        val request = pending ?: return
        pending = null
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            if (!getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled())
                toast(getString(R.string.notifications_off))
            dial(request.number,request.title)
        }
        else {
            if (pendingTheme) recreate()
            toast(getString(R.string.mic_required))
        }
    }

    override fun onDestroy() {
        overlay.hide()
        if (phone == null) session.close() else phone?.end()
        super.onDestroy()
    }
}
