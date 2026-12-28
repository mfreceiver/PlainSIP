package cn.vectory.plainsip

import androidx.core.content.edit
import androidx.core.graphics.withClip
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import kotlin.math.roundToInt

internal enum class GlassRole { CARD, HEADER, FLOATING, MODAL, BLURRED_MODAL, MESSAGE, KEY, CALL_CONTROL }

internal object LiquidGlass {
    fun background(context: Context, role: GlassRole, radiusDp: Float, accent: Int = Color.TRANSPARENT): Drawable =
        GlassDrawable(context, role, radiusDp, accent)

    fun ripple(context: Context, role: GlassRole, radiusDp: Float, accent: Int = Color.TRANSPARENT): Drawable {
        val dark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val mask = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = radiusDp * context.resources.displayMetrics.density }
        return RippleDrawable(ColorStateList.valueOf(if (dark || role == GlassRole.CALL_CONTROL) 0x44ffffff else 0x33006874),
            background(context, role, radiusDp, accent), mask)
    }

    fun colorBlend(from: Int, to: Int, fraction: Float): Int {
        val f = fraction.coerceIn(0f, 1f)
        fun channel(a: Int, b: Int) = (a + (b - a) * f).roundToInt().coerceIn(0, 255)
        return Color.argb(channel(Color.alpha(from), Color.alpha(to)), channel(Color.red(from), Color.red(to)),
            channel(Color.green(from), Color.green(to)), channel(Color.blue(from), Color.blue(to)))
    }
    fun styleDialog(dialog: AlertDialog) = GlassDialogs.style(dialog)
    fun reduced(context: Context) = context.getSharedPreferences("phone", Context.MODE_PRIVATE).getBoolean("reducedGlass", false)
    fun setReduced(context: Context, value: Boolean) { context.getSharedPreferences("phone", Context.MODE_PRIVATE).edit { putBoolean("reducedGlass", value) } }
}

private class GlassDrawable(context: Context, private val role: GlassRole, radiusDp: Float, private val accent: Int) : Drawable() {
    private val density = context.resources.displayMetrics.density
    private val radius = radiusDp * density
    private val dark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    private val solid = LiquidGlass.reduced(context)
    private val base = if (role == GlassRole.CALL_CONTROL) Color.rgb(6, 36, 43) else context.getColor(R.color.glass_base)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()
    private var drawableAlpha = 255
    private var filter: ColorFilter? = null
    private val params = when (role) {
        GlassRole.CARD -> floatArrayOf(.67f, .055f, .17f)
        GlassRole.HEADER -> floatArrayOf(.70f, .035f, .24f)
        GlassRole.FLOATING -> floatArrayOf(.73f, .085f, .34f)
        GlassRole.MODAL -> floatArrayOf(.97f, .10f, .42f)
        GlassRole.BLURRED_MODAL -> floatArrayOf(.68f, .11f, .52f)
        GlassRole.MESSAGE -> floatArrayOf(.91f, .07f, .30f)
        GlassRole.KEY -> floatArrayOf(if (dark) .60f else .52f, .055f, .20f)
        GlassRole.CALL_CONTROL -> floatArrayOf(.22f, .085f, .34f)
    }
    private fun alpha(color: Int, amount: Float) = (color and 0x00ffffff) or ((amount.coerceIn(0f,1f) * drawableAlpha).roundToInt() shl 24)
    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty) return
        val r = rect.apply { set(bounds) }
        path.reset(); path.addRoundRect(r, radius, radius, Path.Direction.CW)
        canvas.withClip(path) {
            paint.colorFilter = filter; paint.shader = null
            paint.color = alpha(base, if (solid) .98f else params[0]); canvas.drawRect(r, paint)
            if (Color.alpha(accent) != 0) { paint.color = alpha(accent, Color.alpha(accent) / 255f); canvas.drawRect(r, paint) }
            if (!solid && role in arrayOf(GlassRole.MODAL, GlassRole.BLURRED_MODAL, GlassRole.MESSAGE)) {
                paint.color = Color.WHITE
                paint.shader = LinearGradient(r.left,r.bottom,r.right,r.top, intArrayOf(alpha(0xff29ceb8.toInt(),.13f),Color.TRANSPARENT,alpha(0xff739aff.toInt(),.12f)), null, Shader.TileMode.CLAMP)
                canvas.drawRect(r,paint)
            }
            if (!solid) {
                paint.color = Color.WHITE
                paint.shader = LinearGradient(r.left,r.top,r.right,r.bottom,alpha(Color.WHITE,params[1] * if (dark) 1f else 3f),Color.TRANSPARENT,Shader.TileMode.CLAMP)
                canvas.drawRect(r,paint)
            }
            paint.color = Color.WHITE
            val edge = if (dark || role == GlassRole.BLURRED_MODAL || role == GlassRole.CALL_CONTROL) Color.WHITE else 0xff345466.toInt()
            paint.shader = LinearGradient(r.left,r.top,r.right,r.bottom,intArrayOf(alpha(edge,params[2]),alpha(edge,params[2]*.28f),alpha(edge,params[2]*.64f)),null,Shader.TileMode.CLAMP)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.5f*density; canvas.drawPath(path,paint)
            paint.style = Paint.Style.FILL; paint.shader = null
        }
    }
    override fun setAlpha(alpha: Int) { drawableAlpha = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { filter = colorFilter; invalidateSelf() }
    @Deprecated("Deprecated in Android") override fun getOpacity() = PixelFormat.TRANSLUCENT
}
