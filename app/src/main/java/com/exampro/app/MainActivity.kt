package com.exampro.app

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.json.JSONObject
import java.io.File
import java.net.URL

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var topNavBar: FrameLayout
    private lateinit var backBtn: TextView
    private lateinit var settingsBtn: TextView
    private lateinit var homeSettingsBtn: TextView

    // Find in Page Bar
    private lateinit var findBar: LinearLayout
    private lateinit var findInput: EditText

    // Settings Sheet Overlay
    private lateinit var settingsOverlay: FrameLayout
    private lateinit var settingsCard: LinearLayout
    private lateinit var bnStatusText: TextView
    private lateinit var desktopStatusText: TextView
    private lateinit var screenOnStatusText: TextView
    private lateinit var zoomValueText: TextView
    private lateinit var cacheSizeText: TextView

    // Splash & Loader
    private lateinit var splashOverlay: FrameLayout
    private lateinit var lettersRow: LinearLayout
    private val letterViews = mutableListOf<TextView>()
    private var pulseAnimator: AnimatorSet? = null

    private var isInitialLoad = true
    private var isPageReady = false
    private var isSplashAnimDone = false

    private lateinit var loaderOverlay: LinearLayout
    private lateinit var loaderText: TextView
    private lateinit var topProgress: ProgressBar

    private val homeUrl = "https://exampromax.vercel.app/"
    private val homeHost = "exampromax.vercel.app"
    private val versionJsonUrl =
        "https://raw.githubusercontent.com/sushovancpp/ExamPro/main/version.json"

    private var isDesktopMode = false
    private var isBengaliEnabled = false
    private var isKeepScreenOn = false
    private var currentTextZoom = 100
    private var isForceSyncing = false

    private lateinit var defaultUserAgent: String
    private val desktopUserAgent =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        // 1. Slim iOS-style Top Navigation Bar (Sub-pages)
        backBtn = TextView(this).apply {
            text = "‹  Back"
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.parseColor("#F5F5F7"))
            setPadding(dp(14), dp(8), dp(14), dp(8))
            layoutParams = FrameLayout.LayoutParams(
                WRAP_CONTENT,
                WRAP_CONTENT,
                Gravity.START or Gravity.CENTER_VERTICAL
            )
            setOnClickListener {
                if (webView.canGoBack()) webView.goBack()
            }
        }

        settingsBtn = TextView(this).apply {
            text = "⚙"
            textSize = 19f
            setTextColor(Color.parseColor("#F5F5F7"))
            setPadding(dp(14), dp(6), dp(16), dp(6))
            layoutParams = FrameLayout.LayoutParams(
                WRAP_CONTENT,
                WRAP_CONTENT,
                Gravity.END or Gravity.CENTER_VERTICAL
            )
            setOnClickListener { openSettingsMenu() }
        }

        val navDivider = View(this).apply {
            setBackgroundColor(Color.parseColor("#1AFFFFFF"))
            layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, dp(1), Gravity.BOTTOM)
        }

        topNavBar = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(42))
            addView(backBtn)
            addView(settingsBtn)
            addView(navDivider)
        }

        // Home screen Settings icon (no circle, positioned slightly upward)
        homeSettingsBtn = TextView(this).apply {
            text = "⚙"
            textSize = 19f
            setTextColor(Color.parseColor("#F5F5F7"))
            setPadding(dp(10), dp(4), dp(14), dp(6))
            elevation = dp(6).toFloat()
            layoutParams = FrameLayout.LayoutParams(
                WRAP_CONTENT,
                WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply {
                setMargins(0, dp(2), dp(4), 0)
            }
            setOnClickListener { openSettingsMenu() }
        }

        // 2. Slim Inline "Find in Page" Bar
        findInput = EditText(this).apply {
            hint = "Find in page..."
            setHintTextColor(Color.parseColor("#71717A"))
            setTextColor(Color.WHITE)
            textSize = 13.5f
            setBackgroundColor(Color.TRANSPARENT)
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setPadding(dp(12), dp(8), dp(8), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    val q = s?.toString().orEmpty()
                    if (q.isNotEmpty()) webView.findAllAsync(q) else webView.clearMatches()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }

        val findPrev = makeIconText("▲") { webView.findNext(false) }
        val findNext = makeIconText("▼") { webView.findNext(true) }
        val findClose = makeIconText("✕") { closeFindBar() }

        findBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#111113"))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(42))
            addView(findInput)
            addView(findPrev)
            addView(findNext)
            addView(findClose)
        }

        // 3. WebView (Cache-First for Fast Offline-Ready Performance)
        webView = WebView(this).apply {
            setBackgroundColor(Color.BLACK)
            defaultUserAgent = settings.userAgentString
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                cacheMode = WebSettings.LOAD_CACHE_ELSE_NETWORK
                displayZoomControls = false
                textZoom = currentTextZoom
            }

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val uri = request?.url ?: return false
                    val urlStr = uri.toString()

                    // Open PDFs directly inside the app via Google's embedded viewer
                    if (urlStr.endsWith(".pdf", ignoreCase = true) && uri.host != "docs.google.com") {
                        val viewerUrl =
                            "https://docs.google.com/gview?embedded=true&url=${Uri.encode(urlStr)}"
                        view?.loadUrl(viewerUrl)
                        return true
                    }

                    if (uri.host != homeHost && uri.host != "docs.google.com") {
                        openExternal(uri)
                        return true
                    }
                    return false
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    if (!isInitialLoad) {
                        val msg = if (url?.contains("docs.google.com/gview") == true) {
                            "OPENING PDF..."
                        } else {
                            "FETCHING RESOURCE..."
                        }
                        showLoader(msg)
                    }
                    updateTopNavVisibility()
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)

                    if (isForceSyncing) {
                        isForceSyncing = false
                        webView.settings.cacheMode = WebSettings.LOAD_CACHE_ELSE_NETWORK
                    }

                    val isPdf = url?.contains("docs.google.com/gview") == true

                    if (isDesktopMode && !isPdf) {
                        view?.evaluateJavascript(
                            """
                            (function() {
                                var meta = document.querySelector('meta[name="viewport"]');
                                if (!meta) {
                                    meta = document.createElement('meta');
                                    meta.name = 'viewport';
                                    document.head.appendChild(meta);
                                }
                                meta.setAttribute('content', 'width=1024');
                            })();
                            """.trimIndent(),
                            null
                        )
                    }

                    if (isBengaliEnabled && !isPdf) {
                        injectBengaliTranslator()
                    }

                    updateTopNavVisibility()

                    if (isInitialLoad) {
                        isPageReady = true
                        tryDismissSplash()
                    } else {
                        hideLoader()
                    }
                }

                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                    super.doUpdateVisitedHistory(view, url, isReload)
                    updateTopNavVisibility()
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    topProgress.progress = newProgress
                    topProgress.visibility =
                        if (!isInitialLoad && newProgress in 1..99) View.VISIBLE else View.GONE
                }
            }
        }

        // 4. Thin top progress bar
        topProgress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = ColorStateList.valueOf(Color.WHITE)
            progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#22FFFFFF"))
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, dp(2), Gravity.TOP)
        }

        // 5. Resource loading overlay
        val spinner = ProgressBar(this).apply {
            indeterminateTintList = ColorStateList.valueOf(Color.WHITE)
        }

        loaderText = TextView(this).apply {
            text = "FETCHING RESOURCE..."
            setTextColor(Color.parseColor("#86868B"))
            textSize = 12f
            typeface = Typeface.MONOSPACE
            letterSpacing = 0.12f
            setPadding(0, dp(14), 0, 0)
        }

        loaderOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#EE000000"))
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
            addView(spinner, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
            addView(loaderText, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        }

        // 6. WebView container
        val webContainer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)
            addView(webView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(homeSettingsBtn)
            addView(loaderOverlay)
            addView(topProgress)
        }

        // 7. Main vertical column
        val mainColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
            addView(topNavBar)
            addView(findBar)
            addView(webContainer)
        }

        // 8. Minimalist Monochrome Settings Sheet
        buildSettingsOverlay()

        // 9. Two-Tone Stylish EXAMPRO -> EP Launch Overlay (~2.4s)
        lettersRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            clipChildren = false
            clipToPadding = false
            alpha = 0f
            scaleX = 0.94f
            scaleY = 0.94f
            layoutParams = FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER)
        }

        val word = "EXAMPRO"
        word.forEachIndexed { index, ch ->
            val isKeyLetter = (index == 0 || index == 4)
            val tv = TextView(this).apply {
                text = ch.toString()
                setTextColor(Color.parseColor(if (isKeyLetter) "#FFFFFF" else "#52525B"))
                textSize = 38f
                typeface = Typeface.create(
                    if (isKeyLetter) "sans-serif-black" else "sans-serif-light",
                    if (isKeyLetter) Typeface.BOLD else Typeface.NORMAL
                )
                setPadding(dp(3), 0, dp(3), 0)
                if (index == 4) {
                    val lp = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
                    lp.marginStart = dp(10)
                    layoutParams = lp
                }
            }
            letterViews.add(tv)
            lettersRow.addView(tv)
        }

        splashOverlay = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            clipChildren = false
            clipToPadding = false
            layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
            addView(lettersRow)
        }

        // 10. Root container with exact system-bar inset padding
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(mainColumn)
            addView(settingsOverlay)
            addView(splashOverlay)
        }

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        setContentView(root)
        startExamProToEpAnimation()
        webView.loadUrl(homeUrl)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    settingsOverlay.visibility == View.VISIBLE -> closeSettingsMenu()
                    findBar.visibility == View.VISIBLE -> closeFindBar()
                    webView.canGoBack() -> webView.goBack()
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })
    }

    // ==================== SETTINGS MENU ====================

    private fun buildSettingsOverlay() {
        settingsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(22))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#111113"))
                setStroke(dp(1), Color.parseColor("#27272A"))
                cornerRadii = floatArrayOf(
                    dp(20).toFloat(), dp(20).toFloat(),
                    dp(20).toFloat(), dp(20).toFloat(),
                    0f, 0f, 0f, 0f
                )
            }
            layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM)
            setOnClickListener { /* Consume clicks inside card */ }
        }

        val header = TextView(this).apply {
            text = "PAGE SETTINGS"
            textSize = 11f
            typeface = Typeface.MONOSPACE
            letterSpacing = 0.14f
            setTextColor(Color.parseColor("#71717A"))
            setPadding(dp(4), 0, 0, dp(12))
        }
        settingsCard.addView(header)

        // 1. Translate to Bengali
        val (bnRow, bnStatus) = makeToggleRow("Translate to Bengali") { toggleBengaliTranslation() }
        bnStatusText = bnStatus
        settingsCard.addView(bnRow)

        // 2. Desktop Mode
        val (deskRow, deskStatus) = makeToggleRow("Desktop Mode") { toggleDesktopMode() }
        desktopStatusText = deskStatus
        settingsCard.addView(deskRow)

        // 3. Keep Screen On
        val (screenRow, screenStatus) = makeToggleRow("Keep Screen On") { toggleKeepScreenOn() }
        screenOnStatusText = screenStatus
        settingsCard.addView(screenRow)

        // 4. Text Size Control
        val zoomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(12), dp(4), dp(12))
        }
        val zoomLabel = TextView(this).apply {
            text = "Text Size"
            textSize = 14.5f
            setTextColor(Color.parseColor("#F5F5F7"))
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
        }
        val zoomMinus = makePillButton("A−") { adjustTextZoom(-10) }
        zoomValueText = TextView(this).apply {
            text = "100%"
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#A1A1AA"))
            setPadding(dp(12), 0, dp(12), 0)
        }
        val zoomPlus = makePillButton("A+") { adjustTextZoom(10) }
        zoomRow.addView(zoomLabel)
        zoomRow.addView(zoomMinus)
        zoomRow.addView(zoomValueText)
        zoomRow.addView(zoomPlus)
        settingsCard.addView(zoomRow)
        settingsCard.addView(makeDivider())

        // 5. Find in Page
        val (findRow, _) = makeToggleRow("Find in Page", "SEARCH") {
            closeSettingsMenu()
            openFindBar()
        }
        settingsCard.addView(findRow)

        // 6. Cache Management (Clear & Sync)
        val (cacheRow, cacheStatus) = makeToggleRow("Clear Cache & Sync", "0 KB") {
            clearCacheAndSync()
        }
        cacheSizeText = cacheStatus
        settingsCard.addView(cacheRow)

        // 7. Check for Updates
        val (updateRow, _) = makeToggleRow("Check for Updates", "CHECK") {
            closeSettingsMenu()
            checkForUpdates()
        }
        settingsCard.addView(updateRow)

        settingsOverlay = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#99000000"))
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
            setOnClickListener { closeSettingsMenu() }
            addView(settingsCard)
        }
    }

    private fun openSettingsMenu() {
        val isPdf = webView.url?.contains("docs.google.com/gview") == true
        bnStatusText.text = when {
            isPdf -> "PDF N/A"
            isBengaliEnabled -> "ON"
            else -> "OFF"
        }
        bnStatusText.setTextColor(
            Color.parseColor(if (!isPdf && isBengaliEnabled) "#FFFFFF" else "#71717A")
        )
        desktopStatusText.text = if (isDesktopMode) "ON" else "OFF"
        desktopStatusText.setTextColor(Color.parseColor(if (isDesktopMode) "#FFFFFF" else "#71717A"))
        screenOnStatusText.text = if (isKeepScreenOn) "ON" else "OFF"
        screenOnStatusText.setTextColor(Color.parseColor(if (isKeepScreenOn) "#FFFFFF" else "#71717A"))
        zoomValueText.text = "$currentTextZoom%"
        cacheSizeText.text = getCacheSizeLabel()

        settingsOverlay.alpha = 0f
        settingsOverlay.visibility = View.VISIBLE
        settingsOverlay.animate().alpha(1f).setDuration(180).start()
    }

    private fun closeSettingsMenu() {
        settingsOverlay.animate()
            .alpha(0f)
            .setDuration(150)
            .withEndAction { settingsOverlay.visibility = View.GONE }
            .start()
    }

    private fun toggleBengaliTranslation() {
        val isPdf = webView.url?.contains("docs.google.com/gview") == true
        if (isPdf) {
            Toast.makeText(this, "PDF translation is not supported", Toast.LENGTH_SHORT).show()
            return
        }
        isBengaliEnabled = !isBengaliEnabled
        closeSettingsMenu()

        if (isBengaliEnabled) {
            injectBengaliTranslator()
            Toast.makeText(this, "Translating to Bengali...", Toast.LENGTH_SHORT).show()
        } else {
            val cm = CookieManager.getInstance()
            cm.setCookie(homeUrl, "googtrans=; path=/; expires=Thu, 01 Jan 1970 00:00:00 GMT")
            cm.flush()
            webView.reload()
        }
    }

    private fun injectBengaliTranslator() {
        val js = """
            (function() {
                document.cookie = "googtrans=/en/bn; path=/";
                if (!document.getElementById('ep-gt-style')) {
                    var style = document.createElement('style');
                    style.id = 'ep-gt-style';
                    style.innerHTML = '.goog-te-banner-frame, .skiptranslate, #goog-gt-tt { display: none !important; } body { top: 0px !important; }';
                    document.head.appendChild(style);
                }
                if (!document.getElementById('google_translate_element')) {
                    var div = document.createElement('div');
                    div.id = 'google_translate_element';
                    div.style.display = 'none';
                    document.body.appendChild(div);
                }
                window.googleTranslateElementInit = function() {
                    new google.translate.TranslateElement({
                        pageLanguage: 'en',
                        includedLanguages: 'bn',
                        autoDisplay: false
                    }, 'google_translate_element');
                };
                if (!document.getElementById('ep-gt-script')) {
                    var s = document.createElement('script');
                    s.id = 'ep-gt-script';
                    s.src = 'https://translate.google.com/translate_a/element.js?cb=googleTranslateElementInit';
                    document.head.appendChild(s);
                } else if (window.google && window.google.translate) {
                    window.googleTranslateElementInit();
                }
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    private fun toggleDesktopMode() {
        isDesktopMode = !isDesktopMode
        webView.settings.apply {
            userAgentString = if (isDesktopMode) desktopUserAgent else defaultUserAgent
            useWideViewPort = isDesktopMode
            loadWithOverviewMode = isDesktopMode
            setSupportZoom(isDesktopMode)
            builtInZoomControls = isDesktopMode
        }
        closeSettingsMenu()
        webView.reload()
    }

    private fun toggleKeepScreenOn() {
        isKeepScreenOn = !isKeepScreenOn
        if (isKeepScreenOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        screenOnStatusText.text = if (isKeepScreenOn) "ON" else "OFF"
        screenOnStatusText.setTextColor(Color.parseColor(if (isKeepScreenOn) "#FFFFFF" else "#71717A"))
    }

    private fun adjustTextZoom(delta: Int) {
        currentTextZoom = (currentTextZoom + delta).coerceIn(80, 150)
        webView.settings.textZoom = currentTextZoom
        zoomValueText.text = "$currentTextZoom%"
    }

    private fun clearCacheAndSync() {
        closeSettingsMenu()
        webView.clearCache(true)
        isForceSyncing = true
        webView.settings.cacheMode = WebSettings.LOAD_NO_CACHE
        webView.reload()
        Toast.makeText(this, "Cache cleared — syncing latest...", Toast.LENGTH_SHORT).show()
    }

    private fun checkForUpdates() {
        val currentCode = try {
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

        Toast.makeText(this, "Checking for updates...", Toast.LENGTH_SHORT).show()

        Thread {
            try {
                val text = URL(versionJsonUrl).openStream().bufferedReader().use { it.readText() }
                val json = JSONObject(text)
                val remoteCode = json.optLong("versionCode", currentCode)
                val remoteName = json.optString("versionName", "")
                val apkUrl = json.optString(
                    "apkUrl",
                    "https://github.com/sushovancpp/ExamPro/releases"
                )
                val changelog = json.optString("changelog", "A new ExamPro APK is available.")

                runOnUiThread {
                    if (remoteCode > currentCode) {
                        AlertDialog.Builder(this)
                            .setTitle("Update Available ($remoteName)")
                            .setMessage(changelog)
                            .setPositiveButton("Download APK") { _, _ ->
                                openExternal(Uri.parse(apkUrl))
                            }
                            .setNegativeButton("Later", null)
                            .show()
                    } else {
                        Toast.makeText(this, "ExamPro is up to date", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (_: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Could not check for updates", Toast.LENGTH_SHORT).show()
                }
            }
        }.start()
    }

    private fun getCacheSizeLabel(): String {
        val bytes = dirSize(cacheDir)
        return when {
            bytes >= 1024 * 1024 -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
            bytes >= 1024 -> "${bytes / 1024} KB"
            else -> "$bytes B"
        }
    }

    private fun dirSize(file: File?): Long {
        if (file == null || !file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { dirSize(it) } ?: 0L
    }

    private fun openFindBar() {
        findBar.visibility = View.VISIBLE
        findInput.requestFocus()
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(findInput, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun closeFindBar() {
        findBar.visibility = View.GONE
        findInput.setText("")
        webView.clearMatches()
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(findInput.windowToken, 0)
    }

    // ==================== UI HELPERS ====================

    private fun makeToggleRow(
        title: String,
        initialRightText: String = "OFF",
        onClick: () -> Unit
    ): Pair<LinearLayout, TextView> {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(13), dp(4), dp(13))
            setOnClickListener { onClick() }
        }
        val label = TextView(this).apply {
            text = title
            textSize = 14.5f
            setTextColor(Color.parseColor("#F5F5F7"))
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
        }
        val status = TextView(this).apply {
            text = initialRightText
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            letterSpacing = 0.08f
            setTextColor(Color.parseColor("#71717A"))
        }
        row.addView(label)
        row.addView(status)

        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(row)
            addView(makeDivider())
        }
        return wrapper to status
    }

    private fun makePillButton(label: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.WHITE)
            setPadding(dp(12), dp(5), dp(12), dp(5))
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.parseColor("#18181B"))
                setStroke(dp(1), Color.parseColor("#3F3F46"))
            }
            setOnClickListener { onClick() }
        }

    private fun makeIconText(symbol: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = symbol
            textSize = 13f
            setTextColor(Color.parseColor("#D4D4D8"))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener { onClick() }
        }

    private fun makeDivider(): View =
        View(this).apply {
            setBackgroundColor(Color.parseColor("#18FFFFFF"))
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(1))
        }

    // ==================== LAUNCH ANIMATION (EXAMPRO -> EP) ====================

    private fun startExamProToEpAnimation() {
        lettersRow.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(450)
            .setInterpolator(DecelerateInterpolator())
            .start()

        lettersRow.postDelayed({
            if (isFinishing) return@postDelayed

            val dropIndices = listOf(1, 2, 3, 5, 6) // X, A, M, R, O
            val tilts = listOf(-14f, 12f, -16f, 14f, -12f)
            val dropDistance = dp(200).toFloat()

            dropIndices.forEachIndexed { order, idx ->
                letterViews[idx].animate()
                    .translationY(dropDistance)
                    .rotation(tilts[order])
                    .alpha(0f)
                    .setStartDelay((order * 90).toLong())
                    .setDuration(680)
                    .setInterpolator(AccelerateInterpolator(2.0f))
                    .start()
            }

            val eView = letterViews[0]
            val pView = letterViews[4]
            val rowCenter = lettersRow.width / 2f
            val epGap = dp(4).toFloat()
            val totalEpWidth = eView.width + epGap + pView.width

            val eTargetX = (rowCenter - totalEpWidth / 2f) - eView.left
            val pTargetX = (rowCenter - totalEpWidth / 2f + eView.width + epGap) - pView.left

            listOf(eView to eTargetX, pView to pTargetX).forEach { (view, deltaX) ->
                view.animate()
                    .translationX(deltaX)
                    .scaleX(1.18f)
                    .scaleY(1.18f)
                    .setStartDelay(260)
                    .setDuration(750)
                    .setInterpolator(DecelerateInterpolator(1.8f))
                    .start()
            }

            splashOverlay.postDelayed({
                if (isFinishing) return@postDelayed
                isSplashAnimDone = true
                if (isPageReady) {
                    tryDismissSplash()
                } else {
                    startEpPulse(eView, pView)
                }
            }, 1550)
        }, 850)
    }

    private fun startEpPulse(eView: TextView, pView: TextView) {
        val anims = listOf(eView, pView).map { v ->
            ObjectAnimator.ofFloat(v, View.ALPHA, 1f, 0.45f).apply {
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                duration = 700
            }
        }
        pulseAnimator = AnimatorSet().apply {
            interpolator = AccelerateDecelerateInterpolator()
            playTogether(anims)
            start()
        }
    }

    private fun tryDismissSplash() {
        if (!isInitialLoad || !isPageReady || !isSplashAnimDone) return
        isInitialLoad = false
        pulseAnimator?.cancel()
        letterViews[0].alpha = 1f
        letterViews[4].alpha = 1f

        splashOverlay.animate()
            .scaleX(1.06f)
            .scaleY(1.06f)
            .alpha(0f)
            .setDuration(380)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction { splashOverlay.visibility = View.GONE }
            .start()
    }

    // ==================== NAVIGATION & LOADER ====================

    private fun updateTopNavVisibility() {
        val canGoBack = webView.canGoBack()
        topNavBar.visibility = if (canGoBack) View.VISIBLE else View.GONE
        homeSettingsBtn.visibility = if (canGoBack) View.GONE else View.VISIBLE
    }

    private fun showLoader(message: String) {
        loaderText.text = message
        loaderOverlay.animate().cancel()
        loaderOverlay.alpha = 1f
        loaderOverlay.visibility = View.VISIBLE
    }

    private fun hideLoader() {
        loaderOverlay.animate()
            .alpha(0f)
            .setDuration(220)
            .withEndAction { loaderOverlay.visibility = View.GONE }
            .start()
    }

    private fun openExternal(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: Exception) {
            // No handler installed
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
}