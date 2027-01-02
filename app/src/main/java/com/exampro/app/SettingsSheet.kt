package com.exampro.app

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

@SuppressLint("ClickableViewAccessibility")
internal class SettingsSheet(
    private val activity: AppCompatActivity,
    private val webView: WebView,
    private val pageSettings: PageSettings,
    private val versionName: () -> String,
    private val navBarInset: () -> Int,
    private val onDesktopModeChanged: (Boolean) -> Unit,
    private val onKeepScreenOnChanged: (String?) -> Unit,
    private val onCheckUpdates: () -> Unit
) {
    companion object {
        const val TAG = "settings_sheet_overlay"
        private const val REPO_URL = "https://github.com/sushovancpp/ExamPro"
        private const val PORTFOLIO_URL = "https://sushovancpp.github.io"
    }

    fun show() {
        val rootView = activity.findViewById<ViewGroup>(android.R.id.content)
        rootView.findViewWithTag<View>(TAG)?.let { rootView.removeView(it) }

        val overlay = FrameLayout(activity).apply {
            tag = TAG
            isClickable = true
            isFocusable = true
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        val scrim = View(activity).apply {
            setBackgroundColor(Color.parseColor("#B3000000"))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setOnClickListener { activity.dismissOverlay(overlay, slideDown = true) }
        }

        val sheetShape = GradientDrawable().apply {
            setColor(Color.parseColor(UiColors.SURFACE))
            setStroke(activity.dp(1), Color.parseColor(UiColors.STROKE))
            val r = activity.dp(26).toFloat()
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        }

        val sheet = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = sheetShape
            isClickable = true
            elevation = activity.dp(16).toFloat()
            setPadding(activity.dp(18), activity.dp(8), activity.dp(18), activity.dp(22) + navBarInset())
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.BOTTOM }
        }

        val handleArea = FrameLayout(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, activity.dp(24)
            )
            addView(View(activity).apply {
                background = activity.rounded("#3A3A3A", 2)
                layoutParams = FrameLayout.LayoutParams(activity.dp(40), activity.dp(4)).apply {
                    gravity = Gravity.CENTER
                }
            })
            var startY = 0f
            setOnTouchListener { _, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { startY = e.rawY; true }
                    MotionEvent.ACTION_MOVE -> {
                        val dy = (e.rawY - startY).coerceAtLeast(0f)
                        sheet.translationY = dy
                        scrim.alpha = (1f - dy / sheet.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (sheet.translationY > sheet.height * 0.25f) {
                            activity.dismissOverlay(overlay, slideDown = true)
                        } else {
                            sheet.animate().translationY(0f).setDuration(240)
                                .setInterpolator(DecelerateInterpolator(2f)).start()
                            scrim.animate().alpha(1f).setDuration(240).start()
                        }
                        true
                    }
                    else -> false
                }
            }
        }

        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(activity.dp(2), activity.dp(4), 0, activity.dp(2))
            addView(TextView(activity).apply {
                text = "Settings"
                setTextColor(Color.WHITE)
                textSize = 22f
                setTypeface(typeface, Typeface.BOLD)
            })
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, activity.dp(2), 0, 0)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                addView(TextView(activity).apply {
                    text = "ExamPro"
                    setTextColor(Color.parseColor("#E4E4E7"))
                    textSize = 12.5f
                    setTypeface(typeface, Typeface.BOLD)
                    pressable(0.92f)
                    setOnClickListener { openExternalUrl(REPO_URL) }
                })
                addView(TextView(activity).apply {
                    text = "  ·  v${versionName()}"
                    setTextColor(Color.parseColor(UiColors.DIM))
                    textSize = 12.5f
                })
            })
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, activity.dp(5), 0, activity.dp(6))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                pressable(0.94f)
                setOnClickListener { openExternalUrl(PORTFOLIO_URL) }
                addView(TextView(activity).apply {
                    text = "Built by "
                    setTextColor(Color.parseColor("#8E8E93"))
                    textSize = 12.5f
                })
                addView(TextView(activity).apply {
                    text = "Sushovan Masanta"
                    setTextColor(Color.parseColor("#F5F5F7"))
                    textSize = 13.5f
                    setTypeface(Typeface.SERIF, Typeface.BOLD_ITALIC)
                    letterSpacing = 0.03f
                })
                addView(TextView(activity).apply {
                    text = " ↗"
                    setTextColor(Color.parseColor("#A1A1AA"))
                    textSize = 11.5f
                })
            })
        }

        val pageUrl = webView.url

        val translateRow = buildToggleRow(
            "Translate to Bengali", "Uses Google Translate on this page",
            pageSettings.getBool(PageSettings.FIELD_TRANSLATE_BN, pageUrl)
        ) { next ->
            pageSettings.setBool(PageSettings.FIELD_TRANSLATE_BN, pageUrl, next)
            if (next) {
                pageSettings.setBengaliCookie(enabled = true)
                pageSettings.injectBengaliTranslation(webView)
            } else {
                pageSettings.clearBengaliTranslation(webView)
            }
        }

        val desktopRow = buildToggleRow(
            "Desktop Mode", "Full desktop layout on this page",
            pageSettings.getBool(PageSettings.FIELD_DESKTOP, pageUrl)
        ) { next ->
            pageSettings.setBool(PageSettings.FIELD_DESKTOP, pageUrl, next)
            onDesktopModeChanged(next)
        }

        val keepScreenRow = buildToggleRow(
            "Keep Screen On", "Keep the display awake on this page",
            pageSettings.getBool(PageSettings.FIELD_KEEP_SCREEN_ON, pageUrl)
        ) { next ->
            pageSettings.setBool(PageSettings.FIELD_KEEP_SCREEN_ON, pageUrl, next)
            onKeepScreenOnChanged(pageUrl)
        }

        val textSizeRow = buildRow("Text Size", null, buildStepper(), null)

        val cacheValue = TextView(activity).apply {
            text = formatBytes(directorySize(activity.cacheDir))
            setTextColor(Color.parseColor(UiColors.MUTED))
            textSize = 14f
        }
        val clearCacheRow = buildRow("Clear Cache & Sync", "Fetch fresh content", cacheValue) {
            webView.clearCache(true)
            webView.settings.cacheMode = WebSettings.LOAD_NO_CACHE
            webView.reload()
            webView.postDelayed({
                webView.settings.cacheMode = WebSettings.LOAD_DEFAULT
                cacheValue.text = formatBytes(directorySize(activity.cacheDir))
            }, 1200)
            Toast.makeText(activity, "Syncing fresh content...", Toast.LENGTH_SHORT).show()
        }

        val updateTrailing = TextView(activity).apply {
            text = "v${versionName()}  ›"
            setTextColor(Color.parseColor(UiColors.MUTED))
            textSize = 14f
        }
        val updateRow = buildRow("Check for Updates", null, updateTrailing) {
            activity.dismissOverlay(overlay, slideDown = true)
            overlay.postDelayed({ onCheckUpdates() }, 240)
        }

        val groupToggles = buildGroup(translateRow, desktopRow, keepScreenRow)
        val groupDisplay = buildGroup(textSizeRow)
        val groupSystem = buildGroup(clearCacheRow, updateRow)

        sheet.addView(handleArea)
        sheet.addView(header)
        sheet.addView(groupToggles)
        sheet.addView(groupDisplay)
        sheet.addView(groupSystem)

        overlay.addView(scrim)
        overlay.addView(sheet)
        rootView.addView(overlay)

        activity.showOverlayIn(overlay, slideUp = true)
        activity.staggerIn(listOf(header, groupToggles, groupDisplay, groupSystem), baseDelay = 140L)
    }

    private fun openExternalUrl(url: String) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(activity, "Could not open link", Toast.LENGTH_SHORT).show()
        }
    }

    private fun buildToggle(initial: Boolean, onChange: (Boolean) -> Unit): FrameLayout {
        var checked = initial
        val onTrack = Color.WHITE
        val offTrack = Color.parseColor("#2C2C2C")
        val onThumb = Color.BLACK
        val offThumb = Color.parseColor(UiColors.MUTED)
        val travel = activity.dp(20).toFloat()

        val trackBg = GradientDrawable().apply {
            cornerRadius = activity.dp(14).toFloat()
            setColor(if (initial) onTrack else offTrack)
        }
        val thumbBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (initial) onThumb else offThumb)
        }
        val thumb = View(activity).apply {
            background = thumbBg
            translationX = if (initial) travel else 0f
            layoutParams = FrameLayout.LayoutParams(activity.dp(20), activity.dp(20)).apply {
                gravity = Gravity.CENTER_VERTICAL
                marginStart = activity.dp(3)
            }
        }

        return FrameLayout(activity).apply {
            background = trackBg
            layoutParams = LinearLayout.LayoutParams(activity.dp(46), activity.dp(26))
            addView(thumb)
            setOnClickListener {
                checked = !checked
                thumb.animate().translationX(if (checked) travel else 0f)
                    .setDuration(260).setInterpolator(OvershootInterpolator(1.4f)).start()
                animateColor(
                    if (checked) offTrack else onTrack,
                    if (checked) onTrack else offTrack
                ) { trackBg.setColor(it) }
                animateColor(
                    if (checked) offThumb else onThumb,
                    if (checked) onThumb else offThumb
                ) { thumbBg.setColor(it) }
                onChange(checked)
            }
        }
    }

    private fun buildRow(
        title: String,
        subtitle: String?,
        trailing: View,
        onClick: (() -> Unit)?
    ): LinearLayout {
        return LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(activity.dp(16), activity.dp(14), activity.dp(16), activity.dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )

            val texts = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                addView(TextView(activity).apply {
                    text = title
                    setTextColor(Color.WHITE)
                    textSize = 15f
                })
                if (subtitle != null) {
                    addView(TextView(activity).apply {
                        text = subtitle
                        setTextColor(Color.parseColor(UiColors.DIM))
                        textSize = 12f
                        setPadding(0, activity.dp(2), 0, 0)
                    })
                }
            }
            addView(texts)
            addView(trailing)

            if (onClick != null) {
                foreground = ripple()
                setOnClickListener { onClick() }
            }
        }
    }

    private fun buildToggleRow(
        title: String,
        subtitle: String?,
        initial: Boolean,
        onChange: (Boolean) -> Unit
    ): LinearLayout {
        val toggle = buildToggle(initial, onChange)
        return buildRow(title, subtitle, toggle) { toggle.performClick() }
    }

    private fun buildStepper(): LinearLayout {
        val valueView = TextView(activity).apply {
            text = "${pageSettings.getZoom(webView.url)}%"
            setTextColor(Color.parseColor(UiColors.MUTED))
            textSize = 13f
            gravity = Gravity.CENTER
            minWidth = activity.dp(44)
        }

        fun step(delta: Int) {
            val page = webView.url
            val next = (pageSettings.getZoom(page) + delta).coerceIn(80, 250)
            pageSettings.setZoom(page, next)
            webView.settings.textZoom = next
            valueView.text = "$next%"
            valueView.animate().cancel()
            valueView.scaleX = 1.2f
            valueView.scaleY = 1.2f
            valueView.animate().scaleX(1f).scaleY(1f).setDuration(200).start()
        }

        fun stepButton(label: String, delta: Int) = TextView(activity).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(activity.dp(14), activity.dp(7), activity.dp(14), activity.dp(7))
            pressable(0.85f)
            setOnClickListener { step(delta) }
        }

        return LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = activity.rounded("#242424", 18)
            addView(stepButton("A−", -10))
            addView(valueView)
            addView(stepButton("A+", 10))
        }
    }

    private fun buildGroup(vararg rows: View): LinearLayout {
        return LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = activity.rounded(UiColors.CARD, 16, UiColors.DIVIDER)
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = activity.dp(14) }

            rows.forEachIndexed { i, row ->
                if (i > 0) {
                    addView(View(activity).apply {
                        setBackgroundColor(Color.parseColor(UiColors.DIVIDER))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, activity.dp(1)
                        ).apply { marginStart = activity.dp(16) }
                    })
                }
                addView(row)
            }
        }
    }
}