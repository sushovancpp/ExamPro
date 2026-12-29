package com.exampro.app

import android.content.Context
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebView
import java.util.Locale

internal class PageSettings(
    context: Context,
    private val homeUrl: String
) {
    companion object {
        private const val PAGE_PREFS_NAME = "exampro_page_prefs"
        const val FIELD_DESKTOP = "desktop"
        const val FIELD_KEEP_SCREEN_ON = "keep_on"
        const val FIELD_ZOOM = "zoom"
        const val FIELD_TRANSLATE_BN = "bn"

        const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    }

    private val prefs = context.getSharedPreferences(PAGE_PREFS_NAME, Context.MODE_PRIVATE)

    /** Identifies a page. Query string and #fragment are ignored, so each page keeps its own settings. */
    fun pageKeyOf(url: String?): String {
        val raw = url?.takeIf { it.isNotBlank() } ?: homeUrl
        val uri = Uri.parse(raw)
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        if (host.contains("docs.google.com")) {
            val inner = uri.getQueryParameter("url")
            if (!inner.isNullOrBlank()) return "pdf:" + inner.substringBefore('#')
        }
        val path = (uri.path ?: "/").trimEnd('/').ifEmpty { "/" }
        return host + path
    }

    fun getBool(field: String, url: String?): Boolean =
        prefs.getBoolean("$field|${pageKeyOf(url)}", false)

    fun setBool(field: String, url: String?, value: Boolean) {
        val key = "$field|${pageKeyOf(url)}"
        prefs.edit().apply { if (value) putBoolean(key, true) else remove(key) }.apply()
    }

    fun getZoom(url: String?): Int =
        prefs.getInt("$FIELD_ZOOM|${pageKeyOf(url)}", 100)

    fun setZoom(url: String?, value: Int) {
        val key = "$FIELD_ZOOM|${pageKeyOf(url)}"
        prefs.edit().apply { if (value == 100) remove(key) else putInt(key, value) }.apply()
    }

    fun publicPdfUrl(uri: Uri): String =
        if (uri.host == LocalContent.HOST) {
            "https://raw.githubusercontent.com/sushovancpp/ExamPro/main" + uri.encodedPath
        } else {
            uri.toString()
        }

    fun setBengaliCookie(enabled: Boolean) {
        val cm = CookieManager.getInstance()
        val cookieValue = if (enabled) {
            "googtrans=/en/bn; path=/;"
        } else {
            "googtrans=; expires=Thu, 01 Jan 1970 00:00:00 UTC; path=/;"
        }
        cm.setCookie("https://${LocalContent.HOST}", cookieValue)
        cm.flush()
    }

    fun injectDesktopViewport(view: WebView?) {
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

    fun injectBengaliTranslation(view: WebView?) {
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

    fun clearBengaliTranslation(webView: WebView) {
        setBengaliCookie(enabled = false)
        webView.evaluateJavascript(
            "document.cookie = 'googtrans=; expires=Thu, 01 Jan 1970 00:00:00 UTC; path=/';",
            null
        )
        webView.reload()
    }

    fun stripTimePillStyling(view: WebView?) {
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
}