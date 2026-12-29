package com.exampro.app

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

internal object LaunchSplash {
    private const val TAG_SPLASH = "launch_splash_overlay"

    fun play(
        context: Context,
        container: FrameLayout,
        webView: WebView,
        onComplete: () -> Unit
    ) {
        container.findViewWithTag<View>(TAG_SPLASH)?.let { container.removeView(it) }

        val splash = FrameLayout(context).apply {
            tag = TAG_SPLASH
            setBackgroundColor(Color.parseColor(UiColors.BG))
            isClickable = true
            isFocusable = true
            elevation = context.dp(20).toFloat()
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        val wordRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER }
        }

        val letters = listOf(
            "E" to true, "X" to false, "A" to false, "M" to false,
            "P" to true, "R" to false, "O" to false
        )

        val letterViews = letters.mapIndexed { idx, (ch, isCore) ->
            val tv = TextView(context).apply {
                text = ch
                setTextColor(if (isCore) Color.WHITE else Color.parseColor(UiColors.MUTED))
                textSize = if (isCore) 36f else 28f
                setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                alpha = 0f
                translationY = context.dp(14).toFloat()
                if (idx > 0) setPadding(context.dp(4), 0, context.dp(4), 0)
            }
            wordRow.addView(tv)
            tv to isCore
        }

        val underline = View(context).apply {
            setBackgroundColor(Color.WHITE)
            alpha = 0.85f
            scaleX = 0f
            layoutParams = FrameLayout.LayoutParams(context.dp(64), context.dp(2)).apply {
                gravity = Gravity.CENTER
                topMargin = context.dp(64)
            }
        }

        val watermark = TextView(context).apply {
            text = "Built by Suhsovan with ♡ "
            setTextColor(Color.parseColor(UiColors.DIM))
            textSize = 11.5f
            letterSpacing = 0.1f
            gravity = Gravity.CENTER
            alpha = 0f
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                bottomMargin = context.dp(28)
            }
        }

        splash.addView(wordRow)
        splash.addView(underline)
        splash.addView(watermark)
        container.addView(splash)

        wordRow.post {
            webView.scaleX = 0.97f
            webView.scaleY = 0.97f

            val phase1Anims = mutableListOf<Animator>()
            letterViews.forEachIndexed { idx, (tv, _) ->
                phase1Anims += AnimatorSet().apply {
                    playTogether(
                        ObjectAnimator.ofFloat(tv, View.ALPHA, 0f, 1f).setDuration(240),
                        ObjectAnimator.ofFloat(tv, View.TRANSLATION_Y, context.dp(14).toFloat(), 0f).apply {
                            duration = 280
                            interpolator = OvershootInterpolator(1.8f)
                        }
                    )
                    startDelay = idx * 40L
                }
            }
            phase1Anims += ObjectAnimator.ofFloat(watermark, View.ALPHA, 0f, 1f).apply {
                duration = 240; startDelay = 120
            }
            phase1Anims += ObjectAnimator.ofFloat(underline, View.SCALE_X, 0f, 1f).apply {
                duration = 420; startDelay = 140; interpolator = DecelerateInterpolator(2f)
            }
            val phase1 = AnimatorSet().apply { playTogether(phase1Anims) }

            val core = letterViews.filter { it.second }.map { it.first }
            val rowW = wordRow.width.toFloat()
            val gap = context.dp(3).toFloat()
            val e = core[0]
            val p = core[1]
            val eCenter = e.left + e.width / 2f - rowW / 2f
            val pCenter = p.left + p.width / 2f - rowW / 2f
            val eTarget = -(e.width / 2f) - gap / 2f
            val pTarget = (p.width / 2f) + gap / 2f

            val phase2Anims = mutableListOf<Animator>()
            letterViews.filter { !it.second }.forEachIndexed { i, (tv, _) ->
                phase2Anims += AnimatorSet().apply {
                    playTogether(
                        ObjectAnimator.ofFloat(tv, View.ALPHA, 1f, 0f).setDuration(220),
                        ObjectAnimator.ofFloat(tv, View.TRANSLATION_Y, 0f, context.dp(18).toFloat()).setDuration(240),
                        ObjectAnimator.ofFloat(tv, View.SCALE_X, 1f, 0.7f).setDuration(240),
                        ObjectAnimator.ofFloat(tv, View.SCALE_Y, 1f, 0.7f).setDuration(240)
                    )
                    startDelay = i * 20L
                }
            }
            listOf(e to (eTarget - eCenter), p to (pTarget - pCenter)).forEach { (tv, dx) ->
                phase2Anims += AnimatorSet().apply {
                    playTogether(
                        ObjectAnimator.ofFloat(tv, View.TRANSLATION_X, 0f, dx).apply {
                            duration = 480; interpolator = AccelerateDecelerateInterpolator()
                        },
                        ObjectAnimator.ofFloat(tv, View.SCALE_X, 1f, 1.2f).setDuration(480),
                        ObjectAnimator.ofFloat(tv, View.SCALE_Y, 1f, 1.2f).setDuration(480)
                    )
                    startDelay = 80
                }
            }
            phase2Anims += ObjectAnimator.ofFloat(underline, View.SCALE_X, 1f, 0.35f).apply {
                duration = 480; startDelay = 80
            }
            val phase2 = AnimatorSet().apply {
                playTogether(phase2Anims)
                startDelay = 220
            }

            val reveal = AnimatorSet().apply {
                playTogether(
                    ObjectAnimator.ofFloat(splash, View.ALPHA, 1f, 0f).setDuration(360),
                    ObjectAnimator.ofFloat(splash, View.SCALE_X, 1f, 1.08f).setDuration(360),
                    ObjectAnimator.ofFloat(splash, View.SCALE_Y, 1f, 1.08f).setDuration(360),
                    ObjectAnimator.ofFloat(webView, View.SCALE_X, 0.97f, 1f).apply {
                        duration = 360; interpolator = DecelerateInterpolator(2f)
                    },
                    ObjectAnimator.ofFloat(webView, View.SCALE_Y, 0.97f, 1f).apply {
                        duration = 360; interpolator = DecelerateInterpolator(2f)
                    }
                )
                startDelay = 750
            }

            AnimatorSet().apply {
                playSequentially(phase1, phase2, reveal)
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        container.removeView(splash)
                        webView.scaleX = 1f
                        webView.scaleY = 1f
                        onComplete()
                    }
                })
                start()
            }
        }
    }
}