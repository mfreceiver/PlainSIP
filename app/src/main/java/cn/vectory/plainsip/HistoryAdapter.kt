package cn.vectory.plainsip

import androidx.core.view.isEmpty
import android.content.Context
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.DateFormat
import java.util.Date

internal class HistoryAdapter(private val context: Context, private val scroll: ScrollView,
    private val container: LinearLayout, private val history: History, private val open: (Entry) -> Unit) {
    private val rows = mutableMapOf<String, LinearLayout>()
    private val recording = mutableMapOf<String, Boolean>()
    private var entries = emptyList<Entry>()
    private var hasLoaded = false
    private fun dp(v: Int) = (v * context.resources.displayMetrics.density + .5f).toInt()
    private fun text(size: Float) = TextView(context).apply { textSize = size; setTextColor(context.getColor(R.color.primary)) }
    fun submit(items: List<Entry>, invalidateRecordings: Boolean = false) = submit(items, invalidateRecordings, false)
    fun submit(items: List<Entry>, invalidateRecordings: Boolean, suppressFirstAnimation: Boolean) {
        if (invalidateRecordings) recording.clear()
        val oldEntries = entries.associateBy { it.id }
        val firstLoad = !hasLoaded && items.isNotEmpty() && !suppressFirstAnimation
        val prepended = hasLoaded && items.size == entries.size + 1 && entries.map { it.id } == items.drop(1).map { it.id }
        if (items.isNotEmpty()) hasLoaded = true
        entries = items
        val ids = items.map { it.id }.toSet()
        rows.keys.toList().filter { it !in ids }.forEach { id ->
            rows.remove(id)?.let { row -> row.animate().cancel(); row.translationY = 0f; row.alpha = 1f; container.removeView(row) }
            recording.remove(id)
        }
        items.forEachIndexed { index, entry ->
            val row = rows.getOrPut(entry.id) { LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(12))
                background = LiquidGlass.ripple(context, GlassRole.CARD, 22f)
                Motion.attachPressScale(this, .985f)
            } }
            if (row.parent == null) container.addView(row, index, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
            else if (container.indexOfChild(row) != index) { container.removeView(row); container.addView(row, index) }
            if (oldEntries[entry.id] != entry || row.isEmpty() || invalidateRecordings) bind(row, entry)
            if (Motion.enabled() && ((firstLoad && index < 5) || (prepended && index == 0))) {
                row.animate().cancel()
                row.alpha = 0f
                row.translationY = if (firstLoad) dp(6).toFloat() else 0f
                row.animate().alpha(1f).translationY(0f).setStartDelay(if (firstLoad) index * 24L else 0L)
                    .setDuration(160L).setInterpolator(Motion.easeOut).withEndAction { row.alpha = 1f; row.translationY = 0f }.start()
            }
        }
    }
    private fun bind(row: LinearLayout, entry: Entry) {
        row.removeAllViews()
        val color = when (entry.result) {
            "missed", "unanswered" -> R.color.danger
            "declined", "cancelled" -> R.color.warning
            "connected" -> R.color.accent
            "interrupted" -> R.color.interrupted
            else -> R.color.secondary
        }
        val heading = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        heading.addView(ImageView(context).apply {
            setImageResource(entry.historyIcon())
            setColorFilter(context.getColor(color))
            contentDescription = context.getString(entry.directionLabel())
        }, LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginEnd = dp(8) })
        heading.addView(text(16f).apply {
            setTextColor(context.getColor(color))
            val title = entry.title.ifBlank { entry.number }
            text = if (entry.favorite) context.getString(R.string.favorite_call_title, title) else title
            maxLines = 2
        }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(heading)
        val info = text(13f).apply {
            val date = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(entry.time))
            val duration = entry.statusText(context)
            val hasRecording = recording.getOrPut(entry.id) { history.file(entry).length() > 44 }
            text = listOf(duration, date, if (hasRecording) "●" else "").filter { it.isNotBlank() }.joinToString(" · ")
            if (hasRecording) contentDescription = "$text · ${context.getString(R.string.recording_present)}"
        }
        row.addView(info)
        row.addView(text(13f).apply { text = entry.note; maxLines = 2; visibility = if (entry.note.isBlank()) View.GONE else View.VISIBLE })
        row.setOnClickListener { open(entry) }
    }
    fun updateEntry(updated: Entry) {
        val i = entries.indexOfFirst { it.id == updated.id }
        if (i < 0) return
        entries = entries.toMutableList().also { it[i] = updated }
        rows[updated.id]?.let { bind(it, updated) }
    }
    fun dispose() {
        rows.values.forEach { it.animate().cancel(); it.alpha = 1f; it.translationY = 0f }
    }
    fun anchor(): Pair<String?, Int> {
        val y = scroll.scrollY
        val row = entries.firstOrNull { entry -> rows[entry.id]?.let { it.bottom + container.top > y } == true }
        return row?.let { it.id to (rows.getValue(it.id).top + container.top - y) } ?: (null to 0)
    }
    fun restore(id: String?, offset: Int) {
        val row = rows[id] ?: return
        scroll.post { scroll.scrollTo(0, (container.top + row.top - offset).coerceAtLeast(0)) }
    }
}
