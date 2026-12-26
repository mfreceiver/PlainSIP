package cn.vectory.plainsip

import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.Typeface
import android.text.SpannableString
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.view.MotionEvent
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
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
    private val registrationPill = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private val registrationDot = View(context)
    private val registrationLabel = label(13f)
    private val setup = label(15f)
    private val empty = label(15f)
    private val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val sheet = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(14)); isClickable = true; elevation = dp(8).toFloat() }
    private val sheetScroll = object : ScrollView(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val reserve = if (state.digits.isNotEmpty()) dp(96) else dp(8)
            val available = if (frame.height > 0) (frame.height - bottomInset - reserve).coerceAtLeast(0)
                else (View.MeasureSpec.getSize(heightMeasureSpec) - reserve).coerceAtLeast(0)
            super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(available, View.MeasureSpec.AT_MOST))
        }
    }.apply { isVerticalScrollBarEnabled = false; clipToPadding = false; addView(sheet) }
    private val fab = ImageView(context)
    private val display = label(28f)
    private val searchContent = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(18), dp(16), 0) }
    private val searchScroll = ScrollView(context).apply { isFillViewport = true; clipToPadding = false; addView(searchContent) }
    private val call = ImageView(context)
    private val delete = ImageView(context)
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
    private var pendingAnchor: Pair<String?, Int>? = null
    private val saveScroll = Runnable { saveAnchor() }
    private fun liveAnchor(): Pair<String?, Int> {
        val pending = pendingAnchor
        return if (pending != null || scroll.visibility != View.VISIBLE || scroll.height <= 0)
            pending ?: (state.firstEntryId to state.firstOffsetPx)
        else adapter.anchor()
    }
    private fun saveAnchor() {
        val anchor = liveAnchor()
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
        frame.addView(searchScroll, FrameLayout.LayoutParams(-1, -1))
        searchScroll.setOnScrollChangeListener { _, _, _, _, _ -> invalidate() }
        val header = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val heading = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        heading.addView(label(28f).apply { setTypeface(null, Typeface.BOLD); setText(R.string.calls) })
        heading.addView(subtitle)
        header.addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
        registrationPill.apply { setPadding(dp(12), dp(7), dp(12), dp(7)); background = LiquidGlass.ripple(context, GlassRole.HEADER, 20f); setOnClickListener { actions.showConnectionStatus() }
            addView(registrationDot, LinearLayout.LayoutParams(dp(8), dp(8)))
            addView(registrationLabel, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) })
        }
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
        sheet.background = LiquidGlass.background(context, GlassRole.FLOATING, 28f)
        sheetScroll.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updatePadding() }
        display.apply {
            gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.START
            setTypeface(Typeface.create("sans-serif", Typeface.BOLD)); setAutoSizeTextTypeUniformWithConfiguration(20, 32, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
            setOnLongClickListener {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val value = clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty().filter { it in '0'..'9' || it == '*' || it == '#' }
                change(state.copy(digits = state.digits + value)); true
            }
        }
        sheet.addView(display, LinearLayout.LayoutParams(-1, dp(45)).apply { bottomMargin = dp(8) })
        val keys = listOf("1" to "", "2" to "ABC", "3" to "DEF", "4" to "GHI", "5" to "JKL", "6" to "MNO", "7" to "PQRS", "8" to "TUV", "9" to "WXYZ", "*" to "", "0" to "+", "#" to "")
        keys.chunked(3).forEachIndexed { rowIndex, group ->
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            group.forEachIndexed { column, (digit, sub) ->
                val key = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                    background = LiquidGlass.ripple(context, GlassRole.KEY, 34f); contentDescription = digit
                    setOnClickListener { performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); appendKey(digit) }
                    setOnTouchListener { view, event ->
                        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
                            when (event.actionMasked) {
                                MotionEvent.ACTION_DOWN -> view.animate().scaleX(.94f).scaleY(.94f).setDuration(90).start()
                                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                            }
                        }
                        false
                    }
                }
                key.addView(label(26f).apply { text = digit; gravity = Gravity.CENTER; includeFontPadding = false })
                if (sub.isNotEmpty()) key.addView(label(9f).apply { text = sub; gravity = Gravity.CENTER; includeFontPadding = false; letterSpacing = .08f; alpha = .75f; setTextColor(context.getColor(R.color.secondary)) })
                keyViews.add(key)
                row.addView(key, LinearLayout.LayoutParams(0, dp(64), 1f).apply { if (column > 0) leftMargin = dp(10) })
            }
            sheet.addView(row, LinearLayout.LayoutParams(-1, -2).apply { if (rowIndex > 0) topMargin = dp(8) })
        }
        val actionRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val collapseColumn = FrameLayout(context)
        val collapse = ImageView(context).apply {
            setImageResource(R.drawable.ic_dialpad); setColorFilter(context.getColor(R.color.secondary)); alpha = .72f
            scaleType = ImageView.ScaleType.CENTER; background = circleRipple(null, 0x33006874)
            contentDescription = context.getString(R.string.dialpad_collapse); tooltipText = contentDescription
            setOnClickListener { change(state.copy(collapsed = true)) }
        }
        collapseColumn.addView(collapse, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER))
        actionRow.addView(collapseColumn, LinearLayout.LayoutParams(0, dp(62), 1f))
        val callColumn = FrameLayout(context)
        call.apply {
            scaleType = ImageView.ScaleType.FIT_CENTER; elevation = dp(6).toFloat()
            setOnClickListener {
                if (state.digits.isEmpty()) history.entries().firstOrNull()?.number?.let { change(state.copy(digits = it.filter { c -> c in '0'..'9' || c == '*' || c == '#' })) }
                else actions.dial(state.digits, state.digits, true)
            }
        }
        callColumn.addView(call, FrameLayout.LayoutParams(dp(62), dp(62), Gravity.CENTER))
        actionRow.addView(callColumn, LinearLayout.LayoutParams(0, dp(70), 1f).apply { leftMargin = dp(10) })
        val deleteColumn = FrameLayout(context)
        delete.apply {
            setImageResource(R.drawable.ic_delete); setColorFilter(context.getColor(R.color.primary)); scaleType = ImageView.ScaleType.CENTER
            background = circleRipple(null, 0x33006874); contentDescription = context.getString(R.string.dialpad_backspace)
            setOnClickListener { if (state.digits.isNotEmpty()) change(state.copy(digits = state.digits.dropLast(1))) }
            setOnLongClickListener { performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); change(state.copy(digits = "")); true }
        }
        deleteColumn.addView(delete, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER))
        actionRow.addView(deleteColumn, LinearLayout.LayoutParams(0, dp(62), 1f).apply { leftMargin = dp(10) })
        sheet.addView(actionRow, LinearLayout.LayoutParams(-1, dp(70)).apply { topMargin = dp(8) })
        frame.addView(sheetScroll, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { leftMargin = dp(16); rightMargin = dp(16) })
        fab.apply { setImageResource(R.drawable.ic_dialpad); setColorFilter(context.getColor(R.color.primary)); scaleType = ImageView.ScaleType.CENTER; contentDescription = context.getString(R.string.dialpad_expand); background = LiquidGlass.ripple(context, GlassRole.FLOATING, 28f); setOnClickListener { change(state.copy(collapsed = false)) } }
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
        if (initialBind) {
            initialBind = false
            if (state.firstEntryId != null || state.firstOffsetPx != 0) {
                pendingAnchor = state.firstEntryId to state.firstOffsetPx
                applyPendingAnchor()
            }
        }
    }
    private fun applyPendingAnchor() {
        val pending = pendingAnchor ?: return
        if (scroll.visibility != View.VISIBLE || list.childCount == 0) return
        scroll.post {
            if (disposed || scroll.visibility != View.VISIBLE) return@post
            val current = pendingAnchor ?: return@post
            pendingAnchor = null
            adapter.restore(current.first, current.second)
        }
    }
    fun updateRegistration(snapshot: RegistrationSnapshot) {
        registrationLabel.setText(if (snapshot.state == Registration.READY && snapshot.onBackup) R.string.backup_ready else snapshot.state.label)
        val color = when (snapshot.state) { Registration.READY -> R.color.accent; Registration.WAITING, Registration.IDLE -> R.color.secondary; else -> R.color.danger }
        registrationDot.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(context.getColor(color)) }
        registrationPill.contentDescription = listOf(registrationLabel.text.toString(), snapshot.detail).filter { it.isNotBlank() }.joinToString(" · ")
    }
    fun setBottomInset(px: Int) { bottomInset = px.coerceAtLeast(0); (sheetScroll.layoutParams as FrameLayout.LayoutParams).bottomMargin = bottomInset + dp(8); sheetScroll.requestLayout(); (fab.layoutParams as FrameLayout.LayoutParams).bottomMargin = bottomInset + dp(8); fab.requestLayout(); updatePadding() }
    fun refreshHistory() { val entries = history.entries(); adapter.submit(entries, true); empty.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE; invalidate() }
    fun onBack(): Boolean { if (state.digits.isEmpty()) return false; change(state.copy(digits = "")); return true }
    fun currentState(): CallsState {
        val anchor = liveAnchor()
        return state.copy(firstEntryId = anchor.first, firstOffsetPx = anchor.second)
    }
    fun dispose() { scroll.removeCallbacks(saveScroll); saveAnchor(); disposed = true; if (boundSheet) scene.unbindBackdrop(sheet); if (boundFab) scene.unbindBackdrop(fab); boundSheet = false; boundFab = false }
    private fun appendKey(value: String) {
        if (state.digits.length >= 20) { Toast.makeText(context, R.string.digit_limit, Toast.LENGTH_SHORT).show(); return }
        change(state.copy(digits = state.digits + value))
    }
    private fun change(next: CallsState) {
        val wasCollapsed = state.collapsed
        val anchor = liveAnchor()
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
    private fun circleRipple(fill: GradientDrawable?, rippleColor: Int): RippleDrawable {
        val mask = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) }
        return RippleDrawable(ColorStateList.valueOf(rippleColor), fill, mask)
    }
    private fun updatePanelHeight() {
        if (frame.height <= 0) return
        val usable = frame.height - bottomInset - dp(8)
        val fixed = dp(28 + 24 + 8 + 70 + if (state.digits.isEmpty()) 0 else 53)
        val keyHeight = ((usable - fixed) / 4).coerceIn(dp(48), dp(64))
        keyViews.forEach { key -> if (key.layoutParams.height != keyHeight) { key.layoutParams.height = keyHeight; key.requestLayout() } }
    }
    private fun updatePadding() {
        val height = if (state.collapsed) dp(64) else sheetScroll.height
        val padding = bottomInset + height + dp(24)
        listOf(content, searchContent).forEach { if (it.paddingBottom != padding) it.setPadding(it.paddingLeft, it.paddingTop, it.paddingRight, padding) }
        val emptyView = searchContent.findViewWithTag<View>("no_matches")
        emptyView?.minimumHeight = (frame.height - padding - searchContent.paddingTop).coerceAtLeast(0)
    }
    private fun render(deferSheetUnbind: Boolean = false) {
        if (!deferSheetUnbind) sheet.visibility = if (state.collapsed) View.GONE else View.VISIBLE
        fab.visibility = if (state.collapsed) View.VISIBLE else View.GONE
        if (state.collapsed) {
            if (!deferSheetUnbind && boundSheet) { scene.unbindBackdrop(sheet); boundSheet = false }
            if (!boundFab) { scene.bindBackdrop(fab, 28f); boundFab = true }
        } else {
            if (boundFab) { scene.unbindBackdrop(fab); boundFab = false }
            if (!boundSheet) { scene.bindBackdrop(sheet, 28f); boundSheet = true }
        }
        val dialing = state.digits.isNotEmpty()
        scroll.visibility = if (dialing) View.GONE else View.VISIBLE
        searchScroll.visibility = if (dialing) View.VISIBLE else View.GONE
        if (!dialing) applyPendingAnchor()
        display.visibility = if (dialing) View.VISIBLE else View.GONE
        display.text = state.digits
        delete.visibility = if (dialing) View.VISIBLE else View.INVISIBLE
        val dark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val colors = if (dialing) {
            if (dark) intArrayOf(0xff00cee3.toInt(), 0xff0097ac.toInt()) else intArrayOf(0xff007f8d.toInt(), 0xff005b66.toInt())
        } else {
            if (dark) intArrayOf(0xff1c4b54.toInt(), 0xff12333b.toInt()) else intArrayOf(0xffe4f4f5.toInt(), 0xffc4e5e9.toInt())
        }
        val fill = GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
            shape = GradientDrawable.OVAL
            setStroke(if (dialing) dp(1) else (1.2f * context.resources.displayMetrics.density + .5f).toInt(), if (dialing || dark) 0x55ffffff else 0xaaffffff.toInt())
        }
        call.background = circleRipple(fill, if (dialing) 0x44ffffff else 0x33006874)
        call.setImageResource(if (dialing) R.drawable.ic_call else R.drawable.ic_redial)
        val iconPadding = dp(if (dialing) 18 else 19)
        call.setPadding(iconPadding, iconPadding, iconPadding, iconPadding)
        call.setColorFilter(context.getColor(if (dialing) R.color.on_accent else R.color.accent))
        call.contentDescription = context.getString(if (dialing) R.string.call else R.string.redial)
        call.tooltipText = call.contentDescription
        searchContent.removeAllViews()
        if (dialing) {
            val found = matcher.search(state.digits, Int.MAX_VALUE)
            if (found.isEmpty()) searchContent.addView(label(15f).apply { tag = "no_matches"; setText(R.string.no_matches); gravity = Gravity.CENTER; setTextColor(context.getColor(R.color.secondary)) }, LinearLayout.LayoutParams(-1, -2))
            found.forEach { match ->
                val title = SpannableString(match.contact.name)
                match.nameRanges.forEach { range -> if (range.first >= 0 && range.last < title.length) title.setSpan(ForegroundColorSpan(context.getColor(R.color.accent)), range.first, range.last + 1, 0) }
                val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(56); setPadding(dp(14), dp(8), dp(14), dp(8)); background = LiquidGlass.ripple(context, GlassRole.CARD, 18f); setOnClickListener { actions.dial(match.dialNumber, match.contact.name, true) } }
                val details = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                details.addView(label(15f).apply { text = title; maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
                val meta = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                val number = SpannableString(match.contact.number)
                match.numberRange?.let { range -> if (range.first >= 0 && range.last < number.length) number.setSpan(ForegroundColorSpan(context.getColor(R.color.accent)), range.first, range.last + 1, 0) }
                meta.addView(label(12f).apply { text = number; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setTextColor(context.getColor(R.color.secondary)) }, LinearLayout.LayoutParams(0, -2, 1f))
                meta.addView(label(10f).apply { setText(match.contact.category.label); setTextColor(context.getColor(R.color.secondary)); setPadding(dp(7), dp(2), dp(7), dp(2)); background = LiquidGlass.background(context, GlassRole.HEADER, 10f) }, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(6) })
                details.addView(meta)
                row.addView(details, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(ImageView(context).apply { setImageResource(R.drawable.ic_call); setColorFilter(context.getColor(R.color.accent)) }, LinearLayout.LayoutParams(dp(20), dp(20)).apply { leftMargin = dp(12) })
                searchContent.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })
            }
        }
        sheet.post { updatePanelHeight(); updatePadding(); invalidate() }
        invalidate()
    }
}
