package com.exampro.app

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import java.io.File
import java.util.Locale

internal object UiColors {
    const val BG = "#000000"
    const val SURFACE = "#111111"
    const val CARD = "#181818"
    const val STROKE = "#262626"
    const val DIVIDER = "#242424"
    const val MUTED = "#A1A1AA"
    const val DIM = "#71717A"
}

internal fun Context.dp(value: Int): Int = TypedValue.applyDimension(
    TypedValue.COMPLEX_UNIT_DIP,
    value.toFloat(),
    resources.displayMetrics
).toInt()

internal fun Context.rounded(
    color: String,
    radiusDp: Int,
    strokeColor: String? = null
): GradientDrawable = GradientDrawable().apply {
    setColor(Color.parseColor(color))
    cornerRadius = dp(radiusDp).toFloat()
    if (strokeColor != null) setStroke(dp(1), Color.parseColor(strokeColor))
}

internal fun ripple(): RippleDrawable = RippleDrawable(
    ColorStateList.valueOf(Color.parseColor("#26FFFFFF")),
    null,
    ColorDrawable(Color.WHITE)
)

@SuppressLint("ClickableViewAccessibility")
internal fun View.pressable(pressedScale: Float = 0.94f) {
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> v.animate().scaleX(pressedScale).scaleY(pressedScale)
                .setDuration(90).setInterpolator(DecelerateInterpolator()).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f)
                .setDuration(220).setInterpolator(OvershootInterpolator(2.5f)).start()
        }
        false
    }
}

internal fun animateColor(from: Int, to: Int, durationMs: Long = 220L, onUpdate: (Int) -> Unit) {
    ValueAnimator.ofObject(ArgbEvaluator(), from, to).apply {
        duration = durationMs
        addUpdateListener { onUpdate(it.animatedValue as Int) }
        start()
    }
}

internal fun Context.staggerIn(views: List<View>, baseDelay: Long = 120L, step: Long = 45L) {
    views.forEach {
        it.alpha = 0f
        it.translationY = dp(14).toFloat()
    }
    views.forEachIndexed { i, v ->
        v.animate().alpha(1f).translationY(0f)
            .setStartDelay(baseDelay + i * step)
            .setDuration(300)
            .setInterpolator(DecelerateInterpolator(1.8f))
            .start()
    }
}

internal fun Context.showOverlayIn(overlay: FrameLayout, slideUp: Boolean) {
    val scrim = overlay.getChildAt(0)
    val content = overlay.getChildAt(1)
    scrim.alpha = 0f
    content.alpha = 0f
    if (!slideUp) {
        content.scaleX = 0.9f
        content.scaleY = 0.9f
    }
    overlay.post {
        scrim.animate().alpha(1f).setDuration(220).start()
        if (slideUp) {
            content.translationY = content.height.toFloat() + dp(24)
            content.alpha = 1f
            content.animate().translationY(0f)
                .setDuration(340)
                .setInterpolator(DecelerateInterpolator(2.2f))
                .start()
        } else {
            content.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(300)
                .setInterpolator(OvershootInterpolator(1.1f))
                .start()
        }
    }
}

internal fun Context.dismissOverlay(overlay: ViewGroup, slideDown: Boolean) {
    if (!overlay.isEnabled) return
    overlay.isEnabled = false
    val parent = overlay.parent as? ViewGroup ?: return
    val scrim = overlay.getChildAt(0)
    val content = overlay.getChildAt(1)

    scrim.animate().alpha(0f).setDuration(200).start()
    if (slideDown) {
        content.animate().translationY(content.height.toFloat() + dp(24))
            .setDuration(220)
            .setInterpolator(AccelerateInterpolator(1.5f))
            .start()
    } else {
        content.animate().alpha(0f).scaleX(0.92f).scaleY(0.92f)
            .setDuration(180)
            .setInterpolator(AccelerateInterpolator())
            .start()
    }
    overlay.postDelayed({ parent.removeView(overlay) }, 230)
}

internal fun directorySize(dir: File?): Long {
    if (dir == null || !dir.exists()) return 0L
    var total = 0L
    dir.listFiles()?.forEach { file ->
        total += if (file.isDirectory) directorySize(file) else file.length()
    }
    return total
}

internal fun formatBytes(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}