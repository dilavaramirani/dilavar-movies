package com.sitedeck.app

import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * In-app self-updater. The app checks a small JSON file online:
 *   { "versionCode": 3, "apkUrl": "https://.../dilavar-movies.apk", "notes": "..." }
 * If it is newer than the installed version, the APK is downloaded and handed
 * to the system installer (one "Install" tap, no PC needed).
 */
object Updater {

    /** Where the app looks for update info (baked into this build). */
    const val BAKED_UPDATE_URL =
        "https://github.com/dilavaramirani/dilavar-movies/releases/latest/download/version.json"

    data class Info(val versionCode: Int, val apkUrl: String, val notes: String)

    fun fetch(url: String): Info {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 12000
        conn.readTimeout = 12000
        conn.setRequestProperty("Accept", "application/json")
        val text = conn.inputStream.bufferedReader().use { it.readText() }
        val o = JSONObject(text)
        return Info(
            versionCode = o.optInt("versionCode", 0),
            apkUrl = o.optString("apkUrl", ""),
            notes = o.optString("notes", "")
        )
    }

    fun download(url: String, dest: File) {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 60000
        conn.instanceFollowRedirects = true
        conn.inputStream.use { input ->
            dest.outputStream().use { out -> input.copyTo(out) }
        }
        if (dest.length() < 100_000) throw IOException("Downloaded file looks too small")
    }
}
