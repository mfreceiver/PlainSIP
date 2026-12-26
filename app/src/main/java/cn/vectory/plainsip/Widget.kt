package cn.vectory.plainsip

import android.app.Activity
import android.app.AlertDialog
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.RemoteViews

const val QUICK_CALL = "cn.vectory.plainsip.QUICK_CALL"
private const val WIDGET_ID = AppWidgetManager.EXTRA_APPWIDGET_ID

class PickupWidget : AppWidgetProvider() {
    companion object {
        fun ids(context: Context) = AppWidgetManager.getInstance(context)
            .getAppWidgetIds(ComponentName(context,PickupWidget::class.java))

        fun refresh(context: Context) {
            PickupWidget().onUpdate(context,AppWidgetManager.getInstance(context),ids(context))
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val store = Store(context)
        for (id in ids) {
            val contact = store.selected(id)
            val intent = if (contact == null) Intent(context,WidgetSetup::class.java)
                else Intent(context,MainActivity::class.java).setAction(QUICK_CALL)
            intent.putExtra(WIDGET_ID,id)
            val click = PendingIntent.getActivity(context,id,intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val view = RemoteViews(context.packageName,R.layout.pickup)
            view.setTextViewText(R.id.contact_name,contact?.name ?: context.getString(R.string.choose))
            view.setOnClickPendingIntent(R.id.pickup,click)
            manager.updateAppWidget(id,view)
        }
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        ids.forEach { Store(context).bind(it,null) }
    }
}

class WidgetSetup : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setResult(RESULT_CANCELED)
        val id = intent.getIntExtra(WIDGET_ID,-1)
        if (id !in PickupWidget.ids(this)) { finish(); return }
        val store = Store(this)
        val rows = store.contacts().sortedBy { it.name }
        val settings = store.read()
        val dialog = AlertDialog.Builder(this).setTitle(R.string.choose)
            .setOnCancelListener { finish() }
            .setNegativeButton(android.R.string.cancel) { _,_ -> finish() }
        if (rows.isEmpty()) dialog.setMessage(R.string.add_first)
            .setPositiveButton(R.string.contacts) { _,_ ->
                startActivity(Intent(this,MainActivity::class.java).setAction(OPEN_CONTACTS))
                finish()
            }
        else dialog.setItems(rows.map { "${it.name} · ${it.dial(settings)}" }.toTypedArray()) { _,index ->
            store.bind(id,rows[index].id)
            PickupWidget.refresh(this)
            setResult(RESULT_OK,Intent().putExtra(WIDGET_ID,id))
            finish()
        }
        dialog.show()
    }
}

const val OPEN_CONTACTS = "cn.vectory.plainsip.CONTACTS"
