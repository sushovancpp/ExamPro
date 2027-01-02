package com.exampro.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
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

internal class AppUpdater(private val activity: AppCompatActivity) {

    companion object {
        const val TAG_UPDATE = "centered_update_popup"
        private const val VERSION_JSON_URL =
            "https://raw.githubusercontent.com/sushovancpp/ExamPro/main/version.json"
        private const val PREFS_NAME = "exampro_prefs"
        private const val KEY_IGNORED_VERSION = "ignored_version_code"
    }

    private val prefs by lazy { activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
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
                val apkUrl = json.optString("apkUrl", "")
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

    private fun showCenteredUpdatePopup(
        remoteVersionCode: Long,
        remoteVersionName: String,
        changelog: String,
        apkUrl: String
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
                if (apkUrl.isBlank()) {
                    Toast.makeText(activity, "Update APK URL missing", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                activity.dismissOverlay(backdrop, slideDown = false)
                openDownload(apkUrl)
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

    // The browser downloads the APK, so the app needs no permission to install packages
    private fun openDownload(apkUrl: String) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(apkUrl)))
        } catch (_: Exception) {
            Toast.makeText(activity, "No browser found to download the update", Toast.LENGTH_LONG).show()
        }
    }
}