package com.exampro.app

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ArgbEvaluator
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

@SuppressLint("ClickableViewAccessibility")
class MainActivity : AppCompatActivity() {

    companion object {
        private const val HOME_URL = "https://${LocalContent.HOST}/index.html"
        private const val VERSION_JSON_URL =
            "https://raw.githubusercontent.com/sushovancpp/ExamPro/main/version.json"

        private const val PREFS_NAME = "exampro_prefs"
        private const val KEY_IGNORED_VERSION = "ignored_version_code"
        private const val PAGE_PREFS_NAME = "exampro_page_prefs"
        private const val FIELD_DESKTOP = "desktop"
        private const val FIELD_KEEP_SCREEN_ON = "keep_on"
        private const val FIELD_ZOOM = "zoom"
        private const val FIELD_TRANSLATE_BN = "bn"

        private const val TAG_SPLASH = "launch_splash_overlay"
        private const val TAG_SETTINGS = "settings_sheet_overlay"
        private const val TAG_UPDATE = "centered_update_popup"

        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

        private const val C_BG = "#000000"
        private const val C_SURFACE = "#111111"
        private const val C_CARD = "#181818"
        private const val C_STROKE = "#262626"
        private const val C_DIVIDER = "#242424"
        private const val C_MUTED = "#A1A1AA"
        private const val C_DIM = "#71717A"
    }

    private lateinit var rootContainer: FrameLayout
    private lateinit var webView: WebView
    private lateinit var progressBar: ProgressBar
    private lateinit var subPageBar: LinearLayout
    private lateinit var homeSettingsBtn: TextView
    private lateinit var defaultUserAgent: String

    private var pendingApkFile: File? = null
    private var isDownloadingUpdate = false
    private var hasPlayedLaunchAnimation = false
    private var chromeIsHome: Boolean? = null

    private val prefs by lazy { getSharedPreferences(PREFS_NAME, MODE_PRIVATE) }

    // Per-page display settings (text size, desktop mode, translate, keep screen on).
    // Stored separately from the global prefs, one entry per page.
    private val pagePrefs by lazy { getSharedPreferences(PAGE_PREFS_NAME, MODE_PRIVATE) }

    // Which user-agent the WebView is currently using (so we only reload when it must change)
    private var usingDesktopUa = false

    // ───────────────────────────── Lifecycle ─────────────────────────────

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        cleanupStaleUpdateFiles()
        defaultUserAgent = WebSettings.getDefaultUserAgent(this)

        rootContainer = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor(C_BG))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        webView = WebView(this).apply {
            setBackgroundColor(Color.parseColor(C_BG))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        configureWebView(webView)
        rootContainer.addView(webView)

        subPageBar = buildSubPageTopBar().apply {
            visibility = View.GONE
            alpha = 0f
            translationY = -dp(44).toFloat()
        }
        rootContainer.addView(subPageBar)

        homeSettingsBtn = buildSettingsTrigger(sizeDp = 38, textSp = 20f).apply {
            layoutParams = FrameLayout.LayoutParams(dp(38), dp(38)).apply {
                gravity = Gravity.TOP or Gravity.END
                topMargin = dp(10)
                marginEnd = dp(12)
            }
            setOnClickListener { openSettingsSheet() }
        }
        rootContainer.addView(homeSettingsBtn)

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            visibility = View.GONE
            elevation = dp(10).toFloat()
            progressTintList = ColorStateList.valueOf(Color.WHITE)
            progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#262626"))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dp(2)
            ).apply { gravity = Gravity.TOP }
        }
        rootContainer.addView(progressBar)

        setContentView(rootContainer)
        applySystemInsets()
        applySavedPreferences()
        setupBackNavigation()

        ContentSync.prepare(applicationContext)
        WebView.setWebContentsDebuggingEnabled(true)
        webView.loadUrl(HOME_URL)
        ContentSync.start(applicationContext) {
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                // Don't interrupt a test: only the home page reloads by itself
                if (webView.url?.substringBefore('#') == HOME_URL) webView.reload()
                android.widget.Toast.makeText(this, "New content available", android.widget.Toast.LENGTH_SHORT).show()
            }
        }

        if (!hasPlayedLaunchAnimation) {
            hasPlayedLaunchAnimation = true
            playLaunchAnimation(rootContainer) { checkForUpdates(manualCheck = false) }
        } else {
            checkForUpdates(manualCheck = false)
        }
    }

    override fun onResume() {
        super.onResume()
        applyKeepScreenOn(webView.url)
        val apk = pendingApkFile
        if (apk != null && apk.exists() && canInstallApks()) {
            pendingApkFile = null
            launchApkInstaller(apk)
        }
    }

    override fun onDestroy() {
        webView.stopLoading()
        webView.destroy()
        super.onDestroy()
    }

    // ───────────────────────────── UI Helpers ─────────────────────────────

    private fun rounded(color: String, radiusDp: Int, strokeColor: String? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(Color.parseColor(color))
            cornerRadius = dp(radiusDp).toFloat()
            if (strokeColor != null) setStroke(dp(1), Color.parseColor(strokeColor))
        }

    private fun ripple(): RippleDrawable =
        RippleDrawable(
            ColorStateList.valueOf(Color.parseColor("#26FFFFFF")),
            null,
            ColorDrawable(Color.WHITE)
        )

    private fun View.pressable(pressedScale: Float = 0.94f) {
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

    private fun animateColor(from: Int, to: Int, durationMs: Long = 220L, onUpdate: (Int) -> Unit) {
        ValueAnimator.ofObject(ArgbEvaluator(), from, to).apply {
            duration = durationMs
            addUpdateListener { onUpdate(it.animatedValue as Int) }
            start()
        }
    }

    private fun staggerIn(views: List<View>, baseDelay: Long = 120L, step: Long = 45L) {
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

    private fun showOverlayIn(overlay: FrameLayout, slideUp: Boolean) {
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

    private fun dismissOverlay(overlay: ViewGroup, slideDown: Boolean) {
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

    private fun navBarInset(): Int =
        ViewCompat.getRootWindowInsets(rootContainer)
            ?.getInsets(WindowInsetsCompat.Type.systemBars())?.bottom ?: 0

    // ───────────────────────────── Splash (~2.85s max) ─────────────────────────────

    private fun playLaunchAnimation(container: FrameLayout, onComplete: () -> Unit) {
        container.findViewWithTag<View>(TAG_SPLASH)?.let { container.removeView(it) }

        val splash = FrameLayout(this).apply {
            tag = TAG_SPLASH
            setBackgroundColor(Color.parseColor(C_BG))
            isClickable = true
            isFocusable = true
            elevation = dp(20).toFloat()
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        val wordRow = LinearLayout(this).apply {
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
            val tv = TextView(this).apply {
                text = ch
                setTextColor(if (isCore) Color.WHITE else Color.parseColor(C_MUTED))
                textSize = if (isCore) 36f else 28f
                setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                alpha = 0f
                translationY = dp(14).toFloat()
                if (idx > 0) setPadding(dp(4), 0, dp(4), 0)
            }
            wordRow.addView(tv)
            tv to isCore
        }

        val underline = View(this).apply {
            setBackgroundColor(Color.WHITE)
            alpha = 0.85f
            scaleX = 0f
            layoutParams = FrameLayout.LayoutParams(dp(64), dp(2)).apply {
                gravity = Gravity.CENTER
                topMargin = dp(64)
            }
        }

        val watermark = TextView(this).apply {
            text = "Built in BLR with ❤️"
            setTextColor(Color.parseColor(C_DIM))
            textSize = 11.5f
            letterSpacing = 0.1f
            gravity = Gravity.CENTER
            alpha = 0f
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(28)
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
                        ObjectAnimator.ofFloat(tv, View.TRANSLATION_Y, dp(14).toFloat(), 0f).apply {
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
            val gap = dp(3).toFloat()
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
                        ObjectAnimator.ofFloat(tv, View.TRANSLATION_Y, 0f, dp(18).toFloat()).setDuration(240),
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

    // ───────────────────────────── Window / WebView ─────────────────────────────

    private fun applySystemInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(rootContainer) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(rootContainer)
    }

    private fun cleanupStaleUpdateFiles() {
        try {
            val updatesDir = File(cacheDir, "updates")
            if (updatesDir.exists() && updatesDir.isDirectory) {
                updatesDir.listFiles()?.forEach { if (it.isFile) it.delete() }
            }
        } catch (_: Exception) {
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView(wv: WebView) {
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            loadWithOverviewMode = true
            useWideViewPort = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            textZoom = 100
        }

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(wv, true)

        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                when {
                    newProgress in 1..99 -> {
                        progressBar.animate().cancel()
                        progressBar.alpha = 1f
                        progressBar.visibility = View.VISIBLE
                        ObjectAnimator.ofInt(progressBar, "progress", progressBar.progress, newProgress)
                            .setDuration(180).start()
                    }
                    newProgress >= 100 -> {
                        ObjectAnimator.ofInt(progressBar, "progress", progressBar.progress, 100)
                            .setDuration(140).start()
                        progressBar.animate().alpha(0f).setStartDelay(160).setDuration(240)
                            .withEndAction {
                                progressBar.visibility = View.GONE
                                progressBar.progress = 0
                            }.start()
                    }
                }
            }
        }

        wv.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? =
                request?.let { LocalContent.intercept(applicationContext, it) }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val uri = request?.url ?: return false
                val url = uri.toString()
                val mainFrame = request?.isForMainFrame ?: true

                if (url.lowercase(Locale.ROOT).endsWith(".pdf")) {
                    val viewerUrl = "https://docs.google.com/gview?embedded=true&url=${Uri.encode(publicPdfUrl(uri))}"
                    applyPageSettings(viewerUrl, allowReload = false)
                    view?.loadUrl(viewerUrl)
                    return true
                }

                val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
                if (host == LocalContent.HOST ||
                    host.contains("docs.google.com") ||
                    host.contains("translate.google.com") ||
                    host.contains("translate.googleapis.com")
                ) {
                    // Use THIS page's own settings for the page that is about to load
                    if (mainFrame) {
                        val switchesAgent = pageGetBool(FIELD_DESKTOP, url) != usingDesktopUa
                        applyPageSettings(url, allowReload = false)
                        if (switchesAgent && view != null) {
                            // Desktop <-> mobile: restart this navigation so it really loads
                            // with the new user agent, instead of relying on the in-flight one.
                            view.loadUrl(url)
                            return true
                        }
                    }
                    return false
                }

                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                    true
                } catch (_: Exception) {
                    false
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                view?.animate()?.alpha(0.9f)?.setDuration(100)?.start()
                // Covers back/forward and redirects, where shouldOverrideUrlLoading isn't called
                applyPageSettings(url, allowReload = true)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                view?.animate()?.alpha(1f)?.setDuration(220)?.start()
                updateNavigationChrome(url)
                stripTimePillStyling(view)

                if (pageGetBool(FIELD_DESKTOP, url)) {
                    injectDesktopViewport(view)
                }
                if (pageGetBool(FIELD_TRANSLATE_BN, url)) {
                    injectBengaliTranslation(view)
                }
            }
        }
    }

    private fun stripTimePillStyling(view: WebView?) {
        val js = """
            (function() {
                var timeRegex = /^\d{1,2}:\d{2}(\s?[AP]M)?$/i;
                function clean() {
                    var nodes = document.querySelectorAll('span, div, p, time');
                    for (var i = 0; i < nodes.length; i++) {
                        var el = nodes[i];
                        if (el.children.length === 0 && timeRegex.test((el.textContent || '').trim())) {
                            el.style.background = 'transparent';
                            el.style.backgroundColor = 'transparent';
                            el.style.border = 'none';
                            el.style.boxShadow = 'none';
                            el.style.borderRadius = '0';
                            el.style.padding = '0';
                        }
                    }
                }
                clean();
                setTimeout(clean, 300);
            })();
        """.trimIndent()
        view?.evaluateJavascript(js, null)
    }

    // ───────────────────────────── Desktop Mode & Bengali Translation ─────────────────────────────

    private fun applySavedPreferences() {
        // Nothing is global any more: apply the settings of the page we are about to open.
        applyPageSettings(HOME_URL, allowReload = false)
    }

    // ───────────────────────────── Per-page settings ─────────────────────────────

    /** Identifies a page. Query string and #fragment are ignored, so each page keeps its own settings. */
    private fun pageKeyOf(url: String?): String {
        val raw = url?.takeIf { it.isNotBlank() } ?: HOME_URL
        val uri = Uri.parse(raw)
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        // PDFs open inside Google's viewer: identify them by the PDF they show
        if (host.contains("docs.google.com")) {
            val inner = uri.getQueryParameter("url")
            if (!inner.isNullOrBlank()) return "pdf:" + inner.substringBefore('#')
        }
        val path = (uri.path ?: "/").trimEnd('/').ifEmpty { "/" }
        return host + path
    }

    private fun pageGetBool(field: String, url: String?): Boolean =
        pagePrefs.getBoolean("$field|${pageKeyOf(url)}", false)

    private fun pageSetBool(field: String, url: String?, value: Boolean) {
        val key = "$field|${pageKeyOf(url)}"
        pagePrefs.edit().apply { if (value) putBoolean(key, true) else remove(key) }.apply()
    }

    private fun pageGetZoom(url: String?): Int =
        pagePrefs.getInt("$FIELD_ZOOM|${pageKeyOf(url)}", 100)

    private fun pageSetZoom(url: String?, value: Int) {
        val key = "$FIELD_ZOOM|${pageKeyOf(url)}"
        pagePrefs.edit().apply { if (value == 100) remove(key) else putInt(key, value) }.apply()
    }

    /** Back: set up the previous page's settings (e.g. desktop vs mobile) before it loads. */
    private fun goBackWithPageSettings() {
        val list = webView.copyBackForwardList()
        val previous = list.getItemAtIndex(list.currentIndex - 1)?.url
        if (previous != null) applyPageSettings(previous, allowReload = false)
        webView.goBack()
    }

    private fun goBackOrHome() {
        if (webView.canGoBack()) {
            goBackWithPageSettings()
        } else {
            applyPageSettings(HOME_URL, allowReload = false)
            webView.loadUrl(HOME_URL)
        }
    }

    private fun applyKeepScreenOn(url: String?) {
        if (pageGetBool(FIELD_KEEP_SCREEN_ON, url)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    /**
     * Applies the saved settings of [url] to the WebView.
     * Text size, keep-screen-on and the translate cookie change instantly.
     * Desktop mode is a user-agent switch, so it only takes effect on the next load:
     * when called before a load starts ([allowReload] = false) nothing more is needed,
     * and when the page is already loading with the wrong agent we reload it once.
     */
    private fun applyPageSettings(url: String?, allowReload: Boolean) {
        webView.settings.textZoom = pageGetZoom(url)
        applyKeepScreenOn(url)
        setBengaliCookie(pageGetBool(FIELD_TRANSLATE_BN, url))

        val wantDesktop = pageGetBool(FIELD_DESKTOP, url)
        if (wantDesktop != usingDesktopUa) {
            applyDesktopMode(wantDesktop, reload = false)
            if (allowReload) webView.post { webView.reload() }
        }
    }

    private fun applyDesktopMode(enabled: Boolean, reload: Boolean) {
        usingDesktopUa = enabled
        webView.settings.userAgentString = if (enabled) DESKTOP_UA else defaultUserAgent
        webView.settings.useWideViewPort = true
        webView.settings.loadWithOverviewMode = true
        webView.setInitialScale(if (enabled) 1 else 0)
        if (reload) {
            webView.reload()
        }
    }

    private fun injectDesktopViewport(view: WebView?) {
        val js = """
            (function() {
                var meta = document.querySelector('meta[name="viewport"]');
                if (!meta) {
                    meta = document.createElement('meta');
                    meta.name = 'viewport';
                    document.head.appendChild(meta);
                }
                meta.setAttribute('content', 'width=1280, initial-scale=0.35, maximum-scale=5.0, user-scalable=yes');
                document.documentElement.style.minWidth = '1280px';
                if (document.body) {
                    document.body.style.minWidth = '1280px';
                }
            })();
        """.trimIndent()
        view?.evaluateJavascript(js, null)
    }

    // Google's PDF viewer cannot read files inside the app, so give it the copy on GitHub
    private fun publicPdfUrl(uri: Uri): String =
        if (uri.host == LocalContent.HOST) {
            "https://raw.githubusercontent.com/sushovancpp/ExamPro/main" + uri.encodedPath
        } else {
            uri.toString()
        }

    private fun setBengaliCookie(enabled: Boolean) {
        val cm = CookieManager.getInstance()
        val cookieValue = if (enabled) {
            "googtrans=/en/bn; path=/;"
        } else {
            "googtrans=; expires=Thu, 01 Jan 1970 00:00:00 UTC; path=/;"
        }
        cm.setCookie("https://${LocalContent.HOST}", cookieValue)
        cm.flush()
    }

    private fun injectBengaliTranslation(view: WebView?) {
        val js = """
            (function() {
                document.cookie = 'googtrans=/en/bn; path=/';

                if (!document.getElementById('ep-gt-hide-style')) {
                    var style = document.createElement('style');
                    style.id = 'ep-gt-hide-style';
                    style.textContent =
                        '.goog-te-banner-frame, iframe.goog-te-banner-frame, .skiptranslate > iframe, #goog-gt-tt { display: none !important; visibility: hidden !important; }' +
                        'body { top: 0px !important; position: static !important; }';
                    document.head.appendChild(style);
                }

                if (!document.getElementById('google_translate_element')) {
                    var holder = document.createElement('div');
                    holder.id = 'google_translate_element';
                    holder.style.display = 'none';
                    document.body.appendChild(holder);
                }

                function triggerSelect() {
                    var combo = document.querySelector('select.goog-te-combo');
                    if (combo) {
                        if (combo.value !== 'bn') {
                            combo.value = 'bn';
                            combo.dispatchEvent(new Event('change', { bubbles: true }));
                        }
                        return true;
                    }
                    return false;
                }

                if (!triggerSelect()) {
                    window.googleTranslateElementInit = function() {
                        new google.translate.TranslateElement(
                            { pageLanguage: 'en', includedLanguages: 'bn', autoDisplay: false },
                            'google_translate_element'
                        );
                        var tries = 0;
                        var timer = setInterval(function() {
                            tries++;
                            if (triggerSelect() || tries > 20) clearInterval(timer);
                        }, 250);
                    };

                    if (!document.getElementById('gt-bn-script')) {
                        var s = document.createElement('script');
                        s.id = 'gt-bn-script';
                        s.src = 'https://translate.google.com/translate_a/element.js?cb=googleTranslateElementInit';
                        document.body.appendChild(s);
                    }
                }
            })();
        """.trimIndent()
        view?.evaluateJavascript(js, null)
    }

    private fun clearBengaliTranslation() {
        setBengaliCookie(enabled = false)
        webView.evaluateJavascript(
            "document.cookie = 'googtrans=; expires=Thu, 01 Jan 1970 00:00:00 UTC; path=/';",
            null
        )
        webView.reload()
    }

    // ───────────────────────────── Top Chrome ─────────────────────────────

    private fun animateWebTopMargin(target: Int) {
        val lp = webView.layoutParams as FrameLayout.LayoutParams
        ValueAnimator.ofInt(lp.topMargin, target).apply {
            duration = 240
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener {
                lp.topMargin = it.animatedValue as Int
                webView.layoutParams = lp
            }
            start()
        }
    }

    private fun updateNavigationChrome(currentUrl: String?) {
        val isHome = currentUrl.isNullOrBlank() ||
                currentUrl.trimEnd('/') == HOME_URL.trimEnd('/')
        if (chromeIsHome == isHome) return
        chromeIsHome = isHome

        val barH = dp(44).toFloat()
        if (isHome) {
            subPageBar.animate().alpha(0f).translationY(-barH)
                .setDuration(220).setInterpolator(AccelerateInterpolator())
                .withEndAction { if (chromeIsHome == true) subPageBar.visibility = View.GONE }
                .start()
            homeSettingsBtn.visibility = View.VISIBLE
            homeSettingsBtn.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setStartDelay(120).setDuration(260)
                .setInterpolator(OvershootInterpolator(2f)).start()
            animateWebTopMargin(0)
        } else {
            subPageBar.visibility = View.VISIBLE
            subPageBar.animate().alpha(1f).translationY(0f)
                .setDuration(300).setInterpolator(DecelerateInterpolator(2f)).start()
            homeSettingsBtn.animate().alpha(0f).scaleX(0.7f).scaleY(0.7f)
                .setStartDelay(0).setDuration(160)
                .withEndAction { if (chromeIsHome == false) homeSettingsBtn.visibility = View.GONE }
                .start()
            animateWebTopMargin(dp(44))
        }
    }

    private fun buildSubPageTopBar(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#0A0A0A"))
            setPadding(dp(8), 0, dp(10), 0)
            elevation = dp(6).toFloat()
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dp(44)
            ).apply { gravity = Gravity.TOP }

            val backBtn = TextView(this@MainActivity).apply {
                text = "‹  Back"
                setTextColor(Color.WHITE)
                textSize = 15f
                setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER_VERTICAL
                background = rounded("#161616", 18)
                foreground = ripple()
                setPadding(dp(14), dp(7), dp(16), dp(7))
                pressable(0.94f)
                setOnClickListener {
                    goBackOrHome()
                }
            }

            val spacer = View(this@MainActivity).apply {
                layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
            }

            val settingsBtn = buildSettingsTrigger(sizeDp = 34, textSp = 19f).apply {
                setOnClickListener { openSettingsSheet() }
            }

            addView(backBtn)
            addView(spacer)
            addView(settingsBtn)
        }
    }

    private fun buildSettingsTrigger(sizeDp: Int, textSp: Float): TextView {
        return TextView(this).apply {
            text = "⚙"
            setTextColor(Color.WHITE)
            textSize = textSp
            gravity = Gravity.CENTER
            background = null
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
            pressable(0.88f)
        }
    }

    // ───────────────────────────── Settings Sheet ─────────────────────────────

    private fun buildToggle(initial: Boolean, onChange: (Boolean) -> Unit): FrameLayout {
        var checked = initial
        val onTrack = Color.WHITE
        val offTrack = Color.parseColor("#2C2C2C")
        val onThumb = Color.BLACK
        val offThumb = Color.parseColor(C_MUTED)
        val travel = dp(20).toFloat()

        val trackBg = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(if (initial) onTrack else offTrack)
        }
        val thumbBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (initial) onThumb else offThumb)
        }
        val thumb = View(this).apply {
            background = thumbBg
            translationX = if (initial) travel else 0f
            layoutParams = FrameLayout.LayoutParams(dp(20), dp(20)).apply {
                gravity = Gravity.CENTER_VERTICAL
                marginStart = dp(3)
            }
        }

        return FrameLayout(this).apply {
            background = trackBg
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(26))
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
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )

            val texts = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                addView(TextView(this@MainActivity).apply {
                    text = title
                    setTextColor(Color.WHITE)
                    textSize = 15f
                })
                if (subtitle != null) {
                    addView(TextView(this@MainActivity).apply {
                        text = subtitle
                        setTextColor(Color.parseColor(C_DIM))
                        textSize = 12f
                        setPadding(0, dp(2), 0, 0)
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
        val valueView = TextView(this).apply {
            text = "${pageGetZoom(webView.url)}%"
            setTextColor(Color.parseColor(C_MUTED))
            textSize = 13f
            gravity = Gravity.CENTER
            minWidth = dp(44)
        }

        fun step(delta: Int) {
            val page = webView.url
            val next = (pageGetZoom(page) + delta).coerceIn(80, 250)
            pageSetZoom(page, next)
            webView.settings.textZoom = next
            valueView.text = "$next%"
            valueView.animate().cancel()
            valueView.scaleX = 1.2f
            valueView.scaleY = 1.2f
            valueView.animate().scaleX(1f).scaleY(1f).setDuration(200).start()
        }

        fun stepButton(label: String, delta: Int) = TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(7), dp(14), dp(7))
            pressable(0.85f)
            setOnClickListener { step(delta) }
        }

        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded("#242424", 18)
            addView(stepButton("A−", -10))
            addView(valueView)
            addView(stepButton("A+", 10))
        }
    }

    private fun buildGroup(vararg rows: View): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(C_CARD, 16, C_DIVIDER)
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }

            rows.forEachIndexed { i, row ->
                if (i > 0) {
                    addView(View(this@MainActivity).apply {
                        setBackgroundColor(Color.parseColor(C_DIVIDER))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, dp(1)
                        ).apply { marginStart = dp(16) }
                    })
                }
                addView(row)
            }
        }
    }

    private fun openSettingsSheet() {
        val rootView = findViewById<ViewGroup>(android.R.id.content)
        rootView.findViewWithTag<View>(TAG_SETTINGS)?.let { rootView.removeView(it) }

        val overlay = FrameLayout(this).apply {
            tag = TAG_SETTINGS
            isClickable = true
            isFocusable = true
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        val scrim = View(this).apply {
            setBackgroundColor(Color.parseColor("#B3000000"))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setOnClickListener { dismissOverlay(overlay, slideDown = true) }
        }

        val sheetShape = GradientDrawable().apply {
            setColor(Color.parseColor(C_SURFACE))
            setStroke(dp(1), Color.parseColor(C_STROKE))
            val r = dp(26).toFloat()
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        }

        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = sheetShape
            isClickable = true
            elevation = dp(16).toFloat()
            setPadding(dp(18), dp(8), dp(18), dp(22) + navBarInset())
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.BOTTOM }
        }

        val handleArea = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(24)
            )
            addView(View(this@MainActivity).apply {
                background = rounded("#3A3A3A", 2)
                layoutParams = FrameLayout.LayoutParams(dp(40), dp(4)).apply { gravity = Gravity.CENTER }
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
                            dismissOverlay(overlay, slideDown = true)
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

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2), dp(4), 0, dp(2))
            addView(TextView(this@MainActivity).apply {
                text = "Settings"
                setTextColor(Color.WHITE)
                textSize = 22f
                setTypeface(typeface, Typeface.BOLD)
            })
            addView(TextView(this@MainActivity).apply {
                text = "ExamPro  ·  v${getCurrentVersionName()}"
                setTextColor(Color.parseColor(C_DIM))
                textSize = 12.5f
                setPadding(0, dp(2), 0, 0)
            })
            addView(TextView(this@MainActivity).apply {
                text = "Display settings apply to this page only"
                setTextColor(Color.parseColor(C_MUTED))
                textSize = 12.5f
                setPadding(0, dp(4), 0, dp(6))
            })
        }

        // These four settings belong to the page that is open right now
        val pageUrl = webView.url

        val translateRow = buildToggleRow(
            "Translate to Bengali", "Uses Google Translate on this page",
            pageGetBool(FIELD_TRANSLATE_BN, pageUrl)
        ) { next ->
            pageSetBool(FIELD_TRANSLATE_BN, pageUrl, next)
            if (next) {
                setBengaliCookie(enabled = true)
                injectBengaliTranslation(webView)
            } else {
                clearBengaliTranslation()
            }
        }

        val desktopRow = buildToggleRow(
            "Desktop Mode", "Full desktop layout on this page",
            pageGetBool(FIELD_DESKTOP, pageUrl)
        ) { next ->
            pageSetBool(FIELD_DESKTOP, pageUrl, next)
            applyDesktopMode(next, reload = true)
        }

        val keepScreenRow = buildToggleRow(
            "Keep Screen On", "Keep the display awake on this page",
            pageGetBool(FIELD_KEEP_SCREEN_ON, pageUrl)
        ) { next ->
            pageSetBool(FIELD_KEEP_SCREEN_ON, pageUrl, next)
            applyKeepScreenOn(pageUrl)
        }

        val textSizeRow = buildRow("Text Size", null, buildStepper(), null)

        val cacheValue = TextView(this).apply {
            text = formatBytes(directorySize(cacheDir))
            setTextColor(Color.parseColor(C_MUTED))
            textSize = 14f
        }
        val clearCacheRow = buildRow("Clear Cache & Sync", "Fetch fresh content", cacheValue) {
            webView.clearCache(true)
            webView.settings.cacheMode = WebSettings.LOAD_NO_CACHE
            webView.reload()
            webView.postDelayed({
                webView.settings.cacheMode = WebSettings.LOAD_DEFAULT
                cacheValue.text = formatBytes(directorySize(cacheDir))
            }, 1200)
            Toast.makeText(this, "Syncing fresh content...", Toast.LENGTH_SHORT).show()
        }

        val updateTrailing = TextView(this).apply {
            text = "v${getCurrentVersionName()}  ›"
            setTextColor(Color.parseColor(C_MUTED))
            textSize = 14f
        }
        val updateRow = buildRow("Check for Updates", null, updateTrailing) {
            dismissOverlay(overlay, slideDown = true)
            overlay.postDelayed({ checkForUpdates(manualCheck = true) }, 240)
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

        showOverlayIn(overlay, slideUp = true)
        staggerIn(listOf(header, groupToggles, groupDisplay, groupSystem), baseDelay = 140L)
    }

    // ───────────────────────────── Updates ─────────────────────────────

    private fun checkForUpdates(manualCheck: Boolean) {
        if (manualCheck) {
            Toast.makeText(this, "Checking for updates...", Toast.LENGTH_SHORT).show()
        }

        Thread {
            try {
                val connection = (URL(VERSION_JSON_URL).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 8000
                    requestMethod = "GET"
                }
                val responseCode = connection.responseCode
                if (responseCode !in 200..299) {
                    connection.disconnect()
                    if (manualCheck) {
                        runOnUiThread {
                            Toast.makeText(this, "Could not reach update server", Toast.LENGTH_SHORT).show()
                        }
                    }
                    return@Thread
                }

                val body = connection.inputStream.bufferedReader().use { it.readText() }
                connection.disconnect()

                val json = JSONObject(body)
                val remoteVersionCode = json.optLong("versionCode", -1L)
                val remoteVersionName = json.optString("versionName", "latest")
                val apkUrl = json.optString("apkUrl", "")
                val changelog = json.optString("changelog", "New improvements and fixes available.")

                val localVersionCode = getCurrentVersionCode()
                val ignoredVersionCode = prefs.getLong(KEY_IGNORED_VERSION, -1L)

                runOnUiThread {
                    if (remoteVersionCode > localVersionCode) {
                        if (!manualCheck && ignoredVersionCode == remoteVersionCode) {
                            return@runOnUiThread
                        }
                        showCenteredUpdatePopup(
                            remoteVersionCode = remoteVersionCode,
                            remoteVersionName = remoteVersionName,
                            changelog = changelog,
                            apkUrl = apkUrl
                        )
                    } else if (manualCheck) {
                        val msg = SpannableString("EP  ExamPro is up to date (v${getCurrentVersionName()})").apply {
                            setSpan(
                                ForegroundColorSpan(Color.WHITE),
                                0, 2,
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                            )
                        }
                        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (_: Exception) {
                if (manualCheck) {
                    runOnUiThread {
                        Toast.makeText(this, "Could not check for updates", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }.start()
    }

    private fun showCenteredUpdatePopup(
        remoteVersionCode: Long,
        remoteVersionName: String,
        changelog: String,
        apkUrl: String
    ) {
        val rootView = findViewById<ViewGroup>(android.R.id.content)
        rootView.findViewWithTag<View>(TAG_UPDATE)?.let { rootView.removeView(it) }

        val backdrop = FrameLayout(this).apply {
            tag = TAG_UPDATE
            isClickable = true
            isFocusable = true
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        val scrim = View(this).apply {
            setBackgroundColor(Color.parseColor("#C7000000"))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        val maxWidth = (resources.displayMetrics.widthPixels * 0.86f).toInt().coerceAtMost(dp(360))
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded("#121212", 22, "#2A2A2A")
            elevation = dp(18).toFloat()
            setPadding(dp(22), dp(20), dp(22), dp(18))
            layoutParams = FrameLayout.LayoutParams(
                maxWidth,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER }
        }

        val badge = TextView(this).apply {
            text = "NEW"
            setTextColor(Color.BLACK)
            textSize = 10f
            letterSpacing = 0.12f
            setTypeface(typeface, Typeface.BOLD)
            background = rounded("#FFFFFF", 8)
            setPadding(dp(8), dp(3), dp(8), dp(3))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val titleView = TextView(this).apply {
            text = "New Version Available"
            setTextColor(Color.WHITE)
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }

        val versionPill = TextView(this).apply {
            text = "v${getCurrentVersionName()}  →  v$remoteVersionName"
            setTextColor(Color.parseColor(C_MUTED))
            textSize = 12.5f
            background = rounded("#1E1E1E", 10)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }

        val changelogView = TextView(this).apply {
            text = changelog
            setTextColor(Color.parseColor("#E4E4E7"))
            textSize = 14f
            setLineSpacing(dp(3).toFloat(), 1.15f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }
        }

        val downloadStatusView = TextView(this).apply {
            text = ""
            setTextColor(Color.parseColor(C_MUTED))
            textSize = 12f
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }
        }

        val downloadProgressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            visibility = View.GONE
            progressTintList = ColorStateList.valueOf(Color.WHITE)
            progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#2A2A2A"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(4)
            ).apply { topMargin = dp(6) }
        }

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(20) }
        }

        val ignoreButton = TextView(this).apply {
            text = "Ignore"
            setTextColor(Color.parseColor(C_MUTED))
            textSize = 14f
            setPadding(dp(16), dp(11), dp(16), dp(11))
            pressable(0.92f)
            setOnClickListener {
                if (!isDownloadingUpdate) {
                    prefs.edit().putLong(KEY_IGNORED_VERSION, remoteVersionCode).apply()
                    dismissOverlay(backdrop, slideDown = false)
                }
            }
        }

        val updateButton = TextView(this).apply {
            text = "Update"
            setTextColor(Color.BLACK)
            background = rounded("#FFFFFF", 12)
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(22), dp(11), dp(22), dp(11))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(8) }
            pressable(0.93f)
            setOnClickListener {
                if (isDownloadingUpdate) return@setOnClickListener
                if (apkUrl.isBlank()) {
                    Toast.makeText(this@MainActivity, "Update APK URL missing", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                downloadAndInstallApk(
                    apkUrl = apkUrl,
                    backdrop = backdrop,
                    statusView = downloadStatusView,
                    progressView = downloadProgressBar,
                    updateBtn = this,
                    ignoreBtn = ignoreButton
                )
            }
        }

        actions.addView(ignoreButton)
        actions.addView(updateButton)

        card.addView(badge)
        card.addView(titleView)
        card.addView(versionPill)
        card.addView(changelogView)
        card.addView(downloadStatusView)
        card.addView(downloadProgressBar)
        card.addView(actions)

        backdrop.addView(scrim)
        backdrop.addView(card)
        rootView.addView(backdrop)

        showOverlayIn(backdrop, slideUp = false)
        staggerIn(listOf(badge, titleView, versionPill, changelogView, actions), baseDelay = 120L, step = 40L)
    }

    private fun downloadAndInstallApk(
        apkUrl: String,
        backdrop: View,
        statusView: TextView,
        progressView: ProgressBar,
        updateBtn: TextView,
        ignoreBtn: TextView
    ) {
        isDownloadingUpdate = true
        updateBtn.isEnabled = false
        ignoreBtn.isEnabled = false
        updateBtn.text = "Downloading..."
        updateBtn.animate().alpha(0.6f).setDuration(200).start()
        ignoreBtn.animate().alpha(0.4f).setDuration(200).start()
        statusView.visibility = View.VISIBLE
        statusView.text = "Downloading ExamPro.apk... 0%"
        progressView.visibility = View.VISIBLE
        progressView.isIndeterminate = false
        progressView.progress = 0

        Thread {
            var connection: HttpURLConnection? = null
            try {
                val updatesDir = File(cacheDir, "updates").apply { if (!exists()) mkdirs() }
                val apkFile = File(updatesDir, "ExamPro-update.apk")
                if (apkFile.exists()) apkFile.delete()

                connection = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 15000
                    readTimeout = 30000
                    requestMethod = "GET"
                }
                connection.connect()

                val code = connection.responseCode
                if (code !in 200..299) throw IllegalStateException("HTTP $code")

                val totalBytes = connection.contentLengthLong
                var downloadedBytes = 0L

                runOnUiThread {
                    if (totalBytes <= 0L) progressView.isIndeterminate = true
                }

                connection.inputStream.use { input ->
                    FileOutputStream(apkFile).use { output ->
                        val buffer = ByteArray(8 * 1024)
                        var lastReportedPercent = -1
                        var lastReportedMb = -1.0
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloadedBytes += read

                            if (totalBytes > 0L) {
                                val percent = ((downloadedBytes * 100) / totalBytes).toInt().coerceIn(0, 100)
                                if (percent != lastReportedPercent) {
                                    lastReportedPercent = percent
                                    runOnUiThread {
                                        progressView.isIndeterminate = false
                                        ObjectAnimator.ofInt(progressView, "progress", progressView.progress, percent)
                                            .setDuration(150).start()
                                        statusView.text = "Downloading ExamPro.apk... $percent%"
                                    }
                                }
                            } else {
                                val mb = downloadedBytes / (1024.0 * 1024.0)
                                val roundedMb = String.format(Locale.US, "%.1f", mb).toDouble()
                                if (roundedMb != lastReportedMb) {
                                    lastReportedMb = roundedMb
                                    runOnUiThread {
                                        statusView.text = "Downloading ExamPro.apk... ${formatBytes(downloadedBytes)}"
                                    }
                                }
                            }
                        }
                        output.flush()
                    }
                }

                runOnUiThread {
                    isDownloadingUpdate = false
                    progressView.isIndeterminate = false
                    progressView.progress = 100
                    statusView.text = "Download complete. Starting installer..."
                    (backdrop as? ViewGroup)?.let { dismissOverlay(it, slideDown = false) }
                    handleDownloadedApkInstall(apkFile)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    isDownloadingUpdate = false
                    progressView.isIndeterminate = false
                    updateBtn.isEnabled = true
                    ignoreBtn.isEnabled = true
                    updateBtn.text = "Retry"
                    updateBtn.animate().alpha(1f).setDuration(200).start()
                    ignoreBtn.animate().alpha(1f).setDuration(200).start()
                    statusView.text = "Download failed (${e.javaClass.simpleName}). Tap Retry."
                    ObjectAnimator.ofFloat(
                        statusView, View.TRANSLATION_X,
                        0f, -dp(8).toFloat(), dp(8).toFloat(), -dp(5).toFloat(), dp(5).toFloat(), 0f
                    ).setDuration(380).start()
                }
            } finally {
                connection?.disconnect()
            }
        }.start()
    }

    private fun handleDownloadedApkInstall(apkFile: File) {
        if (!apkFile.exists() || apkFile.length() < 1024L || !isValidApkHeader(apkFile)) {
            if (apkFile.exists()) apkFile.delete()
            Toast.makeText(this, "Downloaded APK is invalid or incomplete", Toast.LENGTH_LONG).show()
            return
        }

        if (!canInstallApks()) {
            pendingApkFile = apkFile
            Toast.makeText(
                this,
                "Allow 'Install unknown apps' for ExamPro to continue",
                Toast.LENGTH_LONG
            ).show()
            try {
                startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))
                )
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES))
            }
            return
        }

        launchApkInstaller(apkFile)
    }

    private fun isValidApkHeader(file: File): Boolean {
        return try {
            file.inputStream().use { input ->
                val b0 = input.read()
                val b1 = input.read()
                b0 == 'P'.code && b1 == 'K'.code
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun canInstallApks(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                packageManager.canRequestPackageInstalls()
    }

    private fun launchApkInstaller(apkFile: File) {
        try {
            val authority = "$packageName.fileprovider"
            val apkUri: Uri = FileProvider.getUriForFile(this, authority, apkFile)
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(installIntent)
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Could not start installer: ${e.message ?: "error"}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    // ───────────────────────────── Navigation ─────────────────────────────

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isDownloadingUpdate) return

                val rootView = findViewById<ViewGroup>(android.R.id.content)
                (rootView.findViewWithTag<View>(TAG_UPDATE) as? ViewGroup)?.let {
                    dismissOverlay(it, slideDown = false)
                    return
                }
                (rootView.findViewWithTag<View>(TAG_SETTINGS) as? ViewGroup)?.let {
                    dismissOverlay(it, slideDown = true)
                    return
                }
                if (webView.canGoBack()) {
                    goBackWithPageSettings()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    // ───────────────────────────── Utilities ─────────────────────────────

    private fun getCurrentVersionName(): String {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0)
            }
            info.versionName ?: "2.0.2"
        } catch (_: Exception) {
            "2.0.2"
        }
    }

    private fun getCurrentVersionCode(): Long {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0)
            }
            PackageInfoCompat.getLongVersionCode(info)
        } catch (_: Exception) {
            1L
        }
    }

    private fun directorySize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var total = 0L
        dir.listFiles()?.forEach { file ->
            total += if (file.isDirectory) directorySize(file) else file.length()
        }
        return total
    }

    private fun formatBytes(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f MB", mb)
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        resources.displayMetrics
    ).toInt()
}