package cn.vectory.plainsip

import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.Typeface
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.view.MotionEvent
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

internal data class CallsState(val digits: String = "", val collapsed: Boolean = false,
    val firstEntryId: String? = null, val firstOffsetPx: Int = 0)
internal interface CallsActions {
    fun dial(number: String, title: String, fromPad: Boolean)
    fun configureServer()
    fun showConnectionStatus()
    fun openEntry(entry: Entry, changed: (Entry) -> Unit)
    fun stateChanged(state: CallsState)
}
internal class CallsTab(private val context: Context, private val scene: GlassScene,
    private val history: History, private val actions: CallsActions) {
    private fun dp(n: Int) = (n * context.resources.displayMetrics.density + .5f).toInt()
    private val frame = FrameLayout(context)
    val root: View get() = frame
    private val scroll = ScrollView(context).apply { isFillViewport = true; clipToPadding = false }
    private val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(18), dp(16), 0) }
    private val subtitle = label(13f)
    private val registrationPill = label(13f)
    private val setup = label(15f)
    private val empty = label(15f)
    private val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val sheet = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(4), dp(12), dp(10)); isClickable = true }
    private val sheetScroll = object : ScrollView(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val available = if (frame.height > 0) (frame.height - bottomInset - dp(8)).coerceAtLeast(0)
                else (View.MeasureSpec.getSize(heightMeasureSpec) - dp(8)).coerceAtLeast(0)
            super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(available, View.MeasureSpec.AT_MOST))
        }
    }.apply { isVerticalScrollBarEnabled = false; clipToPadding = false; addView(sheet) }
    private val fab = label(24f)
    private val panel = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val display = label(28f)
    private val matches = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val matchScroll = ScrollView(context).apply { addView(matches) }
    private val call = label(19f)
    private val keyViews = mutableListOf<View>()
    private val matcher = PinyinMatcher(createPlatformRomanizer())
    private val adapter = HistoryAdapter(context, scroll, list, history) { entry -> actions.openEntry(entry) { adapterUpdate(it) } }
    private var state = CallsState()
    private var bottomInset = 0
    private var boundSheet = false
    private var boundFab = false
    private var invalidationPosted = false
    private var disposed = false
    private var initialBind = true
    private val saveScroll = Runnable { saveAnchor() }
    private fun saveAnchor() {
        val anchor = adapter.anchor()
        val next = state.copy(firstEntryId = anchor.first, firstOffsetPx = anchor.second)
        if (next != state) { state = next; actions.stateChanged(state) }
    }
    private fun label(size: Float) = TextView(context).apply { textSize = size; setTextColor(context.getColor(R.color.primary)); gravity = Gravity.CENTER_VERTICAL }
    private fun adapterUpdate(entry: Entry) { adapter.updateEntry(entry); invalidate() }
    private fun invalidate() {
        if (invalidationPosted || disposed) return
        invalidationPosted = true
        frame.postOnAnimation { invalidationPosted = false; if (!disposed) scene.invalidateBackdrop() }
    }
    init {
        frame.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        scroll.addView(content)
        val header = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val heading = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        heading.addView(label(28f).apply { setTypeface(null, Typeface.BOLD); setText(R.string.calls) })
        heading.addView(subtitle)
        header.addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
        registrationPill.apply { setPadding(dp(12), dp(8), dp(12), dp(8)); background = LiquidGlass.ripple(context, GlassRole.HEADER, 18f); setOnClickListener { actions.showConnectionStatus() } }
        header.addView(registrationPill)
        content.addView(header)
        setup.apply { setText(R.string.configure_sip); setPadding(dp(16), dp(16), dp(16), dp(16)); background = LiquidGlass.ripple(context, GlassRole.CARD, 22f); setOnClickListener { actions.configureServer() } }
        content.addView(setup, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
        empty.apply { setText(R.string.empty_history); gravity = Gravity.CENTER; setPadding(0, dp(60), 0, dp(60)) }
        content.addView(empty)
        content.addView(list, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
        scroll.setOnScrollChangeListener { _, _, _, _, _ ->
            invalidate(); scroll.removeCallbacks(saveScroll); scroll.postDelayed(saveScroll, 150)
        }
        frame.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updatePanelHeight(); updatePadding(); invalidate() }
        sheet.background = LiquidGlass.background(context, GlassRole.FLOATING, 26f)
        val handle = label(22f).apply { text = "⌄"; gravity = Gravity.CENTER; contentDescription = context.getString(R.string.dialpad_collapse); setOnClickListener { change(state.copy(collapsed = true)) } }
        var handleDown = 0f
        handle.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { handleDown = event.rawY; true }
                MotionEvent.ACTION_UP -> { if (event.rawY - handleDown > dp(20)) change(state.copy(collapsed = true)) else view.performClick(); true }
                MotionEvent.ACTION_CANCEL -> true
                else -> true
            }
        }
        sheet.addView(handle, LinearLayout.LayoutParams(-1, dp(30)))
        val input = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        display.apply {
            gravity = Gravity.CENTER; maxLines = 1; setAutoSizeTextTypeUniformWithConfiguration(16, 32, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
            setOnLongClickListener {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val value = clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty().filter { it in '0'..'9' || it == '*' || it == '#' }
                change(state.copy(digits = state.digits + value)); true
            }
        }
        input.addView(display, LinearLayout.LayoutParams(0, dp(45), 1f))
        val delete = label(24f).apply { text = "⌫"; gravity = Gravity.CENTER; contentDescription = context.getString(R.string.dialpad_backspace)
            setOnClickListener { if (state.digits.isNotEmpty()) change(state.copy(digits = state.digits.dropLast(1))) }
            setOnLongClickListener { performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); change(state.copy(digits = "")); true } }
        input.addView(delete, LinearLayout.LayoutParams(dp(48), dp(48)))
        panel.addView(input)
        panel.addView(matchScroll, LinearLayout.LayoutParams(-1, dp(132)))
        sheet.addView(panel)
        val keys = listOf("1" to "", "2" to "ABC", "3" to "DEF", "4" to "GHI", "5" to "JKL", "6" to "MNO", "7" to "PQRS", "8" to "TUV", "9" to "WXYZ", "*" to "", "0" to "+", "#" to "")
        keys.chunked(3).forEach { group ->
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            group.forEach { (digit, sub) ->
                val key = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; background = LiquidGlass.ripple(context, GlassRole.KEY, 18f); contentDescription = digit
                    setOnClickListener { performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); appendKey(digit) } }
                key.addView(label(23f).apply { text = digit; gravity = Gravity.CENTER })
                if (sub.isNotEmpty()) key.addView(label(9f).apply { text = sub; gravity = Gravity.CENTER })
                keyViews.add(key)
                row.addView(key, LinearLayout.LayoutParams(0, dp(52), 1f))
            }
            sheet.addView(row)
        }
        call.apply { setTextColor(context.getColor(R.color.on_accent)); gravity = Gravity.CENTER
            val fill = GradientDrawable().apply { setColor(context.getColor(R.color.accent)); cornerRadius = dp(22).toFloat() }
            val mask = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dp(22).toFloat() }
            background = RippleDrawable(ColorStateList.valueOf(0x44ffffff), fill, mask); setOnClickListener {
            if (state.digits.isEmpty()) { history.entries().firstOrNull()?.number?.let { change(state.copy(digits = it.filter { c -> c in '0'..'9' || c == '*' || c == '#' })) } }
            else actions.dial(state.digits, state.digits, true)
        } }
        sheet.addView(call, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(4) })
        frame.addView(sheetScroll, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { leftMargin = dp(16); rightMargin = dp(16) })
        fab.apply { text = "▦"; gravity = Gravity.CENTER; contentDescription = context.getString(R.string.dialpad_expand); background = LiquidGlass.ripple(context, GlassRole.FLOATING, 28f); setOnClickListener { change(state.copy(collapsed = false)) } }
        frame.addView(fab, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.BOTTOM or Gravity.END).apply { rightMargin = dp(20) })
    }
    fun bind(state: CallsState, settings: Settings, contacts: List<Contact>, registration: RegistrationSnapshot) {
        this.state = state.copy(digits = state.digits.filter { it in '0'..'9' || it == '*' || it == '#' })
        subtitle.text = listOf(settings.user, settings.serverLabel).filter { it.isNotBlank() }.joinToString(" · ")
        setup.visibility = if (settings.error() != null) View.VISIBLE else View.GONE
        matcher.rebuild(contacts, settings)
        updateRegistration(registration)
        refreshHistory()
        render()
        if (initialBind) { initialBind = false; adapter.restore(state.firstEntryId, state.firstOffsetPx) }
    }
    fun updateRegistration(snapshot: RegistrationSnapshot) { registrationPill.text = context.getString(snapshot.state.label); registrationPill.contentDescription = listOf(registrationPill.text, snapshot.detail).filter { it.isNotBlank() }.joinToString(" · ") }
    fun setBottomInset(px: Int) { bottomInset = px.coerceAtLeast(0); (sheetScroll.layoutParams as FrameLayout.LayoutParams).bottomMargin = bottomInset + dp(8); sheetScroll.requestLayout(); (fab.layoutParams as FrameLayout.LayoutParams).bottomMargin = bottomInset + dp(8); fab.requestLayout(); updatePadding() }
    fun refreshHistory() { val entries = history.entries(); adapter.submit(entries, true); empty.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE; invalidate() }
    fun onBack(): Boolean { if (state.digits.isEmpty()) return false; change(state.copy(digits = "")); return true }
    fun currentState(): CallsState {
        val anchor = adapter.anchor()
        return state.copy(firstEntryId = anchor.first, firstOffsetPx = anchor.second)
    }
    fun dispose() { scroll.removeCallbacks(saveScroll); saveAnchor(); disposed = true; if (boundSheet) scene.unbindBackdrop(sheet); if (boundFab) scene.unbindBackdrop(fab); boundSheet = false; boundFab = false }
    private fun appendKey(value: String) {
        if (state.digits.length >= 20) { Toast.makeText(context, R.string.digit_limit, Toast.LENGTH_SHORT).show(); return }
        change(state.copy(digits = state.digits + value))
    }
    private fun change(next: CallsState) {
        val wasCollapsed = state.collapsed
        val anchor = adapter.anchor()
        state = next.copy(firstEntryId = anchor.first, firstOffsetPx = anchor.second)
        sheet.animate().cancel()
        val animateCollapse = wasCollapsed != state.collapsed && android.animation.ValueAnimator.areAnimatorsEnabled() && !LiquidGlass.reduced(context)
        render(deferSheetUnbind = animateCollapse && state.collapsed)
        if (animateCollapse) {
            if (state.collapsed) {
                sheet.visibility = View.VISIBLE
                sheet.animate().translationY(sheet.height.toFloat() + dp(16)).alpha(0f).setDuration(180).withEndAction {
                    if (state.collapsed) {
                        sheet.visibility = View.GONE
                        if (boundSheet) { scene.unbindBackdrop(sheet); boundSheet = false }
                    }
                    sheet.translationY = 0f; sheet.alpha = 1f
                    invalidate()
                }.start()
            } else {
                sheet.translationY = dp(40).toFloat(); sheet.alpha = 0f
                sheet.animate().translationY(0f).alpha(1f).setDuration(180).withEndAction { invalidate() }.start()
            }
        }
        actions.stateChanged(state)
    }
    private fun updatePanelHeight() {
        if (frame.height <= 0) return
        val usable = frame.height - bottomInset
        val keyHeight = ((usable - dp(30 + 48 + 40 + if (state.digits.isEmpty()) 0 else 45 + 44)) / 4).coerceIn(dp(34), dp(52))
        keyViews.forEach { key -> if (key.layoutParams.height != keyHeight) { key.layoutParams.height = keyHeight; key.requestLayout() } }
        val available = (usable - dp(30 + 48 + 40 + 45) - 4 * keyHeight).coerceAtLeast(0)
        val height = minOf(dp(132), available.coerceAtLeast(dp(44)))
        if (matchScroll.layoutParams.height != height) { matchScroll.layoutParams.height = height; matchScroll.requestLayout() }
    }
    private fun updatePadding() { val height = if (state.collapsed) dp(64) else sheetScroll.height; val padding = bottomInset + height + dp(24); if (content.paddingBottom != padding) content.setPadding(content.paddingLeft, content.paddingTop, content.paddingRight, padding) }
    private fun render(deferSheetUnbind: Boolean = false) {
        if (!deferSheetUnbind) sheet.visibility = if (state.collapsed) View.GONE else View.VISIBLE
        fab.visibility = if (state.collapsed) View.VISIBLE else View.GONE
        if (state.collapsed) {
            if (!deferSheetUnbind && boundSheet) { scene.unbindBackdrop(sheet); boundSheet = false }
            if (!boundFab) { scene.bindBackdrop(fab, 28f); boundFab = true }
        } else {
            if (boundFab) { scene.unbindBackdrop(fab); boundFab = false }
            if (!boundSheet) { scene.bindBackdrop(sheet, 26f); boundSheet = true }
        }
        panel.visibility = if (state.digits.isEmpty()) View.GONE else View.VISIBLE
        display.text = state.digits
        call.text = if (state.digits.isEmpty()) "↻  ${context.getString(R.string.redial_short)}" else "☎  ${context.getString(R.string.call)}"
        matches.removeAllViews()
        if (state.digits.isNotEmpty()) {
            val found = matcher.search(state.digits)
            if (found.isEmpty()) matches.addView(label(13f).apply { setText(R.string.no_matches); gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(8)) })
            found.forEach { match ->
                val title = SpannableString(match.contact.name)
                match.nameRanges.forEach { range -> if (range.first >= 0 && range.last < title.length) title.setSpan(ForegroundColorSpan(context.getColor(R.color.accent)), range.first, range.last + 1, 0) }
                val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8), dp(4), dp(8), dp(4)); background = LiquidGlass.ripple(context, GlassRole.MESSAGE, 14f); setOnClickListener { actions.dial(match.dialNumber, match.contact.name, true) } }
                val details = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                details.addView(label(14f).apply { text = title; maxLines = 1 })
                details.addView(label(12f).apply {
                    val value = SpannableString("${match.contact.number} · ${context.getString(match.contact.category.label)}")
                    match.numberRange?.let { range -> if (range.first >= 0 && range.last < match.contact.number.length) value.setSpan(ForegroundColorSpan(context.getColor(R.color.accent)), range.first, range.last + 1, 0) }
                    text = value; maxLines = 1
                })
                row.addView(details, LinearLayout.LayoutParams(0, -2, 1f)); row.addView(label(20f).apply { text = "☎" })
                matches.addView(row, LinearLayout.LayoutParams(-1, dp(44)))
            }
        }
        sheet.post { updatePanelHeight(); updatePadding(); invalidate() }
        invalidate()
    }
}
