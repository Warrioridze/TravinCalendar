package ru.clubtravin.calendar.api

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import ru.clubtravin.calendar.R
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object UpdateChecker {
    private const val LATEST_RELEASE_URL =
        "https://api.github.com/repos/travin-club/TravinCalendar/releases/latest"

    data class UpdateInfo(val tag: String, val name: String, val htmlUrl: String, val apkUrl: String?)

    fun showUpdateDialog(activity: Activity, info: UpdateInfo) {
        val url = info.apkUrl ?: info.htmlUrl
        if (url.isBlank() || activity.isFinishing || activity.isDestroyed) return
        AlertDialog.Builder(activity)
            .setTitle(R.string.update_available_title)
            .setMessage(activity.getString(R.string.update_available_message, info.name.ifBlank { info.tag }))
            .setPositiveButton(R.string.update_action) { _, _ ->
                activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }
            .setNegativeButton(R.string.update_later, null)
            .show()
    }

    fun check(activity: Activity, onUpdate: (UpdateInfo) -> Unit) {
        checkInternal(activity, manual = false, onUpdate = onUpdate)
    }

    fun checkManual(activity: Activity, onUpdate: (UpdateInfo) -> Unit) {
        checkInternal(activity, manual = true, onUpdate = onUpdate)
    }

    private fun checkInternal(activity: Activity, manual: Boolean, onUpdate: (UpdateInfo) -> Unit) {
        Thread {
            try {
                val conn = (URL(LATEST_RELEASE_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10000
                    readTimeout = 10000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "TravinCalendar-Android")
                }
                val code = conn.responseCode
                val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                conn.disconnect()
                if (code !in 200..299) {
                    if (manual) toast(activity, "Не удалось проверить обновления (HTTP $code)")
                    return@Thread
                }
                val json = JSONObject(body)
                val tag = json.optString("tag_name", "")
                val name = json.optString("name", tag)
                val htmlUrl = json.optString("html_url", "")
                val apkUrl = findApkUrl(json)
                if (tag.isBlank()) {
                    if (manual) toast(activity, "Не удалось проверить обновления")
                    return@Thread
                }
                val current = currentVersionName(activity)
                if (isNewer(tag, current)) {
                    activity.runOnUiThread {
                        if (!activity.isFinishing && !activity.isDestroyed) onUpdate(UpdateInfo(tag, name, htmlUrl, apkUrl))
                    }
                } else if (manual) {
                    toast(activity, "Установлена последняя версия ($current)")
                }
            } catch (e: Exception) {
                if (manual) toast(activity, "Не удалось проверить обновления")
            }
        }.start()
    }

    private fun toast(activity: Activity, msg: String) {
        activity.runOnUiThread {
            if (!activity.isFinishing && !activity.isDestroyed) {
                Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun findApkUrl(json: JSONObject): String? {
        val assets = json.optJSONArray("assets") ?: return null
        for (i in 0 until assets.length()) {
            val a = assets.optJSONObject(i) ?: continue
            val name = a.optString("name", "")
            if (name.endsWith(".apk", ignoreCase = true)) {
                return a.optString("browser_download_url", null)
            }
        }
        return null
    }

    private fun currentVersionName(activity: Activity): String {
        return try {
            val pInfo = activity.packageManager.getPackageInfo(activity.packageName, 0)
            pInfo.versionName ?: "0"
        } catch (_: Exception) {
            "0"
        }
    }

    private fun isNewer(remoteTag: String, currentVersion: String): Boolean {
        val remote = normalize(remoteTag)
        val current = normalize(currentVersion)
        val max = maxOf(remote.size, current.size)
        for (i in 0 until max) {
            val r = remote.getOrElse(i) { 0 }
            val c = current.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }
        return false
    }

    private fun normalize(v: String): List<Int> {
        return v.trim().removePrefix("v").removePrefix("V")
            .split('.', '-', '_')
            .mapNotNull { part -> part.filter { it.isDigit() }.toIntOrNull() }
    }
}
