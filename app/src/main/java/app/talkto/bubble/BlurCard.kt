package app.talkto.bubble

import android.animation.ValueAnimator
import android.app.Dialog
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import app.talkto.R

internal const val CARD_RADIUS_DP = 28
private const val CARD_INK = 0x0B0D14
private const val CARD_ALPHA_BLUR = 0xC7   // white words keep 8:1 over a white app
private const val CARD_ALPHA = 0xF7

/**
 * A rounded card over any app, with the system's own background blur (its shape follows the drawable), shown and put away by a window animation the system runs.
 * At the top it leaves the app under it usable; [modal] puts it in the middle, blurs and dims what is behind, and a tap beside it calls [onOutside].
 */
internal fun blurCard(context: Context, content: View, topPx: Int, modal: Boolean = false, onOutside: () -> Unit = {}): Dialog = Dialog(ContextThemeWrapper(context, R.style.Theme_Talkto_Blur)).apply {
    val d = context.resources.displayMetrics
    fun dp(v: Int) = (v * d.density).toInt()
    val blur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && context.getSystemService(WindowManager::class.java).isCrossWindowBlurEnabled
    window?.apply {
        setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
        if (modal) {
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND); setDimAmount(if (blur) 0.28f else 0.5f); setGravity(Gravity.CENTER)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            if (blur) { addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND); attributes = attributes.apply { blurBehindRadius = dp(10) } }
        } else {
            addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
            setGravity(Gravity.TOP or Gravity.CENTER_HORIZONTAL); attributes = attributes.apply { y = topPx }
        }
        setBackgroundDrawable(GradientDrawable().apply { cornerRadius = dp(CARD_RADIUS_DP).toFloat(); setColor((if (blur) CARD_ALPHA_BLUR else CARD_ALPHA) shl 24 or CARD_INK); setStroke(dp(1), 0x24FFFFFF) })
        if (ValueAnimator.areAnimatorsEnabled()) setWindowAnimations(R.style.Animation_Talkto_Card)
    }
    setContentView(content)
    window?.setLayout(d.widthPixels - dp(24), WindowManager.LayoutParams.WRAP_CONTENT)
    if (blur) window?.setBackgroundBlurRadius(dp(28))   // needs the content to be set
    setCancelable(modal); setCanceledOnTouchOutside(modal); if (modal) setOnCancelListener { onOutside() }
    show()
}
