package cn.vectory.plainsip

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
    private val green = Color.rgb(0,112,99)
    private val mint = Color.rgb(215,243,235)
    private val ink = Color.rgb(23,48,51)
    private val gray = Color.rgb(86,107,112)
    private val white = Color.WHITE
    private lateinit var root: LinearLayout
    private lateinit var page: LinearLayout
    private val overlay by lazy { CallOverlay(applicationContext) }
    private val history by lazy { History(this) }
    private var player: android.media.MediaPlayer? = null
    private var pending: Request? = null
    private data class Request(val number: String, val title: String, val pickup: Boolean)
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
            Registration.FAILED, Registration.TIMEOUT, Registration.OFFLINE -> Color.rgb(178,56,38)
            else -> gray
        }
        badge?.apply {
            text = "●  ${registration.label}"
            setTextColor(color)
            contentDescription = "SIP ${registration.label} $detail"
        }
        testing?.apply {
            text = listOf(registration.label,detail).filter { it.isNotBlank() }.joinToString(" · ")
            setTextColor(color)
        }
    }

    private fun register(s: Settings = store.read(), refresh: Boolean = false) {
        if (s.error() != null) { session.close(); return }
        if (!foreground || phone != null) return
        if (store.unreadable && testing == null) {
            toast("密码无法读取，请在服务器设置中重新保存")
            return
        }
        runCatching { session.connect(s,refresh) }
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
                if (!isDestroyed && !isFinishing && tab == 2 && phone == null && player == null) show(2)
            }
        }
    }
    override fun onStop() {
        foreground = false
        stopPlayer()
        testing?.text = "请重新测试"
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
    private fun statusHeader(title: String) {
        val line = row()
        line.put(text(title,28,ink,true),54,1f)
        badge = text("",14,green,true).apply {
            setPadding(dp(12),0,dp(12),0)
            background = shape(white)
            setOnClickListener { register(refresh=true) }
            tooltipText = "重新注册"
        }
        line.put(badge!!,38)
        page.put(line)
        renderRegistration()
    }
    private fun dp(n: Int) = (resources.displayMetrics.density * n).toInt()
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun LinearLayout.put(v: View, height: Int = 0, weight: Float = 0f) {
        val width = if (orientation == LinearLayout.VERTICAL) -1 else if (weight > 0) 0 else -2
        addView(v, LinearLayout.LayoutParams(width, if (height > 0) dp(height) else if (weight > 0 && orientation == LinearLayout.VERTICAL) 0 else -2, weight))
    }
    private fun text(label: String, size: Int = 16, color: Int = ink, bold: Boolean = false) =
        TextView(this).apply {
            text = label
            textSize = size.toFloat()
            setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER_VERTICAL
        }
    private fun button(label: String, bg: Int = white, fg: Int = green, size: Int = 17,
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
        root = column()
        root.setOnApplyWindowInsetsListener { v, i ->
            v.setPadding(dp(16)+i.systemWindowInsetLeft,i.systemWindowInsetTop,
                dp(16)+i.systemWindowInsetRight,i.systemWindowInsetBottom+dp(8))
            i
        }
        setContentView(root)
        tab = state?.getInt("tab") ?: 1
        digits = state?.getString("digits") ?: ""
        show(tab)
        if (state == null && !intent.hasCategory(Intent.CATEGORY_LAUNCHER) &&
            intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) consume(intent)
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
        if (intent.action == PICKUP && phone == null && pending == null) {
            intent.action = null
            pickup()
        }
    }
    private fun show(index: Int) {
        val previous = tab
        tab = index
        root.removeAllViews()
        page = column().apply { setPadding(dp(4),dp(12),dp(4),dp(16)) }
        root.put(ScrollView(this).apply { isFillViewport = true; addView(page) },0,1f)
        badge = null
        stopPlayer()
        root.setBackgroundColor(Color.TRANSPARENT)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        val nav = row()
        val icons = listOf(R.drawable.ic_contacts,R.drawable.ic_dialpad,R.drawable.ic_history,R.drawable.ic_settings)
        listOf("通讯录","拨号","通话记录","设置").forEachIndexed { i, title ->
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
        statusHeader("拨号")
        page.put(text(if (s.host.isBlank()) "请先在设置中配置 SIP 服务器" else "${s.user}  ·  ${s.serverLabel}",14,gray),26)
        page.put(View(this),0,1f)
        val display = text("",34,ink,true).apply { gravity = Gravity.CENTER; setSingleLine() }
        val hint = text("",14,gray).apply { gravity = Gravity.CENTER }
        fun refresh() {
            display.text = digits
            hint.text = if (digits.isEmpty()) "三位内部分机  ·  四位外部分机" else "将拨出  ${s.route(digits)}"
        }
        val line = row()
        line.addView(View(this),dp(48),dp(48))
        line.put(display,60,1f)
        line.put(icon(R.drawable.ic_delete,"删除，长按清空",gray) {
            digits = digits.dropLast(1); refresh()
        }.apply {
            contentDescription = "删除，长按清空"
            setOnLongClickListener { digits = ""; refresh(); true }
        })
        page.put(line)
        page.put(hint,34)
        refresh()
        for (keys in listOf("123","456","789","*0#")) {
            val r = row()
            keys.forEach { k -> r.cell(button(k.toString(),white,ink,25) {
                if (digits.length < 20) { digits += k; refresh() }
            }) }
            page.put(r)
        }
        val actions = row()
        if (s.pickup.isNotBlank()) actions.cell(icon(R.drawable.ic_pickup,"来电抢接",green,mint) { pickup() })
        actions.cell(icon(R.drawable.ic_call,"拨出",white,green) {
            if (digits.isEmpty()) toast("请输入号码") else dial(s.route(digits),digits)
        })
        page.put(actions)
    }

    private fun directory() {
        val header = row()
        header.put(text("通讯录",28,ink,true),60,1f)
        header.put(icon(R.drawable.ic_plus,"添加联系人",green,mint) { edit(null) })
        page.put(header)
        if (contacts.isEmpty()) {
            page.put(View(this),0,1.5f)
            page.put(ImageView(this).apply {
                setImageResource(R.drawable.ic_contacts)
                setColorFilter(green)
                setPadding(dp(18),dp(18),dp(18),dp(18))
                background = shape(mint,40)
            },76)
            (page.getChildAt(page.childCount-1).layoutParams as LinearLayout.LayoutParams).apply {
                width = dp(76)
                gravity = Gravity.CENTER_HORIZONTAL
            }
            page.put(View(this),12)
            page.put(text("还没有联系人",18,ink,true).apply { gravity = Gravity.CENTER },34)
            page.put(text("点右上角 ＋ 添加内部分机或外部分机联系人",14,gray).apply { gravity = Gravity.CENTER },36)
            page.put(View(this),0,1f)
        }
        for (externalLine in listOf(false,true)) {
            val group = contacts.filter { it.externalLine == externalLine }.sortedBy { it.name }
            if (group.isEmpty()) continue
            page.put(text(if (externalLine) "外部分机" else "内部分机",15,green,true),48)
            group.forEach { c ->
                val line = row()
                line.put(column().apply {
                    put(text(c.name,18,ink,true))
                    put(text(c.number,15,gray))
                    setOnClickListener { detail(c) }
                },68,1f)
                line.put(icon(R.drawable.ic_call,"拨打 ${c.name}",green,mint) { dial(store.read().route(c.number,c.externalLine),c.name) })
                page.put(line)
                page.put(View(this).apply { setBackgroundColor(0xffe0eaea.toInt()) },1)
            }
        }
    }
    private fun detail(c: Contact) {
        val category = if (c.externalLine) "外部分机" else "内部分机"
        AlertDialog.Builder(this).setTitle(c.name)
            .setMessage("$category   ·   ${c.number}\n将拨出  ${store.read().route(c.number,c.externalLine)}")
            .setPositiveButton("关闭",null).setNeutralButton("编辑") { _,_ -> edit(c) }
            .setNegativeButton("删除") { _,_ ->
                AlertDialog.Builder(this).setMessage("删除「${c.name}」？")
                    .setNegativeButton("取消",null).setPositiveButton("删除") { _,_ ->
                        contacts.remove(c); saveDirectory()
                    }.show()
            }.show()
    }
    private fun saveDirectory() { store.saveContacts(contacts); show(0) }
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
        val name = form.field("名称",c?.name ?: "")
        val category = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,listOf("内部分机","外部分机"))
            setSelection(if (c?.externalLine == true) 1 else 0)
            contentDescription = "类别"
        }
        form.put(text("类别",14,gray),28)
        form.put(category,50)
        val number = form.field("号码",c?.number ?: "",InputType.TYPE_CLASS_PHONE)
        val dialog = AlertDialog.Builder(this).setTitle(if (c == null) "添加联系人" else "编辑联系人")
            .setView(ScrollView(this).apply { addView(form) })
            .setNegativeButton("取消",null).setPositiveButton("保存",null).show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val item = Contact(name.value(),category.selectedItemPosition == 1,number.value())
            when {
                item.name.isEmpty() -> name.error = "请输入名称"
                !item.number.matches(Regex("[0-9]{1,20}")) -> number.error = "请输入数字号码"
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
            background = RippleDrawable(ColorStateList.valueOf(0x20007063),shape(white),null)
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
        statusHeader("设置")
        option(R.drawable.ic_server,"SIP 服务器",if (s.host.isBlank()) "未设置" else "${s.serverLabel}  ·  ${s.user}") { configure(true) }
        option(R.drawable.ic_dialpad,"拨号规则","抢接 ${s.pickup.ifBlank { "未设置" }}  ·  内部分机 ${s.local.ifEmpty { "直拨" }}  ·  外部分机 ${s.externalLine.ifEmpty { "直拨" }}") { configure(false) }
        val retention = if (history.hours == 0) "无时限" else "${history.hours} 小时"
        val size = if (history.maxMB == 0) "空间不限" else "${history.maxMB} MB"
        option(R.drawable.ic_record,"自动录音",(if (history.automatic) "已开启" else "已关闭") + " · $retention · $size") {
            recordingOptions()
        }
        val overlayStatus = when {
            !overlay.enabled -> "已关闭"
            !overlay.allowed -> "等待系统授权"
            else -> "已开启 · 离开通话页时显示"
        }
        option(R.drawable.ic_overlay,"通话悬浮窗",overlayStatus) {
            if (overlay.enabled && overlay.allowed) {
                overlay.enabled = false
                show(3)
            } else if (overlay.allowed) {
                overlay.enabled = true
                show(3)
            } else {
                AlertDialog.Builder(this).setTitle("允许显示在其他应用上层？")
                    .setMessage("通话退到后台后显示可拖动的计时悬浮窗，点按返回通话。请在系统列表中选择 PlainSIP 并授权。")
                    .setNegativeButton("取消") { _,_ -> overlay.enabled = false; show(3) }
                    .setPositiveButton("前往授权") { _,_ ->
                        overlay.enabled = true
                        val intent = Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            android.net.Uri.parse("package:$packageName"))
                        runCatching { startActivity(intent) }.onFailure {
                            overlay.enabled = false
                            toast("请前往系统设置中授权悬浮窗")
                        }
                    }.show()
            }
        }
        val version = packageManager.getPackageInfo(packageName,0).versionName
        option(R.drawable.ic_info,getString(R.string.check_updates),getString(R.string.manual_only)) { updates.check() }
        option(R.drawable.ic_info,"关于","PlainSIP  ·  $version") {
            AlertDialog.Builder(this).setTitle("PlainSIP  $version")
                .setMessage("局域网 SIP 电话\n\n前台注册，支持拨出和手动抢接，不提供后台接听。注册成功只代表 SIP 账号可用。\n\nPlainSIP · AGPL-3.0-only\nLinphone Minimal SDK 5.5.52\nUDP · G.711 PCMU / PCMA")
                .setPositiveButton("关闭",null).show()
        }
    }

    private fun recordingOptions() {
        val form = column().apply { setPadding(dp(22),dp(8),dp(22),dp(8)) }
        val enabled = Switch(this).apply {
            text = "拨出和抢接时自动录音"
            textSize = 16f
            setTextColor(ink)
            isChecked = history.automatic
        }
        form.put(enabled,54)
        form.put(text("清理时限",15,green,true),40)
        val periods = listOf(24,48,72,0)
        val choices = RadioGroup(this).apply { orientation = LinearLayout.HORIZONTAL }
        periods.forEach { hours ->
            val choice = RadioButton(this).apply {
                id = View.generateViewId()
                text = if (hours == 0) "永不" else "${hours}h"
                textSize = 14f
                minWidth = 0
                setPadding(0,0,0,0)
            }
            choices.put(choice,48,1f)
            if (hours == history.hours) choices.check(choice.id)
        }
        form.put(choices)
        form.put(text("最大占用空间",15,green,true),42)
        var selectedMB = history.maxMB
        val limits = mutableMapOf<Int,TextView>()
        fun select(limit: Int) {
            selectedMB = limit
            limits.forEach { (mb,view) ->
                view.isSelected = mb == limit
                view.setTextColor(if (view.isSelected) white else ink)
                view.background = RippleDrawable(ColorStateList.valueOf(0x28007063),
                    shape(if (view.isSelected) green else 0xffedf3f2.toInt(),12),null)
            }
        }
        storageLimits.chunked(3).forEach { group ->
            val line = row()
            group.forEach { mb ->
                val label = if (mb == 0) "不限" else "$mb MB"
                val choice = button(label,size=14) { select(mb) }
                choice.setPadding(0,0,0,0)
                limits[mb] = choice
                line.cell(choice,48)
            }
            form.put(line)
        }
        select(selectedMB)
        form.put(View(this),12)
        form.put(text("保存后立即清理。超出上限时先删最早的录音。收藏录音计入总量，但不会自动删除。通话记录和备注均保留。",14,gray))
        form.put(View(this),10)
        form.put(text("录音仅存本机，可能包含回铃音。请确认已获授权并告知通话双方。",14,gray))
        AlertDialog.Builder(this).setTitle("自动录音")
            .setView(ScrollView(this).apply { addView(form) })
            .setNegativeButton("取消",null).setPositiveButton("保存") { _,_ ->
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
            val nickname = form.field("昵称（可留空）",s.nickname)
            val host = form.field("服务器",s.host,InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
            val port = form.field("端口",s.port,InputType.TYPE_CLASS_NUMBER)
            val user = form.field("SIP 账号",s.user)
            val password = form.field("密码（可留空）",s.password,InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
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
                        result.text = "配置已更改，请重新测试"
                        result.setTextColor(gray)
                        if (field != password && password.text.isNotEmpty()) password.text.clear()
                    }
                })
            }
            form.put(View(this),8)
            form.put(button("测试连接",mint) {
                val draft = read()
                draft.error()?.let { problem -> result.text = problem; return@button }
                testing = result
                register(draft,true)
            },48)
            form.put(result,48)
            form.put(text("测试会临时注册此账号，不拨号。更换地址、端口或账号后请重新输入密码。",13,gray))
        } else {
            val pickup = form.field("抢接号码（留空禁用）",s.pickup,InputType.TYPE_CLASS_PHONE)
            val local = form.field("内部分机前缀（留空直拨）",s.local,InputType.TYPE_CLASS_PHONE)
            val externalLine = form.field("外部分机前缀（留空直拨）",s.externalLine,InputType.TYPE_CLASS_PHONE)
            form.put(text("键盘按三位、四位区分。通讯录按类别加拨，抢接号码始终直拨。",14,gray))
            read = { s.copy(pickup=pickup.value(),local=local.value(),externalLine=externalLine.value()) }
        }
        val d = AlertDialog.Builder(this).setTitle(if (server) "SIP 服务器" else "拨号规则")
            .setView(ScrollView(this).apply { addView(form) })
            .setNegativeButton("取消",null).setPositiveButton("保存",null).show()
        editor = d
        d.setOnDismissListener {
            testing = null
            editor = null
            if (phone == null && pending == null && !isDestroyed && !isFinishing) {
                show(3)
                register()
            }
        }
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val next = read()
            val problem = next.error()
            if (problem != null) toast(problem)
            else if (store.unreadable && !server) toast("请先重新保存服务器密码")
            else runCatching { store.save(next) }.onSuccess { d.dismiss() }
                .onFailure { toast("无法保存设置，请检查设备密钥和存储空间") }
        }
    }

    private fun stopPlayer() {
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
        runCatching {
            media.setDataSource(history.file(e).absolutePath)
            media.setOnCompletionListener { if (it == player) stopPlayer() }
            media.setOnErrorListener { p,_,_ ->
                if (p == player) { stopPlayer(); toast("录音无法播放") }
                true
            }
            media.setOnPreparedListener { if (it == player) it.start() }
            media.prepareAsync()
        }.onFailure { stopPlayer(); toast("录音无法播放") }
    }
    private fun single(label: String, size: Int, color: Int, bold: Boolean = false) =
        text(label,size,color,bold).apply {
            setSingleLine()
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

    private fun callLog() {
        page.put(text("通话记录",28,ink,true),54)
        val entries = history.entries()
        if (entries.isEmpty()) page.put(text("拨号和抢接记录会显示在这里",15,gray),70)
        val format = java.text.SimpleDateFormat("MM/dd  HH:mm",java.util.Locale.getDefault())
        for (e in entries) {
            val recorded = history.file(e).length() > 44
            val title = if (e.pickup) "来电抢接" else e.title
            val duration = when (e.result) {
                "已连接","已接通" -> android.text.format.DateUtils.formatElapsedTime(e.seconds)
                "通话中断" -> "中断"
                else -> e.result
            }
            val card = column().apply {
                setPadding(dp(14),dp(10),dp(14),dp(8))
                background = RippleDrawable(ColorStateList.valueOf(0x20007063),shape(white),null)
                setOnClickListener { entryDetail(e) }
            }
            val headline = row()
            if (e.favorite) headline.addView(ImageView(this).apply {
                setImageResource(R.drawable.ic_starred)
                setColorFilter(0xffcd8500.toInt())
                contentDescription = "已收藏"
                setPadding(0,0,dp(5),0)
            },dp(23),dp(18))
            headline.put(single(title,18,ink,true),32,1f)
            headline.put(text(format.format(java.util.Date(e.time)),13,gray),32)
            card.put(headline)
            val second = row()
            if (recorded) {
                val tag = text("已录音",12,green,true).apply {
                    setPadding(dp(7),0,dp(9),0)
                    background = shape(mint,9)
                }
                val hit = FrameLayout(this)
                hit.addView(tag,FrameLayout.LayoutParams(-2,dp(26),Gravity.CENTER_VERTICAL))
                hit.setOnClickListener { play(e,tag) }
                hit.contentDescription = "播放录音"
                playTag(tag,false)
                second.put(hit,46)
            }
            val note = single(e.note,14,gray).apply { if (recorded) setPadding(dp(8),0,0,0) }
            second.put(note,40,1f)
            second.put(text(duration,14,gray).apply { setPadding(dp(6),0,0,0) },40)
            card.put(second)
            page.put(View(this),10)
            page.put(card)
        }
    }

    private fun playTag(tag: TextView, active: Boolean) {
        val graphic = getDrawable(if (active) R.drawable.ic_stop else R.drawable.ic_play)!!.mutate()
        graphic.setTint(green)
        graphic.setBounds(0,0,dp(15),dp(15))
        tag.setCompoundDrawables(graphic,null,null,null)
        tag.compoundDrawablePadding = dp(3)
        tag.text = if (active) "播放中" else "已录音"
        (tag.parent as View).contentDescription = if (active) "停止播放" else "播放录音"
    }

    private fun entryDetail(e: Entry) {
        val recorded = history.file(e).length() > 44
        val form = column().apply { setPadding(dp(22),dp(8),dp(22),0) }
        val date = java.text.SimpleDateFormat("yyyy/MM/dd  HH:mm",java.util.Locale.getDefault()).format(java.util.Date(e.time))
        val kind = if (e.pickup) "抢接" else "拨出"
        form.put(text("$date  ·  $kind ${e.number}",14,gray),34)
        val favorite = CheckBox(this).apply {
            text = "收藏 · 录音不自动清理"
            isChecked = e.favorite
            setTextColor(ink)
        }
        form.put(favorite,50)
        val note = form.field("备注",e.note)
        note.hint = "添加单行备注"
        note.filters = arrayOf(android.text.InputFilter.LengthFilter(100))
        val dialog = AlertDialog.Builder(this).setTitle(if (e.pickup) "来电抢接" else e.title)
            .setView(ScrollView(this).apply { addView(form) })
            .setNegativeButton("取消",null)
            .setNeutralButton("删除记录") { _,_ -> remove(e,false) }
            .setPositiveButton("保存") { _,_ ->
                val clean = note.value().replace(Regex("[\\r\\n]+")," ")
                history.save(e.copy(favorite=favorite.isChecked,note=clean))
                show(2)
            }.create()
        if (recorded) {
            val buttons = row()
            buttons.cell(button("分享录音",mint,green,14) {
                stopPlayer()
                runCatching { startActivity(RecordingProvider.share(this,e.id)) }
                    .onFailure { toast("无法分享录音") }
            },48)
            buttons.cell(button("删除录音",white,0xffb93949.toInt(),14) {
                dialog.dismiss()
                remove(e,true)
            },48)
            form.put(buttons)
        }
        dialog.show()
    }
    private fun remove(e: Entry, audioOnly: Boolean) {
        AlertDialog.Builder(this).setMessage(if (audioOnly) "仅删除本次录音？" else "删除本次记录及录音？")
            .setNegativeButton("取消",null).setPositiveButton("删除") { _,_ ->
                stopPlayer()
                val ok = if (audioOnly) history.deleteAudio(e) else history.delete(e)
                if (!ok) toast("删除失败")
                show(2)
            }.show()
    }

    // Back should leave a live call available from its notification.
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        if (phone != null) moveTaskToBack(true) else super.onBackPressed()
    }

    private fun pickup() {
        val number = store.read().pickup
        if (number.isBlank()) { show(3); toast("请先在拨号规则中设置抢接号码"); return }
        dial(number,"来电抢接",true)
    }
    private fun dial(number: String, title: String, pickup: Boolean = number == store.read().pickup) {
        if (phone != null || pending != null) return
        val s = store.read()
        if (store.unreadable) { show(3); toast("请重新保存服务器密码"); return }
        s.error()?.let { show(3); toast(it); return }
        stopPlayer()
        editor?.dismiss()
        val permissions = mutableListOf<String>()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            permissions.add(Manifest.permission.RECORD_AUDIO)
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            val prefs = getSharedPreferences("phone",MODE_PRIVATE)
            if (!prefs.getBoolean("askedNotifications",false)) {
                permissions.add(Manifest.permission.POST_NOTIFICATIONS)
                prefs.edit().putBoolean("askedNotifications",true).apply()
            }
        }
        if (permissions.isNotEmpty()) {
            pending = Request(number,title,pickup)
            requestPermissions(permissions.toTypedArray(),1)
            return
        }
        overlay.update("呼叫中",0L)
        val entry = history.begin(title,number,pickup)
        val audio = if (history.automatic) history.capture(entry) else null
        root.removeAllViews()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = 0
        root.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xff195d59.toInt(),0xff103d40.toInt(),0xff0c272e.toInt()))
        val pale = 0xffb7e9de.toInt()
        val panel = 0xff305155.toInt()
        fun center(label: String,size: Int,color: Int = white,bold: Boolean = false) =
            text(label,size,color,bold).apply { gravity = Gravity.CENTER }
        val state = center("正在呼叫…",16,pale)
        val clock = Chronometer(this).apply {
            gravity = Gravity.CENTER
            textSize = 26f
            setTextColor(white)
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
                setImageResource(if (pickup) R.drawable.ic_pickup else R.drawable.ic_call)
                setColorFilter(0xffadffea.toInt())
            }
            addView(inner,FrameLayout.LayoutParams(dp(108),dp(108),Gravity.CENTER))
        }
        content.addView(avatar,dp(140),dp(140))
        content.put(View(this),20)
        content.put(center(if (pickup) "来电抢接" else title,30,white,true),56)
        if (!pickup && number != title) content.put(center(number,16,pale),30)
        content.put(state,34)
        content.put(clock,44)
        val indicator = center("",14,0xffffb4a9.toInt())
        content.put(indicator,44)
        content.put(View(this),0,1.4f)
        val controls = row().apply { gravity = Gravity.CENTER }
        fun control(id: Int, label: String, color: Int, size: Int, action: (ImageButton) -> Unit) {
            val wrap = FrameLayout(this)
            wrap.addView(icon(id,label,white,color,action),FrameLayout.LayoutParams(dp(size),dp(size),Gravity.CENTER))
            controls.put(wrap,90,1f)
        }
        fun toggle(v: ImageButton,on: Boolean,description: String) {
            v.isSelected = on
            v.setColorFilter(if (on) ink else white)
            v.background = shape(if (on) mint else panel,48)
            v.contentDescription = description
            v.tooltipText = description
        }
        control(R.drawable.ic_mic,"静音",panel,64) {
            val on = !it.isSelected
            phone?.mute(on)
            toggle(it,on,if (on) "取消静音" else "静音")
            it.setImageResource(if (on) R.drawable.ic_muted else R.drawable.ic_mic)
        }
        control(R.drawable.ic_hangup,"挂断",0xffeb4759.toInt(),78) { phone?.end() }
        control(R.drawable.ic_speaker,"免提",panel,64) {
            val on = !it.isSelected
            if (phone?.speaker(on) == true) toggle(it,on,if (on) "切回听筒" else "免提")
            else toast("无法切换音频设备")
        }
        content.put(controls)
        content.put(View(this),44)
        var connectedAt = 0L
        val back = if (android.os.Build.VERSION.SDK_INT >= 33) {
            android.window.OnBackInvokedCallback { moveTaskToBack(true) }.also {
                onBackInvokedDispatcher.registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,it)
            }
        } else null
        var stopped = false
        var failed = history.automatic && audio == null
        fun finishAudio() {
            if (audio == null || stopped) return
            stopped = true
            failed = audio.length() <= 44
            history.finishCapture(audio) { ok ->
                if (ok) runOnUiThread {
                    if (!isDestroyed && tab == 2 && phone == null && player == null) show(2)
                } else runOnUiThread {
                    if (!isDestroyed) toast("AAC 转码失败，已保留原录音，下次打开时重试")
                }
            }
        }
        var recorded = false
        indicator.setOnClickListener {
            if (phone?.isRecording == true) {
                phone?.stopRecording()
                finishAudio()
                indicator.text = "录音已停止"
                CallService.update(this,entry.id,"通话中",true,false)
            }
        }
        phone = Phone(session,audio,{ msg,connected ->
            state.text = msg
            if (connected && connectedAt == 0L) {
                connectedAt = SystemClock.elapsedRealtime()
                clock.visibility = View.VISIBLE
                clock.base = connectedAt
                clock.start()
            }
            if (connected && history.automatic && !stopped) {
                recorded = recorded || phone?.isRecording == true
                indicator.text = if (recorded) "●  录音中  ·  点此停止" else "录音未启动"
            }
            overlay.update(msg,connectedAt)
            CallService.update(this,entry.id,msg,connected,recorded && !stopped)
        }, { reason ->
            overlay.hide()
            CallService.finish(this,entry.id)
            clock.stop()
            val seconds = if (connectedAt == 0L) 0 else (SystemClock.elapsedRealtime()-connectedAt)/1000
            val result = when {
                connectedAt != 0L -> "已连接"
                reason == "已挂断" -> "已取消"
                else -> "未接通"
            }
            history.save(entry.copy(seconds=seconds,result=result))
            finishAudio()
            if (android.os.Build.VERSION.SDK_INT >= 33 && back != null)
                onBackInvokedDispatcher.unregisterOnBackInvokedCallback(back)
            phone = null
            if (!foreground || isDestroyed || isFinishing) session.close()
            if (!isDestroyed && !isFinishing) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                digits = ""
                show(tab)
                toast(if (connectedAt != 0L && history.automatic && (failed || !recorded)) "通话结束，录音未保存" else reason)
            }
        })
        runCatching { CallService.begin(this,entry.id,pickup,checkNotNull(phone)) }
            .onFailure { toast("无法启动通话通知，请保持应用在前台") }
        phone?.dial(s,number)
    }

    override fun onRequestPermissionsResult(code: Int, names: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code,names,results)
        val request = pending ?: return
        pending = null
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            if (!getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled())
                toast("未允许通知，通话仍可继续")
            dial(request.number,request.title,request.pickup)
        }
        else toast("通话需要麦克风权限")
    }

    override fun onDestroy() {
        overlay.hide()
        if (phone == null) session.close() else phone?.end()
        super.onDestroy()
    }
}
