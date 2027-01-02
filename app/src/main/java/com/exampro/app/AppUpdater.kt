package com.exampro.app

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.pm.PackageInfoCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

internal class AppUpdater(
    private val activity: AppCompatActivity,
    private val openUpdatePage: () -> Unit
) {

    companion object {
        const val TAG_UPDATE = "centered_update_popup"
        private const val VERSION_JSON_URL =
            "https://raw.githubusercontent.com/sushovancpp/ExamPro/main/version.json"
        private const val ALLOWED_APK_PREFIX =
            "https://github.com/sushovancpp/ExamPro/"
        private const val PREFS_NAME = "exampro_prefs"
        private const val KEY_IGNORED_VERSION = "ignored_version_code"
    }

    private val prefs by lazy { activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }

    @Volatile
    private var isPolling = false
    private var pollThread: Thread? = null

    fun getCurrentVersionName(): String {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                activity.packageManager.getPackageInfo(
                    activity.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                activity.packageManager.getPackageInfo(activity.packageName, 0)
            }
            info.versionName ?: "2.0.2"
        } catch (_: Exception) {
            "2.0.2"
        }
    }

    fun getCurrentVersionCode(): Long {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                activity.packageManager.getPackageInfo(
                    activity.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                activity.packageManager.getPackageInfo(activity.packageName, 0)
            }
            PackageInfoCompat.getLongVersionCode(info)
        } catch (_: Exception) {
            1L
        }
    }

    fun checkForUpdates(manualCheck: Boolean) {
        if (manualCheck) {
            Toast.makeText(activity, "Checking for updates...", Toast.LENGTH_SHORT).show()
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
                        activity.runOnUiThread {
                            Toast.makeText(activity, "Could not reach update server", Toast.LENGTH_SHORT).show()
                        }
                    }
                    return@Thread
                }

                val body = connection.inputStream.bufferedReader().use { it.readText() }
                connection.disconnect()

                val json = JSONObject(body)
                val remoteVersionCode = json.optLong("versionCode", -1L)
                val remoteVersionName = json.optString("versionName", "latest")
                val changelog = json.optString("changelog", "New improvements and fixes available.")

                val localVersionCode = getCurrentVersionCode()
                val ignoredVersionCode = prefs.getLong(KEY_IGNORED_VERSION, -1L)

                activity.runOnUiThread {
                    if (remoteVersionCode > localVersionCode) {
                        if (!manualCheck && ignoredVersionCode == remoteVersionCode) {
                            return@runOnUiThread
                        }
                        showCenteredUpdatePopup(
                            remoteVersionCode = remoteVersionCode,
                            remoteVersionName = remoteVersionName,
                            changelog = changelog
                        )
                    } else if (manualCheck) {
                        val msg = SpannableString("EP  ExamPro is up to date (v${getCurrentVersionName()})").apply {
                            setSpan(
                                ForegroundColorSpan(Color.WHITE),
                                0, 2,
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                            )
                        }
                        Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (_: Exception) {
                if (manualCheck) {
                    activity.runOnUiThread {
                        Toast.makeText(activity, "Could not check for updates", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }.start()
    }

    fun startApkDownload(
        url: String,
        fileName: String,
        onState: (JSONObject) -> Unit
    ) {
        if (!url.startsWith(ALLOWED_APK_PREFIX, ignoreCase = true)) {
            onState(JSONObject().put("state", "error").put("message", "Invalid download URL."))
            return
        }
        if (isPolling) return

        val safeName = fileName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifBlank { "ExamPro.apk" }
            .let { if (it.endsWith(".apk", ignoreCase = true)) it else "$it.apk" }

        val dm = activity.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
        if (dm == null) {
            openInBrowserFallback(url, onState)
            return
        }

        val downloadId = try {
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setTitle("ExamPro Update")
                setDescription("Downloading $safeName")
                setMimeType("application/vnd.android.package-archive")
                setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                )
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, safeName)
            }
            dm.enqueue(request)
        } catch (_: SecurityException) {
            // Android 8–9 without WRITE_EXTERNAL_STORAGE: fall back cleanly to browser
            openInBrowserFallback(url, onState)
            return
        } catch (e: Exception) {
            onState(
                JSONObject()
                    .put("state", "error")
                    .put("message", e.localizedMessage ?: "Could not start download.")
            )
            return
        }

        onState(
            JSONObject()
                .put("state", "pending")
                .put("progress", -1)
                .put("downloaded", 0L)
                .put("total", -1L)
                .put("fileName", safeName)
        )

        startDownloadPolling(dm, downloadId, safeName, onState)
    }

    private fun openInBrowserFallback(url: String, onState: (JSONObject) -> Unit) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            onState(JSONObject().put("state", "browser"))
        } catch (_: Exception) {
            onState(JSONObject().put("state", "error").put("message", "Could not start download."))
        }
    }

    private fun startDownloadPolling(
        dm: DownloadManager,
        downloadId: Long,
        fileName: String,
        onState: (JSONObject) -> Unit
    ) {
        stopDownloadPolling()
        isPolling = true
        val query = DownloadManager.Query().setFilterById(downloadId)

        pollThread = Thread {
            try {
                while (isPolling && !activity.isDestroyed) {
                    var finished = false
                    dm.query(query)?.use { cursor ->
                        if (!cursor.moveToFirst()) {
                            finished = true
                            postState(
                                onState,
                                JSONObject()
                                    .put("state", "error")
                                    .put("message", "Download was cancelled.")
                            )
                        } else {
                            val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                            val downIdx = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                            val totalIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)

                            val status = if (statusIdx >= 0) cursor.getInt(statusIdx) else -1
                            val downloaded = if (downIdx >= 0) cursor.getLong(downIdx) else 0L
                            val total = if (totalIdx >= 0) cursor.getLong(totalIdx) else -1L
                            val progress = if (total > 0L) {
                                ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                            } else {
                                -1
                            }

                            when (status) {
                                DownloadManager.STATUS_PENDING -> postState(
                                    onState,
                                    JSONObject()
                                        .put("state", "pending")
                                        .put("progress", -1)
                                        .put("downloaded", downloaded)
                                        .put("total", total)
                                        .put("fileName", fileName)
                                )
                                DownloadManager.STATUS_RUNNING -> postState(
                                    onState,
                                    JSONObject()
                                        .put("state", "running")
                                        .put("progress", progress)
                                        .put("downloaded", downloaded)
                                        .put("total", total)
                                        .put("fileName", fileName)
                                )
                                DownloadManager.STATUS_PAUSED -> postState(
                                    onState,
                                    JSONObject()
                                        .put("state", "paused")
                                        .put("progress", progress)
                                        .put("downloaded", downloaded)
                                        .put("total", total)
                                        .put("fileName", fileName)
                                )
                                DownloadManager.STATUS_SUCCESSFUL -> {
                                    finished = true
                                    postState(
                                        onState,
                                        JSONObject()
                                            .put("state", "done")
                                            .put("progress", 100)
                                            .put("downloaded", if (total > 0L) total else downloaded)
                                            .put("total", total)
                                            .put("fileName", fileName)
                                    )
                                }
                                DownloadManager.STATUS_FAILED -> {
                                    finished = true
                                    postState(
                                        onState,
                                        JSONObject()
                                            .put("state", "error")
                                            .put("message", "Download failed. Check your connection and try again.")
                                    )
                                }
                            }
                        }
                    } ?: run {
                        finished = true
                    }

                    if (finished) break
                    Thread.sleep(350L)
                }
            } catch (_: InterruptedException) {
                // Stopped cleanly
            } finally {
                isPolling = false
            }
        }.also { it.start() }
    }

    private fun postState(onState: (JSONObject) -> Unit, payload: JSONObject) {
        if (activity.isDestroyed) return
        activity.runOnUiThread {
            if (!activity.isDestroyed) onState(payload)
        }
    }

    fun stopDownloadPolling() {
        isPolling = false
        pollThread?.interrupt()
        pollThread = null
    }

    fun openDownloads() {
        try {
            val intent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            activity.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(
                activity,
                "Open your Downloads folder and tap the APK to install",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun showCenteredUpdatePopup(
        remoteVersionCode: Long,
        remoteVersionName: String,
        changelog: String
    ) {
        val rootView = activity.findViewById<ViewGroup>(android.R.id.content)
        rootView.findViewWithTag<View>(TAG_UPDATE)?.let { rootView.removeView(it) }

        val backdrop = FrameLayout(activity).apply {
            tag = TAG_UPDATE
            isClickable = true
            isFocusable = true
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        val scrim = View(activity).apply {
            setBackgroundColor(Color.parseColor("#C7000000"))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        val maxWidth = (activity.resources.displayMetrics.widthPixels * 0.86f)
            .toInt()
            .coerceAtMost(activity.dp(360))
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = activity.rounded("#121212", 22, "#2A2A2A")
            elevation = activity.dp(18).toFloat()
            setPadding(activity.dp(22), activity.dp(20), activity.dp(22), activity.dp(18))
            layoutParams = FrameLayout.LayoutParams(
                maxWidth,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER }
        }

        val badge = TextView(activity).apply {
            text = "NEW"
            setTextColor(Color.BLACK)
            textSize = 10f
            letterSpacing = 0.12f
            setTypeface(typeface, Typeface.BOLD)
            background = activity.rounded("#FFFFFF", 8)
            setPadding(activity.dp(8), activity.dp(3), activity.dp(8), activity.dp(3))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val titleView = TextView(activity).apply {
            text = "New Version Available"
            setTextColor(Color.WHITE)
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = activity.dp(10) }
        }

        val versionPill = TextView(activity).apply {
            text = "v${getCurrentVersionName()}  →  v$remoteVersionName"
            setTextColor(Color.parseColor(UiColors.MUTED))
            textSize = 12.5f
            background = activity.rounded("#1E1E1E", 10)
            setPadding(activity.dp(10), activity.dp(5), activity.dp(10), activity.dp(5))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = activity.dp(8) }
        }

        val changelogView = TextView(activity).apply {
            text = changelog
            setTextColor(Color.parseColor("#E4E4E7"))
            textSize = 14f
            setLineSpacing(activity.dp(3).toFloat(), 1.15f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = activity.dp(14) }
        }

        val actions = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = activity.dp(20) }
        }

        val ignoreButton = TextView(activity).apply {
            text = "Ignore"
            setTextColor(Color.parseColor(UiColors.MUTED))
            textSize = 14f
            setPadding(activity.dp(16), activity.dp(11), activity.dp(16), activity.dp(11))
            pressable(0.92f)
            setOnClickListener {
                prefs.edit().putLong(KEY_IGNORED_VERSION, remoteVersionCode).apply()
                activity.dismissOverlay(backdrop, slideDown = false)
            }
        }

        val updateButton = TextView(activity).apply {
            text = "Update"
            setTextColor(Color.BLACK)
            background = activity.rounded("#FFFFFF", 12)
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(activity.dp(22), activity.dp(11), activity.dp(22), activity.dp(11))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = activity.dp(8) }
            pressable(0.93f)
            setOnClickListener {
                activity.dismissOverlay(backdrop, slideDown = false)
                openUpdatePage()
            }
        }

        actions.addView(ignoreButton)
        actions.addView(updateButton)

        card.addView(badge)
        card.addView(titleView)
        card.addView(versionPill)
        card.addView(changelogView)
        card.addView(actions)

        backdrop.addView(scrim)
        backdrop.addView(card)
        rootView.addView(backdrop)

        activity.showOverlayIn(backdrop, slideUp = false)
        activity.staggerIn(listOf(badge, titleView, versionPill, changelogView, actions), baseDelay = 120L, step = 40L)
    }
}