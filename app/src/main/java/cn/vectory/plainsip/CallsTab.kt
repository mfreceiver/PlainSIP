package cn.vectory.plainsip

import androidx.core.view.isEmpty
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
import android.view.ViewConfiguration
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
    fun retryRegistration()
    fun showConnectionStatus()
    fun openEntry(entry: Entry, changed: (Entry) -> Unit)
    fun stateChanged(state: CallsState)
}
internal class CallsTab(private val context: Context, private val scene: GlassScene,
    private val history: History, private val actions: CallsActions) {
    private fun dp(n: Int) = (n * context.resources.displayMetrics.density + .5f).toInt()
    private val frame = FrameLayout(context)
    val root: View get() = frame
    private val scroll = object : MomentumScrollView(context) {
        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            if (!isEnabled) return false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { historyTouchY = event.y; userDraggingHistory = false }
                MotionEvent.ACTION_MOVE -> {
                    if (kotlin.math.abs(event.y - historyTouchY) > ViewConfiguration.get(context).scaledTouchSlop) {
                        userDraggingHistory = true
                    }
                    if (userDraggingHistory && state.digits.isEmpty() && !state.collapsed) setCollapsedFromScroll()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> userDraggingHistory = false
            }
            return super.dispatchTouchEvent(event)
        }
        override fun onGenericMotionEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_SCROLL &&
                event.getAxisValue(MotionEvent.AXIS_VSCROLL) != 0f &&
                state.digits.isEmpty() && !state.collapsed) {
                setCollapsedFromScroll()
            }
            return super.onGenericMotionEvent(event)
        }
    }.apply { isFillViewport = true; isVerticalScrollBarEnabled = false; clipToPadding = false }
    private val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(18), dp(16), 0) }
    private val subtitle = label(13f)
    private val registrationPill = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private val registrationDot = View(context)
    private val retry = label(14f)
    private val registrationLabel = label(13f)
    private val setup = label(15f)
    private var accountConfigured = false
    private val empty = label(15f)
    private val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val sheet = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(14)); isClickable = true; elevation = dp(8).toFloat() }
    private val sheetScroll = object : ScrollView(context) {
        override fun dispatchTouchEvent(event: MotionEvent): Boolean =
            if (targetCollapsed) false else super.dispatchTouchEvent(event)
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val reserve = if (state.digits.isNotEmpty()) dp(96) else dp(8)
            val available = if (frame.height > 0) (frame.height - bottomInset - reserve).coerceAtLeast(0)
                else (View.MeasureSpec.getSize(heightMeasureSpec) - reserve).coerceAtLeast(0)
            super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(available, View.MeasureSpec.AT_MOST))
        }
    }.apply { isVerticalScrollBarEnabled = false; clipToPadding = false; addView(sheet) }
    private val display = label(28f)
    private val searchContent = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(18), dp(16), 0) }
    private val searchScroll = object : MomentumScrollView(context) {
        override fun dispatchTouchEvent(event: MotionEvent): Boolean =
            if (!isEnabled) false else super.dispatchTouchEvent(event)
    }.apply { isFillViewport = true; isVerticalScrollBarEnabled = false; clipToPadding = false; addView(searchContent) }
    private val call = ImageView(context)
    private val delete = ImageView(context)
    private val keyViews = mutableListOf<View>()
    private val matcher = PinyinMatcher(createPlatformRomanizer())
    private val adapter = HistoryAdapter(context, scroll, list, history) { entry -> actions.openEntry(entry) { adapterUpdate(it) } }
    private var state = CallsState()
    private var bottomInset = 0
    private val motion = DialpadMotion()
    private var targetCollapsed = false
    private var sheetAnimating = false
    private var lastRegistration: Registration? = null
    private var active = true
    private var currentMatchIds = setOf<String>()
    private val searchRows = mutableMapOf<String, LinearLayout>()
    private var boundSheet = false
    private var invalidationPosted = false
    private var disposed = false
    private var userDraggingHistory = false
    private var historyTouchY = 0f
    private var initialBind = true
    private var pendingAnchor: Pair<String?, Int>? = null
    private val saveScroll = Runnable { saveAnchor() }
    private val invalidateTask = Runnable { invalidationPosted = false; if (!disposed) scene.invalidateBackdrop() }
    private val sheetLayoutTask = Runnable { if (!disposed) { updatePanelHeight(); updatePadding(); invalidate() } }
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
        if (invalidationPosted || disposed || sheetAnimating) return
        invalidationPosted = true
        frame.postOnAnimation(invalidateTask)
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
        retry.apply {
            setText(R.string.retry)
            setTextColor(context.getColor(R.color.accent))
            gravity = Gravity.CENTER
            minWidth = dp(48)
            background = circleRipple(null, 0x33006874)
            setOnClickListener { actions.retryRegistration() }
        }
        header.addView(retry, LinearLayout.LayoutParams(-2, dp(48)).apply { leftMargin = dp(6) })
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
                    isDuplicateParentStateEnabled = true
                    background = LiquidGlass.ripple(context, GlassRole.KEY, 34f)
                }
                // Keep the entire column tappable even though the visible key is circular.
                val cell = FrameLayout(context).apply {
                    contentDescription = digit
                    addView(key, FrameLayout.LayoutParams(dp(64), dp(64), Gravity.CENTER))
                    setOnClickListener { appendKey(digit) }
                    Motion.attachPressScale(this, 0.94f, HapticFeedbackConstants.VIRTUAL_KEY)
                }
                key.addView(label(26f).apply { text = digit; gravity = Gravity.CENTER; includeFontPadding = false })
                if (sub.isNotEmpty()) key.addView(label(9f).apply { text = sub; gravity = Gravity.CENTER; includeFontPadding = false; letterSpacing = .08f; alpha = .75f; setTextColor(context.getColor(R.color.secondary)) })
                keyViews.add(key)
                row.addView(cell, LinearLayout.LayoutParams(0, -2, 1f).apply { if (column > 0) leftMargin = dp(10) })
            }
            sheet.addView(row, LinearLayout.LayoutParams(-1, -2).apply { if (rowIndex > 0) topMargin = dp(8) })
        }
        val actionRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        actionRow.addView(FrameLayout(context), LinearLayout.LayoutParams(0, dp(62), 1f))
        val callColumn = FrameLayout(context)
        call.apply {
            scaleType = ImageView.ScaleType.FIT_CENTER; elevation = dp(6).toFloat()
            setOnClickListener {
                if (state.digits.isNotEmpty()) actions.dial(state.digits, state.digits, true)
            }
        }
        callColumn.addView(call, FrameLayout.LayoutParams(dp(62), dp(62), Gravity.CENTER))
        actionRow.addView(callColumn, LinearLayout.LayoutParams(0, dp(70), 1f).apply { leftMargin = dp(10) })
        val deleteColumn = FrameLayout(context)
        delete.apply {
            setImageResource(R.drawable.ic_delete); setColorFilter(context.getColor(R.color.primary)); scaleType = ImageView.ScaleType.CENTER
            background = circleRipple(null, 0x33006874); contentDescription = context.getString(R.string.dialpad_backspace)
            setOnClickListener { if (hasDigits) change(state.copy(digits = state.digits.dropLast(1))) }
            setOnLongClickListener { performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); clearDigits(); true }
        }
        deleteColumn.addView(delete, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER))
        actionRow.addView(deleteColumn, LinearLayout.LayoutParams(0, dp(62), 1f).apply { leftMargin = dp(10) })
        sheet.addView(actionRow, LinearLayout.LayoutParams(-1, dp(70)).apply { topMargin = dp(8) })
        frame.addView(sheetScroll, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { leftMargin = dp(8); rightMargin = dp(8) })
    }
    fun bind(state: CallsState, settings: Settings, contacts: List<Contact>, registration: RegistrationSnapshot) {
        motion.cancelSheet()
        this.state = state.copy(digits = state.digits.filter { it in '0'..'9' || it == '*' || it == '#' })
        subtitle.text = listOf(settings.user, settings.serverLabel).filter { it.isNotBlank() }.joinToString(" · ")
        accountConfigured = settings.error() == null
        setup.visibility = if (accountConfigured) View.GONE else View.VISIBLE
        matcher.rebuild(contacts, settings)
        updateRegistration(registration)
        refreshHistory()
        targetCollapsed = this.state.collapsed
        applySheetState()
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
        if (scroll.visibility != View.VISIBLE || list.isEmpty()) return
        scroll.post {
            if (disposed || scroll.visibility != View.VISIBLE) return@post
            val current = pendingAnchor ?: return@post
            pendingAnchor = null
            adapter.restore(current.first, current.second)
        }
    }
    fun updateRegistration(snapshot: RegistrationSnapshot) {
        if (lastRegistration != snapshot.state) {
            lastRegistration = snapshot.state
            if (active) motion.registration(registrationDot, snapshot.state)
        }
        retry.visibility = if (snapshot.canRetry(accountConfigured)) View.VISIBLE else View.GONE
        registrationLabel.setText(if (snapshot.state == Registration.READY && snapshot.onBackup) R.string.backup_ready else snapshot.state.label)
        val color = when (snapshot.state) { Registration.READY -> R.color.accent; Registration.WAITING, Registration.IDLE -> R.color.secondary; else -> R.color.danger }
        registrationDot.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(context.getColor(color)) }
        registrationPill.contentDescription = listOf(registrationLabel.text.toString(), snapshot.detail).filter { it.isNotBlank() }.joinToString(" · ")
    }
    fun setBottomInset(px: Int) { bottomInset = px.coerceAtLeast(0); (sheetScroll.layoutParams as FrameLayout.LayoutParams).bottomMargin = bottomInset + dp(8); sheetScroll.requestLayout(); updatePadding() }
    fun setCollapsed(collapsed: Boolean) { if (state.collapsed != collapsed) change(state.copy(collapsed = collapsed)) }
    private fun setCollapsedFromScroll() { if (!state.collapsed) change(state.copy(collapsed = true), true) }
    fun refreshHistory() { val entries = history.entries(); adapter.submit(entries, true, initialBind && (state.firstEntryId != null || state.firstOffsetPx != 0)); empty.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE; invalidate() }
    val hasDigits get() = state.digits.isNotEmpty()
    fun clearDigits() { if (hasDigits) change(state.copy(digits = "")) }
    fun currentState(): CallsState {
        val anchor = liveAnchor()
        return state.copy(firstEntryId = anchor.first, firstOffsetPx = anchor.second)
    }
    fun setActive(active: Boolean) {
        this.active = active
        if (active) {
            if (lastRegistration == Registration.WAITING) motion.registration(registrationDot, Registration.WAITING)
        } else {
            motion.cancelRegistration(registrationDot)
        }
    }
    fun dispose() { userDraggingHistory = false; scroll.removeCallbacks(saveScroll); saveAnchor(); disposed = true; frame.removeCallbacks(invalidateTask); sheet.removeCallbacks(sheetLayoutTask); searchContent.findViewWithTag<View>("no_matches")?.animate()?.cancel(); adapter.dispose(); motion.cancelAll(); motion.resetDigit(display); scene.setExcludedSubtree(null); scene.setAmbientPaused(this, false); if (boundSheet) scene.unbindBackdrop(sheet); boundSheet = false }
    private fun appendKey(value: String) {
        if (state.digits.length >= 20) { Toast.makeText(context, R.string.digit_limit, Toast.LENGTH_SHORT).show(); return }
        change(state.copy(digits = state.digits + value))
    }
    private fun change(next: CallsState, fromScroll: Boolean = false) {
        val previous = state
        val anchor = liveAnchor()
        state = next.copy(firstEntryId = anchor.first, firstOffsetPx = anchor.second)
        if (previous.collapsed != state.collapsed) animateSheet(state.collapsed, fromScroll)
        val digitChange = previous.digits != state.digits
        render(if (previous.digits.isNotEmpty() != state.digits.isNotEmpty()) true else null)
        if (digitChange) {
            if (Motion.enabled() && kotlin.math.abs(previous.digits.length - state.digits.length) == 1 &&
                (state.digits.startsWith(previous.digits) || previous.digits.startsWith(state.digits)))
                motion.digit(display, if (state.digits.length > previous.digits.length) dp(3).toFloat() else -dp(3).toFloat())
            else motion.resetDigit(display)
        }
        actions.stateChanged(state)
    }
    private fun applySheetState() {
        sheetAnimating = false
        sheetScroll.visibility = if (targetCollapsed) View.GONE else View.VISIBLE
        sheet.translationY = 0f; sheet.alpha = 1f
        sheetScroll.importantForAccessibility = if (targetCollapsed) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        if (targetCollapsed) {
            scene.setExcludedSubtree(null)
            if (boundSheet) { scene.unbindBackdrop(sheet); boundSheet = false }
        } else {
            if (!boundSheet) { scene.bindBackdrop(sheet, 28f); boundSheet = true }
            scene.setExcludedSubtree(sheetScroll)
        }
        scene.setAmbientPaused(this, false)
        scene.requestFinalCapture()
    }
    private fun animateSheet(collapsed: Boolean, fromScroll: Boolean) {
        val wasHidden = sheetScroll.visibility != View.VISIBLE
        motion.cancelSheet()
        targetCollapsed = collapsed
        if (!Motion.enabled()) { applySheetState(); return }
        if (!collapsed) {
            if (!boundSheet) { scene.bindBackdrop(sheet, 28f); boundSheet = true }
            scene.setExcludedSubtree(sheetScroll)
            sheetScroll.visibility = View.VISIBLE
            sheetScroll.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        } else sheetScroll.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        sheetAnimating = true
        scene.setAmbientPaused(this, true)
        val from = if (!collapsed && wasHidden) dp(40).toFloat() else sheet.translationY
        val to = if (collapsed) (sheetScroll.height + dp(16)).toFloat() else 0f
        motion.sheet(from, to, if (!collapsed && wasHidden) 0f else sheet.alpha, !collapsed, if (collapsed) { if (fromScroll) 160L else 180L } else Motion.SHEET,
            { y -> sheet.translationY = y; scene.refreshBackdropPosition(sheet) },
            { alpha -> sheet.alpha = alpha },
            { applySheetState(); updatePadding() })
    }
    private fun circleRipple(fill: GradientDrawable?, rippleColor: Int): RippleDrawable {
        val mask = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) }
        return RippleDrawable(ColorStateList.valueOf(rippleColor), fill, mask)
    }
    private fun updatePanelHeight() {
        if (frame.height <= 0) return
        val usable = frame.height - bottomInset - dp(8)
        val fixed = dp(28 + 24 + 8 + 70 + if (state.digits.isEmpty()) 0 else 53)
        val columnWidth = (frame.width - dp(16) - sheet.paddingLeft - sheet.paddingRight - 2 * dp(10)) / 3
        val diameter = minOf(columnWidth, ((usable - fixed) / 4).coerceIn(dp(48), dp(64))).coerceAtLeast(1)
        keyViews.forEach { key ->
            if (key.layoutParams.height != diameter) {
                key.layoutParams = key.layoutParams.apply { width = diameter; height = diameter }
            }
        }
    }
    private fun updatePadding() {
        val height = if (state.collapsed) dp(64) else sheetScroll.height
        val padding = bottomInset + height + dp(24)
        listOf(content, searchContent).forEach { if (it.paddingBottom != padding) it.setPadding(it.paddingLeft, it.paddingTop, it.paddingRight, padding) }
        val emptyView = searchContent.findViewWithTag<View>("no_matches")
        emptyView?.minimumHeight = (frame.height - padding - searchContent.paddingTop).coerceAtLeast(0)
    }
    private fun updateSearchRows() {
        val found = matcher.search(state.digits, Int.MAX_VALUE)
        val ids = found.map { it.contact.id }.toSet()
        currentMatchIds = ids
        searchRows.keys.toList().filter { it !in ids }.forEach { id ->
            searchContent.removeView(searchRows.remove(id))
        }
        val emptyView = searchContent.findViewWithTag<View>("no_matches")
        if (found.isEmpty()) {
            if (emptyView == null) searchContent.addView(label(15f).apply {
                tag = "no_matches"; setText(R.string.no_matches); gravity = Gravity.CENTER
                setTextColor(context.getColor(R.color.secondary))
                if (Motion.enabled()) { alpha = 0f; animate().alpha(1f).setDuration(120).start() }
            }, LinearLayout.LayoutParams(-1, -2))
        } else if (emptyView != null) searchContent.removeView(emptyView)
        found.forEachIndexed { index, match ->
            val row = searchRows.getOrPut(match.contact.id) {
                LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(56)
                    setPadding(dp(14), dp(8), dp(14), dp(8)); background = LiquidGlass.ripple(context, GlassRole.CARD, 18f)
                    val details = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                    details.addView(label(15f).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
                    val meta = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                    meta.addView(label(12f).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setTextColor(context.getColor(R.color.secondary)) }, LinearLayout.LayoutParams(0, -2, 1f))
                    meta.addView(label(10f).apply { setTextColor(context.getColor(R.color.secondary)); setPadding(dp(7), dp(2), dp(7), dp(2)); background = LiquidGlass.background(context, GlassRole.HEADER, 10f) }, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(6) })
                    details.addView(meta); addView(details, LinearLayout.LayoutParams(0, -2, 1f))
                    addView(ImageView(context).apply { setImageResource(R.drawable.ic_call); setColorFilter(context.getColor(R.color.accent)) }, LinearLayout.LayoutParams(dp(20), dp(20)).apply { leftMargin = dp(12) })
                }
            }
            if (row.parent == null) searchContent.addView(row, index, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })
            else if (searchContent.indexOfChild(row) != index) { searchContent.removeView(row); searchContent.addView(row, index) }
            val details = row.getChildAt(0) as LinearLayout
            val title = SpannableString(match.contact.name)
            match.nameRanges.forEach { range -> if (range.first >= 0 && range.last < title.length) title.setSpan(ForegroundColorSpan(context.getColor(R.color.accent)), range.first, range.last + 1, 0) }
            (details.getChildAt(0) as TextView).text = title
            val meta = details.getChildAt(1) as LinearLayout
            val number = SpannableString(match.contact.number)
            match.numberRange?.let { range -> if (range.first >= 0 && range.last < number.length) number.setSpan(ForegroundColorSpan(context.getColor(R.color.accent)), range.first, range.last + 1, 0) }
            (meta.getChildAt(0) as TextView).text = number
            (meta.getChildAt(1) as TextView).setText(match.contact.category.label)
            row.isEnabled = state.digits.isNotEmpty()
            row.isClickable = state.digits.isNotEmpty()
            row.isFocusable = state.digits.isNotEmpty()
            row.setOnClickListener {
                if (state.digits.isEmpty() || !searchScroll.isEnabled || match.contact.id !in currentMatchIds) return@setOnClickListener
                actions.dial(match.dialNumber, match.contact.name, true)
            }
        }
    }
    private fun render(animateLayers: Boolean? = false) {
        val dialing = state.digits.isNotEmpty()
        val old = if (dialing) scroll else searchScroll
        val active = if (dialing) searchScroll else scroll
        if (animateLayers != null) {
        motion.cancelLayers()
        old.isClickable = false; old.isEnabled = false
        old.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        if (!dialing) {
            currentMatchIds = emptySet()
            searchRows.values.forEach { row ->
                row.isEnabled = false
                row.isClickable = false
                row.isFocusable = false
                if (row.hasFocus()) row.clearFocus()
            }
        }
        active.isEnabled = true; active.isClickable = true
        active.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        active.visibility = View.VISIBLE
        if (animateLayers == true && Motion.enabled()) {
            old.visibility = View.VISIBLE; old.alpha = 1f; active.alpha = 0f
            motion.layers(old, active) { old.visibility = View.GONE; old.alpha = 1f; active.alpha = 1f; if (!dialing) applyPendingAnchor() }
        } else { old.visibility = View.GONE; old.alpha = 1f; active.alpha = 1f; if (!dialing) applyPendingAnchor() }
        }
        display.visibility = if (dialing) View.VISIBLE else View.GONE
        display.text = state.digits
        delete.visibility = View.VISIBLE
        delete.isEnabled = dialing
        delete.isClickable = dialing
        delete.alpha = if (dialing) 1f else .35f
        delete.setColorFilter(context.getColor(R.color.primary))
        val dark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val fill = if (dialing) {
            val colors = if (dark) intArrayOf(0xff00cee3.toInt(), 0xff0097ac.toInt()) else intArrayOf(0xff007f8d.toInt(), 0xff005b66.toInt())
            GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
                shape = GradientDrawable.OVAL
                setStroke(dp(1), 0x55ffffff)
            }
        } else GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (dark) 0xff263038.toInt() else 0xffdce3e5.toInt())
        }
        call.background = if (dialing) circleRipple(fill, 0x44ffffff) else fill
        call.setImageResource(R.drawable.ic_call)
        val iconPadding = dp(18)
        call.setPadding(iconPadding, iconPadding, iconPadding, iconPadding)
        call.setColorFilter(if (dialing) context.getColor(R.color.on_accent) else if (dark) 0xff7b8a91.toInt() else 0xff7b898e.toInt())
        call.isEnabled = dialing
        call.isClickable = dialing
        call.elevation = if (dialing) dp(6).toFloat() else 0f
        call.contentDescription = context.getString(R.string.call)
        call.tooltipText = call.contentDescription
        if (dialing) updateSearchRows()
        sheet.removeCallbacks(sheetLayoutTask); sheet.post(sheetLayoutTask)
        invalidate()
    }
}
