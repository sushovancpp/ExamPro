package com.exampro.app

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Serves the pages packaged in the APK, and keeps a copy of CDN styles and fonts. */
object LocalContent {
    const val HOST = "appassets.androidplatform.net"
    private val CDN_HOSTS = setOf("cdn.tailwindcss.com", "fonts.googleapis.com", "fonts.gstatic.com")

    fun intercept(context: Context, request: WebResourceRequest): WebResourceResponse? {
        if (request.method != "GET") return null
        return when (request.url.host) {
            HOST -> fromAssets(context, request.url)
            in CDN_HOSTS -> fromCdnCache(context, request)
            else -> null
        }
    }

    private fun fromAssets(context: Context, uri: Uri): WebResourceResponse {
        var path = uri.path.orEmpty().trimStart('/')
        if (path.isEmpty() || path.endsWith("/")) path += "index.html"
        // A downloaded copy wins over the one inside the APK
        val root = ContentSync.dir(context)
        val downloaded = File(root, path)
        return try {
            val inside = downloaded.canonicalPath.startsWith(root.canonicalPath + File.separator)
            val data = if (inside && downloaded.isFile) downloaded.inputStream()
                       else context.assets.open("web/$path")
            response(mimeOf(path), data)
        } catch (_: IOException) {
            val page = try {
                context.assets.open("web/404.html")
            } catch (_: IOException) {
                ByteArrayInputStream("Page not found".toByteArray())
            }
            response("text/html", page).apply { setStatusCodeAndReasonPhrase(404, "Not Found") }
        }
    }

    // Downloaded once while online, then read from the phone
    private fun fromCdnCache(context: Context, request: WebResourceRequest): WebResourceResponse? {
        val url = request.url.toString()
        val key = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val dir = File(context.filesDir, "cdn").apply { mkdirs() }
        val body = File(dir, key)
        val type = File(dir, "$key.type")
        try {
            if (!body.exists() || !type.exists()) {
                val connection = URL(url).openConnection() as HttpURLConnection
                connection.connectTimeout = 10_000
                connection.readTimeout = 15_000
                request.requestHeaders["User-Agent"]?.let { connection.setRequestProperty("User-Agent", it) }
                if (connection.responseCode != 200) return null
                val temp = File.createTempFile("dl", null, dir)
                connection.inputStream.use { input -> temp.outputStream().use { input.copyTo(it) } }
                type.writeText(connection.contentType?.substringBefore(';') ?: "text/plain")
                temp.renameTo(body)
            }
            return response(type.readText(), body.inputStream())
        } catch (_: IOException) {
            return null
        }
    }

    private fun response(mime: String, data: InputStream) =
        WebResourceResponse(mime, "UTF-8", data).apply {
            responseHeaders = mapOf("Access-Control-Allow-Origin" to "*")
        }

    private fun mimeOf(path: String): String =
        when (val ext = path.substringAfterLast('.').lowercase()) {
            "html", "htm" -> "text/html"
            "js" -> "text/javascript"
            "json" -> "application/json"
            "css" -> "text/css"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
}
