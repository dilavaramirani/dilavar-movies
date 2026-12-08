package com.sitedeck.app

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Lightweight cloud sync for the site list (phone <-> TV <-> PC).
 *
 * Uses restful-api.dev — a free, key-less JSON storage API.
 * - "Create" on one device stores the site list and returns a sync code.
 * - Entering that code on another device (or the PC manager page) links it;
 *   Pull / Push / auto-sync keep everything equal.
 */
object SyncClient {

    private const val BASE = "https://api.restful-api.dev/objects"

    fun sitesJson(context: android.content.Context): String {
        val arr = JSONArray()
        SiteStore.load(context).forEach { arr.put(it.toJson()) }
        return arr.toString()
    }

    /** Creates a new cloud object and returns the sync code (object id). */
    fun create(json: String): String {
        val conn = open(BASE, "POST")
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json")
        val body = JSONObject()
            .put("name", "dilavar-movies-sites")
            .put("data", JSONObject().put("sites", JSONArray(json)))
        writeBody(conn, body.toString())
        val text = conn.inputStream.use { readAll(it) }
        val id = JSONObject(text).optString("id", "")
        if (id.isEmpty()) throw java.io.IOException("Could not create sync storage")
        return id
    }

    /** Downloads the remote site list as a sites-array JSON string. */
    fun fetch(id: String): String {
        val conn = open("$BASE/$id", "GET")
        val text = conn.inputStream.use { readAll(it) }
        val data = JSONObject(text).optJSONObject("data")
            ?: throw java.io.IOException("Sync storage is empty")
        val sites = data.optJSONArray("sites") ?: JSONArray()
        return sites.toString()
    }

    /** Uploads the local site list, overwriting the remote copy. */
    fun update(id: String, json: String) {
        val conn = open("$BASE/$id", "PUT")
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json")
        val body = JSONObject()
            .put("name", "dilavar-movies-sites")
            .put("data", JSONObject().put("sites", JSONArray(json)))
        writeBody(conn, body.toString())
        conn.inputStream.close()
    }

    /** Parses either [{"name","url"}] or {"sites":[...]} into Site objects. */
    fun parse(jsonText: String): List<Site> {
        val trimmed = jsonText.trim()
        val arr: JSONArray = if (trimmed.startsWith("[")) JSONArray(trimmed)
        else JSONObject(trimmed).optJSONArray("sites")
            ?: throw IllegalArgumentException("No sites array found in JSON")
        val out = mutableListOf<Site>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val n = o.optString("name", "Site $i")
            val u = o.optString("url", "")
            if (u.isNotEmpty()) out.add(Site(0, n, u))
        }
        return out
    }

    private fun open(url: String, method: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 12000
        conn.readTimeout = 12000
        conn.setRequestProperty("Accept", "application/json")
        return conn
    }

    private fun writeBody(conn: HttpURLConnection, body: String) {
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
    }

    private fun readAll(stream: java.io.InputStream): String {
        val out = ByteArrayOutputStream()
        stream.copyTo(out)
        return out.toString("UTF-8")
    }
}
