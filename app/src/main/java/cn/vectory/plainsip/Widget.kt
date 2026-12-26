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
import android.widget.*
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import androidx.core.content.edit
import java.io.File

const val QUICK_CALL = "cn.vectory.plainsip.QUICK_CALL"
private const val WIDGET_ID = AppWidgetManager.EXTRA_APPWIDGET_ID

private val widgetIcons = listOf(
    R.drawable.ic_call to R.string.call,
    R.drawable.ic_person to R.string.icon_person,
    R.drawable.ic_home to R.string.icon_home,
    R.drawable.ic_office to R.string.icon_office,
    R.drawable.ic_team to R.string.icon_team
)
private fun Context.iconFile(id: Int) = File(noBackupFilesDir,"widget-$id.png")
private fun Context.widgetPrefs() = getSharedPreferences("widgets",Context.MODE_PRIVATE)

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
            val icon = context.widgetPrefs().getInt(id.toString(),0)
            val file = context.iconFile(id)
            val image = if (contact != null && icon == -1 && file.isFile) BitmapFactory.decodeFile(file.path) else null
            if (image != null) view.setImageViewBitmap(R.id.shortcut_icon,image)
            else view.setImageViewResource(R.id.shortcut_icon,
                if (contact == null) R.drawable.ic_plus else widgetIcons.getOrNull(icon)?.first ?: R.drawable.ic_call)
            view.setOnClickPendingIntent(R.id.pickup,click)
            manager.updateAppWidget(id,view)
        }
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        ids.forEach {
            Store(context).bind(it,null)
            context.widgetPrefs().edit { remove(it.toString()) }
            context.iconFile(it).delete()
        }
    }
}

class WidgetSetup : Activity() {
    private val id by lazy { intent.getIntExtra(WIDGET_ID,-1) }
    private var selected: String? = null
    private var picking = false

    override fun onSaveInstanceState(out: Bundle) {
        out.putString("contact",selected)
        out.putBoolean("picking",picking)
        super.onSaveInstanceState(out)
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setResult(RESULT_CANCELED)
        if (id !in PickupWidget.ids(this)) { finish(); return }
        selected = state?.getString("contact")
        picking = state?.getBoolean("picking") == true
        if (picking) return
        if (selected != null) { chooseIcon(); return }
        val store = Store(this)
        val rows = store.contacts().sortedForDisplay()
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
            selected = rows[index].id
            chooseIcon()
        }
        GlassDialogs.show(dialog.create(), DialogMotion.STANDARD)
    }

    private fun chooseIcon() {
        val icons = LinearLayout(this).apply {
            gravity = android.view.Gravity.CENTER
            val padding = (24 * resources.displayMetrics.density).toInt()
            setPadding(0,padding,0,padding)
        }
        val scroll = HorizontalScrollView(this).apply {
            isFillViewport = true
            isHorizontalScrollBarEnabled = false
            addView(icons)
        }
        val dialog = AlertDialog.Builder(this).setTitle(R.string.choose_icon)
            .setView(scroll).setNegativeButton(android.R.string.cancel) { _,_ -> finish() }
            .setOnCancelListener { finish() }
            .setPositiveButton(R.string.icon_image) { _,_ ->
                picking = true
                val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)
                runCatching { startActivityForResult(pick,1) }.onFailure { imageError() }
            }.create()
        GlassDialogs.show(dialog, DialogMotion.STANDARD)
        widgetIcons.forEachIndexed { index,(image,label) ->
            val button = ImageButton(this).apply {
                background = LiquidGlass.ripple(this@WidgetSetup, GlassRole.KEY, 16f)
                setImageResource(image)
                setColorFilter(getColor(R.color.accent))
                contentDescription = getString(label)
                tooltipText = contentDescription
                setOnClickListener { dialog.dismiss(); complete(index) }
            }
            Motion.attachPressScale(button, 0.985f)
            icons.addView(button,LinearLayout.LayoutParams((52*resources.displayMetrics.density).toInt(),(52*resources.displayMetrics.density).toInt()))
        }
    }

    private fun imageError() {
        picking = false
        Toast.makeText(this,R.string.icon_bad,Toast.LENGTH_SHORT).show()
        chooseIcon()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        picking = false
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) { chooseIcon(); return }
        if (uri.scheme != "content") { imageError(); return }
        kotlin.concurrent.thread {
            val temp = runCatching {
                val image = ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver,uri)) { decoder,info,_ ->
                    val size = info.size
                    val scale = minOf(1.0,128.0 / minOf(size.width,size.height))
                    val width = maxOf(1,(size.width*scale).toInt())
                    val height = maxOf(1,(size.height*scale).toInt())
                    val side = minOf(width,height)
                    decoder.setTargetSize(width,height)
                    val left = (width-side)/2
                    val top = (height-side)/2
                    decoder.setCrop(android.graphics.Rect(left,top,left+side,top+side))
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
                val file = File.createTempFile("icon-", ".png",cacheDir)
                check(file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) })
                file
            }.getOrNull()
            runOnUiThread {
                if (isDestroyed || isFinishing) { temp?.delete(); return@runOnUiThread }
                if (temp == null) imageError() else complete(-1,temp)
            }
        }
    }

    private fun complete(index: Int, temp: File? = null) {
        if (id !in PickupWidget.ids(this)) { temp?.delete(); finish(); return }
        val contactId = selected
        if (contactId == null || Store(this).contacts().none { it.id == contactId }) {
            temp?.delete(); finish(); return
        }
        val file = iconFile(id)
        if (temp == null) file.delete()
        else if (!temp.renameTo(file)) { temp.delete(); imageError(); return }
        widgetPrefs().edit { putInt(id.toString(),index) }
        Store(this).bind(id,contactId)
        PickupWidget.refresh(this)
        setResult(RESULT_OK,Intent().putExtra(WIDGET_ID,id))
        finish()
    }
}

const val OPEN_CONTACTS = "cn.vectory.plainsip.CONTACTS"
