package cn.vectory.plainsip

import android.app.AlertDialog
import android.view.View
import android.view.WindowManager
import java.util.function.Consumer

internal object GlassDialogs {
    fun style(dialog: AlertDialog) {
        val window = dialog.window ?: return
        val decor = window.decorView
        val manager = window.windowManager
        var listening = false
        val listener = Consumer<Boolean> { enabled ->
            val blur = enabled && !LiquidGlass.reduced(dialog.context)
            window.setBackgroundDrawable(LiquidGlass.background(dialog.context, if (blur) GlassRole.BLURRED_MODAL else GlassRole.MODAL, 28f))
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            if (blur) window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND) else window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes = window.attributes.apply {
                blurBehindRadius = if (blur) (18 * dialog.context.resources.displayMetrics.density + .5f).toInt() else 0
                dimAmount = if (blur) .28f else .40f
            }
        }
        val attach = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (!listening) { manager.addCrossWindowBlurEnabledListener(listener); listening = true }
                listener.accept(manager.isCrossWindowBlurEnabled)
            }
            override fun onViewDetachedFromWindow(v: View) {
                if (listening) { manager.removeCrossWindowBlurEnabledListener(listener); listening = false }
                v.removeOnAttachStateChangeListener(this)
            }
        }
        decor.addOnAttachStateChangeListener(attach)
        if (decor.isAttachedToWindow) attach.onViewAttachedToWindow(decor) else listener.accept(manager.isCrossWindowBlurEnabled)
    }
}
