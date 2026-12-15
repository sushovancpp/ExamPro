package com.exampro.app

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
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

class MainActivity : AppCompatActivity() {

    companion object {
        private const val HOME_URL = "https://exampromax.vercel.app/"
        private const val VERSION_JSON_URL =
            "https://raw.githubusercontent.com/sushovancpp/ExamPro/main/version.json"
        private const val PREFS_NAME = "exampro_prefs"
        private const val KEY_IGNORED_VERSION = "ignored_version_code"
        private const val KEY_DESKTOP_MODE = "desktop_mode"
        private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
        private const val KEY_TEXT_ZOOM = "text_zoom"
        private const val KEY_TRANSLATE_BN = "translate_bn"
    }

    private lateinit var rootContainer: FrameLayout
    private lateinit var webView: WebView
    private lateinit var progressBar: ProgressBar
    private lateinit var subPageBar: LinearLayout
    private lateinit var homeSettingsBtn: TextView
    private lateinit var subSettingsBtn: TextView

    private var pendingApkFile: File? = null
    private var isDownloadingUpdate = false

    private val prefs by lazy { getSharedPreferences(PREFS_NAME, MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        cleanupStaleUpdateFiles()

        rootContainer = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        webView = WebView(this).apply {
            setBackgroundColor(Color.BLACK)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        configureWebView(webView)
        rootContainer.addView(webView)

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            visibility = View.GONE
            progressTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#262626"))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dp(2)
            ).apply {
                gravity = Gravity.TOP
            }
        }
        rootContainer.addView(progressBar)

        subPageBar = buildSubPageTopBar()
        subPageBar.visibility = View.GONE
        rootContainer.addView(subPageBar)

        homeSettingsBtn = buildSettingsTrigger(sizeDp = 36, textSp = 19f).apply {
            layoutParams = FrameLayout.LayoutParams(dp(36), dp(36)).apply {
                gravity = Gravity.TOP or Gravity.END
                topMargin = dp(10)
                marginEnd = dp(12)
            }
            setOnClickListener { openSettingsSheet() }
        }
        rootContainer.addView(homeSettingsBtn)

        setContentView(rootContainer)
        applySystemInsets()
        applySavedPreferences()
        setupBackNavigation()

        webView.loadUrl(HOME_URL)
        checkForUpdates(manualCheck = false)
    }

    override fun onResume() {
        super.onResume()
        cleanupStaleUpdateFiles()
        if (prefs.getBoolean(KEY_KEEP_SCREEN_ON, false)) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        val apk = pendingApkFile
        if (apk != null && apk.exists() && canInstallApks()) {
            pendingApkFile = null
            launchApkInstaller(apk)
        }
    }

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
                updatesDir.listFiles()?.forEach { file ->
                    if (file.isFile) {
                        file.delete()
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun configureWebView(wv: WebView) {
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            cacheMode = WebSettings.LOAD_CACHE_ELSE_NETWORK
            loadWithOverviewMode = true
            useWideViewPort = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            textZoom = prefs.getInt(KEY_TEXT_ZOOM, 100)
        }

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)

        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (newProgress in 1..99) {
                    progressBar.visibility = View.VISIBLE
                    progressBar.progress = newProgress
                } else {
                    progressBar.visibility = View.GONE
                    progressBar.progress = 0
                }
            }
        }

        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val uri = request?.url ?: return false
                val url = uri.toString()

                if (url.lowercase(Locale.ROOT).endsWith(".pdf")) {
                    val viewerUrl = "https://docs.google.com/gview?embedded=true&url=${Uri.encode(url)}"
                    view?.loadUrl(viewerUrl)
                    return true
                }

                val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
                if (host.contains("exampromax.vercel.app") || host.contains("docs.google.com")) {
                    return false
                }

                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                    true
                } catch (_: Exception) {
                    false
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                updateNavigationChrome(url)
                if (prefs.getBoolean(KEY_TRANSLATE_BN, false)) {
                    injectBengaliTranslation(view)
                }
            }
        }
    }

    private fun updateNavigationChrome(currentUrl: String?) {
        val isHome = currentUrl.isNullOrBlank() ||
                currentUrl.trimEnd('/') == HOME_URL.trimEnd('/')
        subPageBar.visibility = if (isHome) View.GONE else View.VISIBLE
        homeSettingsBtn.visibility = if (isHome) View.VISIBLE else View.GONE
    }

    private fun buildSubPageTopBar(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#0A0A0A"))
            setPadding(dp(12), 0, dp(12), 0)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dp(42)
            ).apply {
                gravity = Gravity.TOP
            }

            val backBtn = TextView(this@MainActivity).apply {
                text = "‹  Back"
                setTextColor(Color.WHITE)
                textSize = 15f
                setPadding(dp(4), dp(6), dp(12), dp(6))
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
                setOnClickListener {
                    if (webView.canGoBack()) {
                        webView.goBack()
                    } else {
                        webView.loadUrl(HOME_URL)
                    }
                }
            }

            subSettingsBtn = buildSettingsTrigger(sizeDp = 32, textSp = 18f).apply {
                setOnClickListener { openSettingsSheet() }
            }

            addView(backBtn)
            addView(subSettingsBtn)
        }
    }

    private fun buildSettingsTrigger(sizeDp: Int, textSp: Float): TextView {
        return TextView(this).apply {
            text = "⚙"
            setTextColor(Color.WHITE)
            textSize = textSp
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        }
    }

    private fun applySavedPreferences() {
        applyDesktopMode(prefs.getBoolean(KEY_DESKTOP_MODE, false), reload = false)
        val keepOn = prefs.getBoolean(KEY_KEEP_SCREEN_ON, false)
        if (keepOn) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        webView.settings.textZoom = prefs.getInt(KEY_TEXT_ZOOM, 100)
    }

    private fun applyDesktopMode(enabled: Boolean, reload: Boolean) {
        val defaultUa = WebSettings.getDefaultUserAgent(this)
        val desktopUa =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        webView.settings.userAgentString = if (enabled) desktopUa else defaultUa
        webView.settings.useWideViewPort = true
        webView.settings.loadWithOverviewMode = true
        if (reload) {
            webView.reload()
        }
    }

    private fun injectBengaliTranslation(view: WebView?) {
        val js = """
            (function() {
                if (document.getElementById('gt-bn-script')) return;
                var s = document.createElement('script');
                s.id = 'gt-bn-script';
                s.src = 'https://translate.google.com/translate_a/element.js?cb=googleTranslateElementInit';
                window.googleTranslateElementInit = function() {
                    new google.translate.TranslateElement({pageLanguage: 'en', includedLanguages: 'bn', autoDisplay: false});
                };
                document.body.appendChild(s);
            })();
        """.trimIndent()
        view?.evaluateJavascript(js, null)
    }

    private fun clearBengaliTranslation() {
        CookieManager.getInstance().setCookie(
            "https://exampromax.vercel.app",
            "googtrans=; expires=Thu, 01 Jan 1970 00:00:00 UTC; path=/;"
        )
        CookieManager.getInstance().flush()
        webView.reload()
    }

    private fun openSettingsSheet() {
        val rootView = findViewById<ViewGroup>(android.R.id.content)
        rootView.findViewWithTag<View>("settings_sheet_overlay")?.let { rootView.removeView(it) }

        val overlay = FrameLayout(this).apply {
            tag = "settings_sheet_overlay"
            setBackgroundColor(Color.parseColor("#99000000"))
            isClickable = true
            isFocusable = true
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setOnClickListener { rootView.removeView(this) }
        }

        val sheetShape = GradientDrawable().apply {
            setColor(Color.parseColor("#111111"))
            cornerRadii = floatArrayOf(
                dp(20).toFloat(), dp(20).toFloat(),
                dp(20).toFloat(), dp(20).toFloat(),
                0f, 0f, 0f, 0f
            )
        }

        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = sheetShape
            isClickable = true
            setPadding(dp(20), dp(18), dp(20), dp(24))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.BOTTOM
            }
        }

        val header = TextView(this).apply {
            text = "Settings"
            setTextColor(Color.WHITE)
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
        }

        val translateRow = buildActionRow(
            title = "Translate to Bengali",
            trailingText = if (prefs.getBoolean(KEY_TRANSLATE_BN, false)) "ON" else "OFF"
        ) { tv ->
            val next = !prefs.getBoolean(KEY_TRANSLATE_BN, false)
            prefs.edit().putBoolean(KEY_TRANSLATE_BN, next).apply()
            tv.text = if (next) "ON" else "OFF"
            if (next) injectBengaliTranslation(webView) else clearBengaliTranslation()
        }

        val desktopRow = buildActionRow(
            title = "Desktop Mode",
            trailingText = if (prefs.getBoolean(KEY_DESKTOP_MODE, false)) "ON" else "OFF"
        ) { tv ->
            val next = !prefs.getBoolean(KEY_DESKTOP_MODE, false)
            prefs.edit().putBoolean(KEY_DESKTOP_MODE, next).apply()
            tv.text = if (next) "ON" else "OFF"
            applyDesktopMode(next, reload = true)
        }

        val keepScreenRow = buildActionRow(
            title = "Keep Screen On",
            trailingText = if (prefs.getBoolean(KEY_KEEP_SCREEN_ON, false)) "ON" else "OFF"
        ) { tv ->
            val next = !prefs.getBoolean(KEY_KEEP_SCREEN_ON, false)
            prefs.edit().putBoolean(KEY_KEEP_SCREEN_ON, next).apply()
            tv.text = if (next) "ON" else "OFF"
            if (next) {
                window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }

        val zoomValueView = TextView(this).apply {
            text = "${prefs.getInt(KEY_TEXT_ZOOM, 100)}%"
            setTextColor(Color.parseColor("#A1A1AA"))
            textSize = 13f
            setPadding(dp(8), 0, dp(8), 0)
        }
        val textSizeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }

            val label = TextView(this@MainActivity).apply {
                text = "Text Size"
                setTextColor(Color.WHITE)
                textSize = 15f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val minusBtn = TextView(this@MainActivity).apply {
                text = "A-"
                setTextColor(Color.WHITE)
                textSize = 14f
                setPadding(dp(12), dp(6), dp(12), dp(6))
                setOnClickListener {
                    val nextZoom = (prefs.getInt(KEY_TEXT_ZOOM, 100) - 10).coerceAtLeast(80)
                    prefs.edit().putInt(KEY_TEXT_ZOOM, nextZoom).apply()
                    webView.settings.textZoom = nextZoom
                    zoomValueView.text = "$nextZoom%"
                }
            }
            val plusBtn = TextView(this@MainActivity).apply {
                text = "A+"
                setTextColor(Color.WHITE)
                textSize = 14f
                setPadding(dp(12), dp(6), dp(4), dp(6))
                setOnClickListener {
                    val nextZoom = (prefs.getInt(KEY_TEXT_ZOOM, 100) + 10).coerceAtMost(150)
                    prefs.edit().putInt(KEY_TEXT_ZOOM, nextZoom).apply()
                    webView.settings.textZoom = nextZoom
                    zoomValueView.text = "$nextZoom%"
                }
            }

            addView(label)
            addView(minusBtn)
            addView(zoomValueView)
            addView(plusBtn)
        }

        val cacheSizeMb = formatBytes(directorySize(cacheDir))
        val clearCacheRow = buildActionRow(
            title = "Clear Cache & Sync",
            trailingText = cacheSizeMb
        ) { tv ->
            webView.clearCache(true)
            webView.settings.cacheMode = WebSettings.LOAD_NO_CACHE
            webView.reload()
            webView.postDelayed({
                webView.settings.cacheMode = WebSettings.LOAD_CACHE_ELSE_NETWORK
                tv.text = formatBytes(directorySize(cacheDir))
            }, 1200)
            Toast.makeText(this, "Syncing fresh content...", Toast.LENGTH_SHORT).show()
        }

        val updateCheckRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }
            setPadding(0, dp(4), 0, dp(4))
            setOnClickListener {
                rootView.removeView(overlay)
                checkForUpdates(manualCheck = true)
            }

            val updateTitle = TextView(this@MainActivity).apply {
                text = "Update Check"
                setTextColor(Color.WHITE)
                textSize = 15f
                setTypeface(typeface, Typeface.BOLD)
            }

            val versionBadge = TextView(this@MainActivity).apply {
                text = "v${getCurrentVersionName()}"
                setTextColor(Color.parseColor("#A1A1AA"))
                textSize = 13f
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(10) }
            }

            val actionHint = TextView(this@MainActivity).apply {
                text = "Check ›"
                setTextColor(Color.WHITE)
                textSize = 14f
                gravity = Gravity.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            addView(updateTitle)
            addView(versionBadge)
            addView(actionHint)
        }

        sheet.addView(header)
        sheet.addView(translateRow)
        sheet.addView(desktopRow)
        sheet.addView(keepScreenRow)
        sheet.addView(textSizeRow)
        sheet.addView(clearCacheRow)
        sheet.addView(updateCheckRow)

        overlay.addView(sheet)
        rootView.addView(overlay)
    }

    private fun buildActionRow(
        title: String,
        trailingText: String,
        onClick: (TextView) -> Unit
    ): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }

            val titleView = TextView(this@MainActivity).apply {
                text = title
                setTextColor(Color.WHITE)
                textSize = 15f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val valueView = TextView(this@MainActivity).apply {
                text = trailingText
                setTextColor(Color.parseColor("#A1A1AA"))
                textSize = 14f
            }

            addView(titleView)
            addView(valueView)
            setOnClickListener { onClick(valueView) }
        }
    }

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
                        Toast.makeText(
                            this,
                            "ExamPro is up to date (v${getCurrentVersionName()})",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            } catch (_: Exception) {
                if (manualCheck) {
                    runOnUiThread {
                        Toast.makeText(this, "Update check failed", Toast.LENGTH_SHORT).show()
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
        rootView.findViewWithTag<View>("centered_update_popup")?.let { rootView.removeView(it) }

        val backdrop = FrameLayout(this).apply {
            tag = "centered_update_popup"
            setBackgroundColor(Color.parseColor("#B8000000"))
            isClickable = true
            isFocusable = true
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        val cardShape = GradientDrawable().apply {
            setColor(Color.parseColor("#121212"))
            cornerRadius = dp(18).toFloat()
            setStroke(dp(1), Color.parseColor("#2A2A2A"))
        }

        val maxWidth = (resources.displayMetrics.widthPixels * 0.85f).toInt().coerceAtMost(dp(360))
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardShape
            elevation = dp(14).toFloat()
            setPadding(dp(22), dp(20), dp(22), dp(18))
            layoutParams = FrameLayout.LayoutParams(
                maxWidth,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER
            }
        }

        val titleView = TextView(this).apply {
            text = "New Version Available"
            setTextColor(Color.WHITE)
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
        }

        val versionLine = TextView(this).apply {
            text = "Current v${getCurrentVersionName()}  →  v$remoteVersionName"
            setTextColor(Color.parseColor("#A1A1AA"))
            textSize = 13f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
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
            setTextColor(Color.parseColor("#A1A1AA"))
            textSize = 12f
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }

        val downloadProgressBar = ProgressBar(
            this,
            null,
            android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progress = 0
            visibility = View.GONE
            progressTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#2A2A2A"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(4)
            ).apply { topMargin = dp(6) }
        }

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(20) }
        }

        val ignoreButton = TextView(this).apply {
            text = "Ignore"
            setTextColor(Color.parseColor("#A1A1AA"))
            textSize = 14f
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setOnClickListener {
                if (!isDownloadingUpdate) {
                    prefs.edit().putLong(KEY_IGNORED_VERSION, remoteVersionCode).apply()
                    rootView.removeView(backdrop)
                }
            }
        }

        val updateButtonBg = GradientDrawable().apply {
            setColor(Color.WHITE)
            cornerRadius = dp(10).toFloat()
        }

        val updateButton = TextView(this).apply {
            text = "Update"
            setTextColor(Color.BLACK)
            background = updateButtonBg
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(18), dp(10), dp(18), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(10) }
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

        card.addView(titleView)
        card.addView(versionLine)
        card.addView(changelogView)
        card.addView(downloadStatusView)
        card.addView(downloadProgressBar)
        card.addView(actions)

        backdrop.addView(card)
        rootView.addView(backdrop)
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
        statusView.visibility = View.VISIBLE
        statusView.text = "Downloading ExamPro.apk in-app... 0%"
        progressView.visibility = View.VISIBLE
        progressView.isIndeterminate = false
        progressView.progress = 0

        Thread {
            var connection: HttpURLConnection? = null
            try {
                val updatesDir = File(cacheDir, "updates").apply {
                    if (!exists()) mkdirs()
                }
                val apkFile = File(updatesDir, "ExamPro-update.apk")
                if (apkFile.exists()) {
                    apkFile.delete()
                }

                connection = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 15000
                    readTimeout = 30000
                    requestMethod = "GET"
                }
                connection.connect()

                val code = connection.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("HTTP $code")
                }

                val totalBytes = connection.contentLengthLong
                var downloadedBytes = 0L

                runOnUiThread {
                    if (totalBytes <= 0L) {
                        progressView.isIndeterminate = true
                    }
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
                                val percent = ((downloadedBytes * 100) / totalBytes)
                                    .toInt()
                                    .coerceIn(0, 100)
                                if (percent != lastReportedPercent) {
                                    lastReportedPercent = percent
                                    runOnUiThread {
                                        progressView.isIndeterminate = false
                                        progressView.progress = percent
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
                    val rootView = findViewById<ViewGroup>(android.R.id.content)
                    rootView.removeView(backdrop)
                    handleDownloadedApkInstall(apkFile)
                }
            } catch (_: Exception) {
                runOnUiThread {
                    isDownloadingUpdate = false
                    progressView.isIndeterminate = false
                    updateBtn.isEnabled = true
                    ignoreBtn.isEnabled = true
                    updateBtn.text = "Retry"
                    statusView.text = "Download failed. Tap Retry to try again."
                }
            } finally {
                connection?.disconnect()
            }
        }.start()
    }

    private fun handleDownloadedApkInstall(apkFile: File) {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            Toast.makeText(this, "Downloaded APK is missing or empty", Toast.LENGTH_SHORT).show()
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
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES))
            }
            return
        }

        launchApkInstaller(apkFile)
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

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isDownloadingUpdate) return

                val rootView = findViewById<ViewGroup>(android.R.id.content)
                val popup = rootView.findViewWithTag<View>("centered_update_popup")
                if (popup != null) {
                    rootView.removeView(popup)
                    return
                }
                val sheet = rootView.findViewWithTag<View>("settings_sheet_overlay")
                if (sheet != null) {
                    rootView.removeView(sheet)
                    return
                }
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    private fun getCurrentVersionName(): String {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0)
            }
            info.versionName ?: "1.5.0"
        } catch (_: Exception) {
            "1.5.0"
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