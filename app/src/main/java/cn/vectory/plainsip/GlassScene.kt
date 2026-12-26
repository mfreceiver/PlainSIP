package cn.vectory.plainsip

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.View
import android.widget.FrameLayout
import kotlin.math.*

internal class GlassScene(context: Context) : FrameLayout(context) {
    val content = FrameLayout(context)
    val overlays = FrameLayout(context)
    private val bindings = mutableMapOf<View, Backdrop>()
    private var snapshot: Bitmap? = null
    private var drawingBackdrop = false
    private var lastCapture = 0L
    private val trailingCapture = Runnable { invalidate(); bindings.keys.forEach { it.invalidate() } }
    private var active = true
    private var phase = 0f
    private val scrollListener = android.view.ViewTreeObserver.OnScrollChangedListener { invalidateBackdrop() }
    private val tick = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow || windowVisibility != VISIBLE || !active) return
            if (!LiquidGlass.reduced(context) && ValueAnimator.areAnimatorsEnabled()) {
                phase = ((SystemClock.uptimeMillis() % 48000L) * (2.0 * PI / 48000)).toFloat()
                invalidateBackdrop()
                postDelayed(this, 55)
            } else {
                // Periodically recheck system animation and accessibility settings.
                postDelayed(this, 1000)
            }
        }
    }
    init {
        setWillNotDraw(false)
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(overlays, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }
    fun bindBackdrop(view: View, radiusDp: Float) {
        unbindBackdrop(view)
        val drawable = Backdrop(view, view.background, radiusDp)
        bindings[view] = drawable
        view.background = drawable
        drawable.original?.callback = drawable
        invalidateBackdrop()
    }
    fun unbindBackdrop(view: View) {
        val old = bindings.remove(view) ?: return
        if (view.background === old) { old.original?.callback = null; view.background = old.original }
        invalidateBackdrop()
    }
    fun invalidateBackdrop() {
        invalidate(); bindings.keys.forEach { it.invalidate() }
        val remaining = 80 - (SystemClock.uptimeMillis() - lastCapture)
        if (remaining > 0 && isAttachedToWindow) {
            removeCallbacks(trailingCapture)
            postDelayed(trailingCapture, remaining)
        }
    }
    fun setAmbientActive(active: Boolean) {
        this.active = active
        removeCallbacks(tick)
        if (active && isAttachedToWindow && windowVisibility == VISIBLE) post(tick)
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); viewTreeObserver.addOnScrollChangedListener(scrollListener); if (active) post(tick) }
    override fun onDetachedFromWindow() { removeCallbacks(tick); removeCallbacks(trailingCapture); viewTreeObserver.removeOnScrollChangedListener(scrollListener); snapshot?.recycle(); snapshot = null; super.onDetachedFromWindow() }
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        removeCallbacks(tick)
        if (visibility == VISIBLE && active && isAttachedToWindow) post(tick)
    }
    override fun onDraw(canvas: Canvas) { super.onDraw(canvas); drawField(canvas) }
    private fun drawField(canvas: Canvas) {
        canvas.drawColor(context.getColor(R.color.screen))
        if (LiquidGlass.reduced(context)) return
        val dark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val w = width.toFloat(); val h = height.toFloat(); val span = max(w,h)
        if (span <= 0) return
        val t = phase
        fun glow(color: Int, alpha: Float, radius: Float, x: Float, y: Float) {
            val c = context.getColor(color)
            val start = (c and 0x00ffffff) or ((alpha*255).toInt() shl 24)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = RadialGradient(x,y,span*radius,start,c and 0x00ffffff,Shader.TileMode.CLAMP) }
            canvas.drawCircle(x,y,span*radius,paint)
        }
        glow(R.color.ambient_mint,if (dark) .34f else .32f,.54f,w*(.17f+.24f*sin(t)),h*(.23f+.18f*cos(t)))
        glow(R.color.ambient_blue,if (dark) .32f else .26f,.52f,w*(.82f+.22f*cos(t)),h*(.66f+.22f*sin(t)))
        glow(R.color.ambient_iris,if (dark) .23f else .17f,.38f,w*(.42f-.36f*sin(t)),h*(.89f+.12f*cos(2*t)))
    }
    override fun dispatchDraw(canvas: Canvas) {
        if (!drawingBackdrop && bindings.isNotEmpty() && !LiquidGlass.reduced(context) && width > 0 && height > 0 && SystemClock.uptimeMillis() - lastCapture >= 80) {
            lastCapture = SystemClock.uptimeMillis()
            val w = max(1, (width + 3) / 4); val h = max(1, (height + 3) / 4)
            val hidden = bindings.keys.filter { it.visibility == View.VISIBLE }.toList()
            try {
                if (snapshot?.width != w || snapshot?.height != h) { snapshot?.recycle(); snapshot = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888) }
                val capture = Canvas(snapshot!!)
                capture.scale(w.toFloat()/width,h.toFloat()/height)
                drawingBackdrop = true
                drawField(capture)
                hidden.forEach { it.visibility = View.INVISIBLE }
                content.draw(capture)
            } catch (_: RuntimeException) {
                snapshot = null
            } finally {
                hidden.forEach { it.visibility = View.VISIBLE }
                drawingBackdrop = false
            }
        }
        super.dispatchDraw(canvas)
    }
    private inner class Backdrop(val view: View, val original: Drawable?, radiusDp: Float) : Drawable(), Drawable.Callback {
        override fun invalidateDrawable(who: Drawable) { invalidateSelf() }
        override fun scheduleDrawable(who: Drawable, what: Runnable, at: Long) { scheduleSelf(what, at) }
        override fun unscheduleDrawable(who: Drawable, what: Runnable) { unscheduleSelf(what) }
        override fun isStateful() = original?.isStateful == true
        override fun onStateChange(state: IntArray) = original?.setState(state) ?: false
        override fun setHotspot(x: Float, y: Float) { original?.setHotspot(x, y) }
        override fun jumpToCurrentState() { original?.jumpToCurrentState() }
        private val radius = radiusDp * resources.displayMetrics.density
        private val node = RenderNode("glass backdrop")
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        override fun draw(canvas: Canvas) {
            val bitmap = snapshot
            if (!drawingBackdrop && !LiquidGlass.reduced(context) && canvas.isHardwareAccelerated && bitmap != null && !bitmap.isRecycled && bounds.width() > 0 && bounds.height() > 0) {
                val location = IntArray(2); val scene = IntArray(2)
                view.getLocationOnScreen(location); getLocationOnScreen(scene)
                val x = (location[0]-scene[0]) / 4f; val y = (location[1]-scene[1]) / 4f
                val w = max(1, (bounds.width()+3)/4); val h = max(1, (bounds.height()+3)/4)
                node.setPosition(0,0,w,h)
                node.setRenderEffect(RenderEffect.createBlurEffect(4f,4f,Shader.TileMode.CLAMP))
                val recording = node.beginRecording(w,h)
                recording.drawBitmap(bitmap, -x, -y, paint)
                node.endRecording()
                val save = canvas.save()
                val path = Path().apply { addRoundRect(RectF(bounds),radius,radius,Path.Direction.CW) }
                canvas.clipPath(path); canvas.translate(bounds.left.toFloat(),bounds.top.toFloat()); canvas.scale(bounds.width().toFloat()/w,bounds.height().toFloat()/h)
                canvas.drawRenderNode(node); canvas.restoreToCount(save)
            }
            original?.bounds = bounds
            original?.draw(canvas)
        }
        override fun setAlpha(alpha: Int) { original?.alpha = alpha }
        override fun setColorFilter(colorFilter: ColorFilter?) { original?.colorFilter = colorFilter }
        @Deprecated("Deprecated in Android") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
}
