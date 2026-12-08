package com.sitedeck.app

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray

/**
 * Persists the site list in SharedPreferences as a JSON array (org.json.JSONArray).
 * First launch pre-populates sample entries so the UI is immediately testable.
 */
object SiteStore {

    private const val PREFS = "sitedeck_prefs"
    private const val KEY_SITES = "sites_json"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun sampleSites(): String =
        JSONArray()
            .put(Site(1, "Wikipedia", "https://www.wikipedia.org").toJson())
            .put(Site(2, "YouTube", "https://www.youtube.com").toJson())
            .put(Site(3, "Example.org", "https://example.org").toJson())
            .toString()

    fun load(context: Context): MutableList<Site> {
        val p = prefs(context)
        if (!p.contains(KEY_SITES)) {
            p.edit().putString(KEY_SITES, sampleSites()).apply()
        }
        val list = mutableListOf<Site>()
        try {
            val arr = JSONArray(p.getString(KEY_SITES, "[]"))
            for (i in 0 until arr.length()) {
                list.add(Site.fromJson(arr.getJSONObject(i)))
            }
        } catch (_: Exception) {
            // Corrupt storage -> fall back to empty list; user can Reset in Manage screen.
        }
        return list
    }

    fun save(context: Context, sites: List<Site>) {
        val arr = JSONArray()
        sites.forEach { arr.put(it.toJson()) }
        prefs(context).edit().putString(KEY_SITES, arr.toString()).apply()
    }

    fun reset(context: Context) {
        prefs(context).edit().putString(KEY_SITES, sampleSites()).apply()
    }

    fun nextId(context: Context): Long =
        (prefs(context).getLong("next_id", 100L)).also {
            prefs(context).edit().putLong("next_id", it + 1).apply()
        }

    fun add(context: Context, name: String, url: String): Site {
        val sites = load(context)
        val site = Site(nextId(context), name.trim(), normalizeUrl(url))
        sites.add(site)
        save(context, sites)
        return site
    }

    fun update(context: Context, id: Long, name: String, url: String) {
        val sites = load(context)
        sites.firstOrNull { it.id == id }?.let {
            it.name = name.trim()
            it.url = normalizeUrl(url)
        }
        save(context, sites)
    }

    fun delete(context: Context, id: Long) {
        val sites = load(context)
        sites.removeAll { it.id == id }
        save(context, sites)
    }

    fun move(context: Context, id: Long, delta: Int) {
        val sites = load(context)
        val index = sites.indexOfFirst { it.id == id }
        if (index < 0) return
        val target = (index + delta).coerceIn(0, sites.size - 1)
        if (target == index) return
        val site = sites.removeAt(index)
        sites.add(target, site)
        save(context, sites)
    }

    fun merge(context: Context, imported: List<Site>): Int {
        val sites = load(context)
        val existing = sites.map { it.url.lowercase() }.toMutableSet()
        var added = 0
        for (s in imported) {
            val url = normalizeUrl(s.url)
            if (existing.contains(url.lowercase())) continue
            sites.add(Site(nextId(context), s.name, url))
            existing.add(url.lowercase())
            added++
        }
        save(context, sites)
        return added
    }
}
