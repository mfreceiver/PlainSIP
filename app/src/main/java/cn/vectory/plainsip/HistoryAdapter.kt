package cn.vectory.plainsip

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
    private fun dp(v: Int) = (v * context.resources.displayMetrics.density + .5f).toInt()
    private fun text(size: Float) = TextView(context).apply { textSize = size; setTextColor(context.getColor(R.color.primary)) }
    fun submit(items: List<Entry>, invalidateRecordings: Boolean = false) {
        if (invalidateRecordings) recording.clear()
        val oldEntries = entries.associateBy { it.id }
        entries = items
        val ids = items.map { it.id }.toSet()
        rows.keys.toList().filter { it !in ids }.forEach { id -> container.removeView(rows.remove(id)); recording.remove(id) }
        items.forEachIndexed { index, entry ->
            val row = rows.getOrPut(entry.id) { LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(12))
                background = LiquidGlass.ripple(context, GlassRole.CARD, 22f)
            } }
            if (row.parent == null) container.addView(row, index, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
            else if (container.indexOfChild(row) != index) { container.removeView(row); container.addView(row, index) }
            if (oldEntries[entry.id] != entry || row.childCount == 0 || invalidateRecordings) bind(row, entry)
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
            text = "${entry.title.ifBlank { entry.number }}${if (entry.favorite) "  ★" else ""}"
            maxLines = 2
        }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(heading)
        val info = text(13f).apply {
            val date = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(entry.time))
            val duration = entry.statusText(context)
            val hasRecording = recording.getOrPut(entry.id) { history.file(entry).length() > 44 }
            text = listOf(entry.number, duration, date, if (hasRecording) "●" else "").filter { it.isNotBlank() }.joinToString(" · ")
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
