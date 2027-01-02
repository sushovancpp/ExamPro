package com.exampro.app

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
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
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.json.JSONObject
import java.util.Locale

@SuppressLint("ClickableViewAccessibility")
class MainActivity : AppCompatActivity() {

    companion object {
        private const val HOME_URL = "https://${LocalContent.HOST}/index.html"
        private const val UPDATE_URL = "https://${LocalContent.HOST}/Download%20Manager/update.html"
    }

    private lateinit var rootContainer: FrameLayout
    private lateinit var webView: WebView
    private lateinit var spinner: ProgressBar
    // Shown only if a page is still loading after a moment, so quick pages don't flicker
    private val showSpinner = Runnable { spinner.visibility = View.VISIBLE }
    private lateinit var subPageBar: LinearLayout
    private lateinit var homeSettingsBtn: TextView
    private lateinit var defaultUserAgent: String

    private lateinit var pageSettings: PageSettings
    private lateinit var updater: AppUpdater
    private lateinit var settingsSheet: SettingsSheet

    private var hasPlayedLaunchAnimation = false
    private var chromeIsHome: Boolean? = null
    private var usingDesktopUa = false

    // ───────────────────────────── Lifecycle ─────────────────────────────

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        pageSettings = PageSettings(this, HOME_URL)
        updater = AppUpdater(this) {
            webView.loadUrl("$UPDATE_URL?from=${updater.getCurrentVersionName()}")
        }
        defaultUserAgent = WebSettings.getDefaultUserAgent(this)

        rootContainer = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor(UiColors.BG))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        webView = WebView(this).apply {
            setBackgroundColor(Color.parseColor(UiColors.BG))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        configureWebView(webView)
        rootContainer.addView(webView)

        settingsSheet = SettingsSheet(
            activity = this,
            webView = webView,
            pageSettings = pageSettings,
            versionName = { updater.getCurrentVersionName() },
            navBarInset = { navBarInset() },
            onDesktopModeChanged = { enabled -> applyDesktopMode(enabled, reload = true) },
            onKeepScreenOnChanged = { url -> applyKeepScreenOn(url) },
            onCheckUpdates = { updater.checkForUpdates(manualCheck = true) }
        )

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
            setOnClickListener { settingsSheet.show() }
        }
        rootContainer.addView(homeSettingsBtn)

        spinner = ProgressBar(this).apply {
            visibility = View.GONE
            elevation = dp(10).toFloat()
            indeterminateTintList = ColorStateList.valueOf(Color.WHITE)
            layoutParams = FrameLayout.LayoutParams(dp(40), dp(40)).apply { gravity = Gravity.CENTER }
        }
        rootContainer.addView(spinner)

        setContentView(rootContainer)
        applySystemInsets()
        applyPageSettings(HOME_URL, allowReload = false)
        setupBackNavigation()

        ContentSync.prepare(applicationContext)
        webView.loadUrl(HOME_URL)
        ContentSync.start(applicationContext) {
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                if (webView.url?.substringBefore('#') == HOME_URL) webView.reload()
                Toast.makeText(this, "New content available", Toast.LENGTH_SHORT).show()
            }
        }

        if (!hasPlayedLaunchAnimation) {
            hasPlayedLaunchAnimation = true
            LaunchSplash.play(this, rootContainer, webView) {
                updater.checkForUpdates(manualCheck = false)
            }
        } else {
            updater.checkForUpdates(manualCheck = false)
        }
    }

    override fun onResume() {
        super.onResume()
        applyKeepScreenOn(webView.url)
    }

    override fun onDestroy() {
        if (::updater.isInitialized) updater.stopDownloadPolling()
        spinner.removeCallbacks(showSpinner)
        webView.stopLoading()
        webView.destroy()
        super.onDestroy()
    }

    // ───────────────────────────── Update JS Bridge ─────────────────────────────

    private inner class UpdateBridge {
        @JavascriptInterface
        fun startDownload(url: String, fileName: String) {
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                if (webView.url.orEmpty().startsWith(UPDATE_URL)) {
                    updater.startApkDownload(url, fileName) { stateJson ->
                        if (!isDestroyed) {
                            val payload = JSONObject.quote(stateJson.toString())
                            webView.evaluateJavascript(
                                "window.onExamProDownloadState && window.onExamProDownloadState($payload);",
                                null
                            )
                        }
                    }
                }
            }
        }

        @JavascriptInterface
        fun openDownloads() {
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                if (webView.url.orEmpty().startsWith(UPDATE_URL)) {
                    updater.openDownloads()
                }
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

    private fun navBarInset(): Int =
        ViewCompat.getRootWindowInsets(rootContainer)
            ?.getInsets(WindowInsetsCompat.Type.systemBars())?.bottom ?: 0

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

        // App feel: no edge glow or scrollbars, and no long-press selection on the home screen
        wv.overScrollMode = View.OVER_SCROLL_NEVER
        wv.isVerticalScrollBarEnabled = false
        wv.isHorizontalScrollBarEnabled = false
        wv.setOnLongClickListener { chromeIsHome == true }
        wv.isHapticFeedbackEnabled = false

        wv.addJavascriptInterface(UpdateBridge(), "ExamProUpdater")

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(wv, true)

        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (newProgress >= 100) hideSpinner()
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
                val mainFrame = request.isForMainFrame

                if (url.lowercase(Locale.ROOT).endsWith(".pdf")) {
                    val viewerUrl = "https://docs.google.com/gview?embedded=true&url=${Uri.encode(pageSettings.publicPdfUrl(uri))}"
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
                    if (mainFrame) {
                        val switchesAgent = pageSettings.getBool(PageSettings.FIELD_DESKTOP, url) != usingDesktopUa
                        applyPageSettings(url, allowReload = false)
                        if (switchesAgent && view != null) {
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
                spinner.removeCallbacks(showSpinner)
                spinner.postDelayed(showSpinner, 200)
                applyPageSettings(url, allowReload = true)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                hideSpinner()
                view?.animate()?.alpha(1f)?.setDuration(220)?.start()
                updateNavigationChrome(url)
                pageSettings.stripTimePillStyling(view)

                if (pageSettings.getBool(PageSettings.FIELD_DESKTOP, url)) {
                    pageSettings.injectDesktopViewport(view)
                }
                if (pageSettings.getBool(PageSettings.FIELD_TRANSLATE_BN, url)) {
                    pageSettings.injectBengaliTranslation(view)
                }
            }
        }
    }

    private fun hideSpinner() {
        spinner.removeCallbacks(showSpinner)
        spinner.visibility = View.GONE
    }

    // ───────────────────────────── Per-Page Application ─────────────────────────────

    private fun applyKeepScreenOn(url: String?) {
        if (pageSettings.getBool(PageSettings.FIELD_KEEP_SCREEN_ON, url)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun applyPageSettings(url: String?, allowReload: Boolean) {
        webView.settings.textZoom = pageSettings.getZoom(url)
        applyKeepScreenOn(url)
        pageSettings.setBengaliCookie(pageSettings.getBool(PageSettings.FIELD_TRANSLATE_BN, url))

        val wantDesktop = pageSettings.getBool(PageSettings.FIELD_DESKTOP, url)
        if (wantDesktop != usingDesktopUa) {
            applyDesktopMode(wantDesktop, reload = false)
            if (allowReload) webView.post { webView.reload() }
        }
    }

    private fun applyDesktopMode(enabled: Boolean, reload: Boolean) {
        usingDesktopUa = enabled
        webView.settings.userAgentString = if (enabled) PageSettings.DESKTOP_UA else defaultUserAgent
        webView.settings.useWideViewPort = true
        webView.settings.loadWithOverviewMode = true
        webView.setInitialScale(if (enabled) 1 else 0)
        if (reload) webView.reload()
    }

    // ───────────────────────────── Top Chrome & Navigation ─────────────────────────────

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
            setBackgroundColor(Color.parseColor("#000000"))
            setPadding(dp(8), 0, dp(10), 0)
            elevation = 0f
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
                setOnClickListener { goBackOrHome() }
            }

            val spacer = View(this@MainActivity).apply {
                layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
            }

            val settingsBtn = buildSettingsTrigger(sizeDp = 34, textSp = 19f).apply {
                setOnClickListener { settingsSheet.show() }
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

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {

                val rootView = findViewById<ViewGroup>(android.R.id.content)
                (rootView.findViewWithTag<View>(AppUpdater.TAG_UPDATE) as? ViewGroup)?.let {
                    dismissOverlay(it, slideDown = false)
                    return
                }
                (rootView.findViewWithTag<View>(SettingsSheet.TAG) as? ViewGroup)?.let {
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
}