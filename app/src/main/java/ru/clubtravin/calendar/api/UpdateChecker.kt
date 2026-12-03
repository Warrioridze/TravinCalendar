package ru.clubtravin.calendar.api

import android.app.Activity
import android.content.Intent
import android.net.Uri
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object UpdateChecker {
    private const val LATEST_RELEASE_URL =
        "https://api.github.com/repos/Warrioridze/TravinCalendar/releases/latest"

    data class UpdateInfo(val tag: String, val name: String, val htmlUrl: String, val apkUrl: String?)

    fun check(activity: Activity, onUpdate: (UpdateInfo) -> Unit) {
        Thread {
            try {
                val conn = (URL(LATEST_RELEASE_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "TravinCalendar-Android")
                }
                val code = conn.responseCode
                if (code != 200) { conn.disconnect(); return@Thread }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                val json = JSONObject(body)
                val tag = json.optString("tag_name", "")
                val name = json.optString("name", tag)
                val htmlUrl = json.optString("html_url", "")
                val apkUrl = findApkUrl(json)
                if (tag.isBlank()) return@Thread
                val current = currentVersionName(activity)
                if (isNewer(tag, current)) {
                    activity.runOnUiThread { onUpdate(UpdateInfo(tag, name, htmlUrl, apkUrl)) }
                }
            } catch (_: Exception) {
                // silently ignore network/parse errors
            }
        }.start()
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
