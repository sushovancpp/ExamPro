package com.exampro.app

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

/** Downloads changed content from GitHub. The new set is used only when every file has arrived. */
object ContentSync {
    private const val BASE = "https://raw.githubusercontent.com/sushovancpp/ExamPro/main/"
    private val running = AtomicBoolean(false)

    fun dir(context: Context) = File(context.filesDir, "content")

    /** Call before the first page loads: a newly installed APK replaces older downloads. */
    fun prepare(context: Context) {
        @Suppress("DEPRECATION")
        val installed = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        val prefs = context.getSharedPreferences("content_sync", Context.MODE_PRIVATE)
        if (prefs.getLong("installed", 0) != installed) {
            dir(context).deleteRecursively()
            prefs.edit().putLong("installed", installed).apply()
        }
    }

    fun start(context: Context, onUpdated: () -> Unit) {
        if (!running.compareAndSet(false, true)) return
        val app = context.applicationContext
        Thread {
            try {
                if (sync(app)) onUpdated()
            } catch (_: Exception) {
                // Offline or incomplete: keep the current content and try next time
            } finally {
                running.set(false)
            }
        }.start()
    }

    private fun sync(context: Context): Boolean {
        val listText = download("files.json").decodeToString()
        val current = dir(context)
        val savedList = File(current, "files.json")
        if (savedList.exists() && savedList.readText() == listText) return false

        val staging = File(context.filesDir, "content_new")
        staging.deleteRecursively()
        staging.mkdirs()
        var changed = false

        val files = JSONObject(listText).getJSONObject("files")
        for (path in files.keys()) {
            if (path.startsWith("/") || path.split('/').contains("..")) throw IOException("Bad path")
            val wanted = files.getString(path)
            val old = File(current, path)
            val oldHash = if (old.isFile) hash(old.inputStream()) else null
            val bundledHash = try {
                hash(context.assets.open("web/$path"))
            } catch (_: IOException) {
                null
            }
            if ((oldHash ?: bundledHash) != wanted) changed = true
            if (bundledHash == wanted) continue // the copy inside the APK is already right

            val target = File(staging, path)
            target.parentFile?.mkdirs()
            if (oldHash == wanted) {
                old.copyTo(target)
            } else {
                val bytes = download(path)
                if (hash(bytes.inputStream()) != wanted) throw IOException("Incomplete: $path")
                target.writeBytes(bytes)
            }
        }
        File(staging, "files.json").writeText(listText)

        val previous = File(context.filesDir, "content_old")
        previous.deleteRecursively()
        if (current.exists() && !current.renameTo(previous)) return false
        if (!staging.renameTo(current)) {
            previous.renameTo(current)
            return false
        }
        previous.deleteRecursively()
        return changed
    }

    private fun download(path: String): ByteArray {
        val encoded = path.split('/').joinToString("/") {
            URLEncoder.encode(it, "UTF-8").replace("+", "%20")
        }
        val connection = URL(BASE + encoded).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 20_000
        connection.useCaches = false
        try {
            if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
            return connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }

    private fun hash(input: InputStream): String = input.use { stream ->
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val count = stream.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }
}
