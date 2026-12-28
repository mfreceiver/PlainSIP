package cn.vectory.plainsip

import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave
import androidx.core.graphics.withTranslation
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
    private val pauseOwners = mutableSetOf<Any>()
    private val legacyPauseOwner = Any()
    private var accumulatedMs = 0.0
    private var lastTick = 0L
    private var excludedView: View? = null
    private val fieldPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val scrollListener = android.view.ViewTreeObserver.OnScrollChangedListener { invalidateBackdrop() }
    private val tick = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow || windowVisibility != VISIBLE || !active) return
            val now = SystemClock.uptimeMillis()
            if (pauseOwners.isEmpty() && !LiquidGlass.reduced(context) && Motion.enabled()) {
                if (lastTick != 0L) accumulatedMs += (now - lastTick) * Motion.scale().toDouble()
                phase = ((accumulatedMs % 48000.0) * (2.0 * PI / 48000.0)).toFloat()
                lastTick = now
                invalidateBackdrop()
                postDelayed(this, 55)
            } else {
                lastTick = 0L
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
    fun invalidateBackdrop() = requestBackdropCapture()
    fun requestBackdropCapture() {
        invalidate(); bindings.keys.forEach { it.invalidate() }
        val remaining = 80 - (SystemClock.uptimeMillis() - lastCapture)
        if (remaining > 0 && isAttachedToWindow) {
            removeCallbacks(trailingCapture)
            postDelayed(trailingCapture, remaining)
        }
    }
    fun requestFinalCapture() {
        lastCapture = 0L
        removeCallbacks(trailingCapture)
        invalidate(); bindings.keys.forEach { it.invalidate() }
    }
    fun refreshBackdropPosition(view: View) { bindings[view]?.invalidateSelf() }
    fun setExcludedSubtree(view: View?) { excludedView = view; requestFinalCapture() }
    fun setAmbientPaused(paused: Boolean) = setAmbientPaused(legacyPauseOwner, paused)
    fun setAmbientPaused(owner: Any, paused: Boolean) {
        val wasPaused = pauseOwners.isNotEmpty()
        if (paused) pauseOwners.add(owner) else pauseOwners.remove(owner)
        val nowPaused = pauseOwners.isNotEmpty()
        if (wasPaused == nowPaused) return
        lastTick = 0L
        removeCallbacks(tick)
        if (active && isAttachedToWindow && windowVisibility == VISIBLE) post(tick)
    }
    fun clearAmbientPauses() {
        if (pauseOwners.isEmpty()) return
        pauseOwners.clear()
        lastTick = 0L
        removeCallbacks(tick)
        if (active && isAttachedToWindow && windowVisibility == VISIBLE) post(tick)
    }
    fun setAmbientActive(active: Boolean) {
        this.active = active
        lastTick = 0L
        removeCallbacks(tick)
        if (active && isAttachedToWindow && windowVisibility == VISIBLE) post(tick)
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); viewTreeObserver.addOnScrollChangedListener(scrollListener); if (active) post(tick) }
    override fun onDetachedFromWindow() { removeCallbacks(tick); lastTick = 0L; removeCallbacks(trailingCapture); viewTreeObserver.removeOnScrollChangedListener(scrollListener); snapshot?.recycle(); snapshot = null; super.onDetachedFromWindow() }
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        removeCallbacks(tick)
        lastTick = 0L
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
            fieldPaint.shader = RadialGradient(x,y,span*radius,start,c and 0x00ffffff,Shader.TileMode.CLAMP)
            canvas.drawCircle(x,y,span*radius,fieldPaint)
        }
        glow(R.color.ambient_mint,if (dark) .34f else .32f,.54f,w*(.17f+.24f*sin(t)),h*(.23f+.18f*cos(t)))
        glow(R.color.ambient_blue,if (dark) .32f else .26f,.52f,w*(.82f+.22f*cos(t)),h*(.66f+.22f*sin(t)))
        glow(R.color.ambient_iris,if (dark) .23f else .17f,.38f,w*(.42f-.36f*sin(t)),h*(.89f+.12f*cos(2*t)))
    }
    override fun dispatchDraw(canvas: Canvas) {
        if (!drawingBackdrop && bindings.isNotEmpty() && !LiquidGlass.reduced(context) && width > 0 && height > 0 && SystemClock.uptimeMillis() - lastCapture >= 80) {
            lastCapture = SystemClock.uptimeMillis()
            val w = max(1, (width + 3) / 4); val h = max(1, (height + 3) / 4)
            try {
                if (snapshot?.width != w || snapshot?.height != h) { snapshot?.recycle(); snapshot = createBitmap(w, h) }
                val capture = Canvas(snapshot!!)
                capture.scale(w.toFloat()/width,h.toFloat()/height)
                drawingBackdrop = true
                drawField(capture)
                // Skip excluded and bound content subtrees during capture without mutating view visibility
                // or clipping away overlapping history/ambient content behind them.
                val excluded = mutableSetOf<View>()
                excludedView?.let { if (isInsideContent(it)) excluded += it }
                bindings.keys.forEach { if (it !== excludedView && isInsideContent(it)) excluded += it }
                if (excluded.isEmpty()) content.draw(capture)
                else {
                    val ancestors = mutableSetOf<View>()
                    excluded.forEach { target ->
                        var p = target.parent
                        while (p is View) {
                            ancestors += p
                            if (p === content) break
                            p = p.parent
                        }
                    }
                    drawWithoutExcluded(capture, content, excluded, ancestors)
                }
            } catch (_: RuntimeException) {
                snapshot = null
            } finally {
                drawingBackdrop = false
            }
        }
        super.dispatchDraw(canvas)
    }
    private fun isInsideContent(view: View): Boolean {
        var parent: Any? = view
        while (parent != null) {
            if (parent === content) return true
            parent = (parent as? View)?.parent
        }
        return false
    }
    private fun drawWithoutExcluded(canvas: Canvas, view: View, excluded: Set<View>, ancestors: Set<View>) {
        if (view in excluded || view.visibility != View.VISIBLE || view.alpha <= 0f) return
        if (view !in ancestors || view !is android.view.ViewGroup) {
            view.draw(canvas)
            return
        }
        view.background?.let { bg ->
            canvas.withSave {
                if (view.scrollX != 0 || view.scrollY != 0) canvas.translate(view.scrollX.toFloat(), view.scrollY.toFloat())
                bg.draw(canvas)
            }
        }
        val paddingSave = if (view.clipToPadding &&
            (view.paddingLeft != 0 || view.paddingTop != 0 || view.paddingRight != 0 || view.paddingBottom != 0)) {
            canvas.save().also {
                canvas.clipRect(
                    view.scrollX + view.paddingLeft,
                    view.scrollY + view.paddingTop,
                    view.scrollX + view.width - view.paddingRight,
                    view.scrollY + view.height - view.paddingBottom
                )
            }
        } else -1
        for (i in 0 until view.childCount) {
            val child = view.getChildAt(i)
            val childAlpha = child.alpha
            if (child.visibility != View.VISIBLE || child in excluded || childAlpha <= 0f) continue
            canvas.withTranslation(child.left.toFloat(), child.top.toFloat()) {
                if (!child.matrix.isIdentity) canvas.concat(child.matrix)
                if (view.clipChildren) canvas.clipRect(0, 0, child.width, child.height)
                val layer = if (childAlpha < 1f) {
                    canvas.saveLayerAlpha(0f, 0f, child.width.toFloat(), child.height.toFloat(), (childAlpha * 255).toInt())
                } else -1
                if (child.scrollX != 0 || child.scrollY != 0) canvas.translate(-child.scrollX.toFloat(), -child.scrollY.toFloat())
                drawWithoutExcluded(canvas, child, excluded, ancestors)
                if (layer != -1) canvas.restoreToCount(layer)
            }
        }
        if (paddingSave != -1) canvas.restoreToCount(paddingSave)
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
        private val blur = RenderEffect.createBlurEffect(4f, 4f, Shader.TileMode.CLAMP)
        private val path = Path()
        private val rect = RectF()
        private val location = IntArray(2)
        private val scene = IntArray(2)
        override fun draw(canvas: Canvas) {
            val bitmap = snapshot
            if (!drawingBackdrop && !LiquidGlass.reduced(context) && canvas.isHardwareAccelerated && bitmap != null && !bitmap.isRecycled && bounds.width() > 0 && bounds.height() > 0) {
                view.getLocationOnScreen(location); getLocationOnScreen(scene)
                val x = (location[0]-scene[0]) / 4f; val y = (location[1]-scene[1]) / 4f
                val w = max(1, (bounds.width()+3)/4); val h = max(1, (bounds.height()+3)/4)
                node.setPosition(0,0,w,h)
                node.setRenderEffect(blur)
                val recording = node.beginRecording(w,h)
                recording.drawBitmap(bitmap, -x, -y, paint)
                node.endRecording()
                canvas.withSave {
                    rect.set(bounds); path.reset(); path.addRoundRect(rect, radius, radius, Path.Direction.CW)
                    canvas.clipPath(path); canvas.translate(bounds.left.toFloat(),bounds.top.toFloat()); canvas.scale(bounds.width().toFloat()/w,bounds.height().toFloat()/h)
                    canvas.drawRenderNode(node)
                }
            }
            original?.bounds = bounds
            original?.draw(canvas)
        }
        override fun setAlpha(alpha: Int) { original?.alpha = alpha }
        override fun setColorFilter(colorFilter: ColorFilter?) { original?.colorFilter = colorFilter }
        @Deprecated("Deprecated in Android") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
}
